package com.carecompare.service;

import static org.springframework.http.HttpStatus.*;

import com.carecompare.repository.Records;
import java.time.*;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class Dashboard {
  private final Records db;

  public Dashboard(Records db) {
    this.db = db;
  }

  public Object users(String search, String role, int page, int size) {
    return db.rows(
        """
        select u.id,u.full_name,u.email,u.role,u.enabled,u.lab_id,l.name lab_name,u.created_at
        from users u left join labs l on l.id=u.lab_id
        where (cast(? as text) is null or u.role=?) and (position(lower(?) in lower(u.full_name||' '||u.email))>0)
        order by u.id limit ? offset ?
        """,
        role,
        role,
        search,
        size,
        (long) page * size);
  }

  public Object labs() {
    return db.rows(
        """
        select l.*,(select count(*) from lab_tests where lab_id=l.id) test_count,
        (select count(*) from packages where lab_id=l.id and active) package_count,
        (select count(*) from appointments where lab_id=l.id) booking_count,
        (select count(*) from reviews where lab_id=l.id) review_count,
        (select round(avg(rating),2) from reviews where lab_id=l.id) average_rating
        from labs l order by id
        """);
  }

  public Object verify(long user, long id, boolean verified) {
    return db.one(
        "update labs set verified=?,verification_at=now(),verification_by=? where id=? returning"
            + " id,verified,verification_at,verification_by",
        verified,
        user,
        id);
  }

  @Transactional(readOnly = true)
  public Object analytics(LocalDate from, LocalDate to) {
    if (from != null && to != null && to.isBefore(from))
      throw new ResponseStatusException(BAD_REQUEST);
    var zone = ZoneId.of("Asia/Kolkata");
    Object[] bounds = {
      from == null ? null : from.atStartOfDay(zone).toOffsetDateTime(),
      to == null ? null : to.plusDays(1).atStartOfDay(zone).toOffsetDateTime()
    };
    String range =
        " created_at>=coalesce(cast(? as timestamptz),'-infinity') and created_at<coalesce(cast(?"
            + " as timestamptz),'infinity') ";
    var result =
        db.one(
            """
            select (select count(*) from users where role='PATIENT') total_patients,
            (select count(*) from labs) total_labs,(select count(*) from labs where verified) verified_labs,
            (select count(*) from diagnostic_tests) total_diagnostic_tests,(select count(*) from packages where active) total_packages,
            (select count(*) from test_price_watches where active) active_price_watches,
            null::numeric total_estimated_savings,count(*) total_appointments from appointments where
            """
                + range,
            bounds);
    result.put(
        "appointmentStatus",
        db.rows(
            "select status,count(*) total from appointments where " + range + " group by status",
            bounds));
    result.put(
        "mostActiveLabs",
        db.rows(
            "select lab_id,count(*) total from appointments where "
                + range
                + " group by lab_id order by total desc,lab_id limit 10",
            bounds));
    result.put(
        "mostBookedTests",
        db.rows(
            "select t.test_id,count(distinct a.id) total from appointments a join appointment_items"
                + " i on i.appointment_id=a.id cross join lateral unnest(i.members) t(test_id)"
                + " where a.status<>'CANCELLED' and "
                + range
                + " group by t.test_id order by total desc,t.test_id limit 10",
            bounds));
    result.putAll(
        db.one(
            "select count(*) total_reviews,round(avg(rating),2) average_rating from reviews where "
                + range,
            bounds));
    result.putAll(
        db.one(
            "select coalesce(sum(amount),0) simulated_sponsorship_total from sponsorships where "
                + range,
            bounds));
    result.put(
        "waitlistActivity",
        db.rows(
            "select status,count(*) total from slot_waitlists where " + range + " group by status",
            bounds));
    return result;
  }
}
