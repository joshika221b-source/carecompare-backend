package com.carecompare.service;

import static org.springframework.http.HttpStatus.*;

import com.carecompare.dto.P1.Status;
import com.carecompare.dto.P2.*;
import com.carecompare.repository.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class Alerts {
  private final Records db;
  private final SlotRepository slots;

  public Alerts(Records db, SlotRepository slots) {
    this.db = db;
    this.slots = slots;
  }

  public Map<String, Object> watch(long user, Watch w) {
    return db.one(
        """
        insert into test_price_watches(patient_id,diagnostic_test_id,lab_id,target_price)
        select ?,?,?,? where exists(select from lab_tests lt join labs l on l.id=lt.lab_id
        where lt.test_id=? and l.verified and (cast(? as bigint) is null or lt.lab_id=?))
        returning id,diagnostic_test_id,lab_id,target_price,active
        """,
        user,
        w.diagnosticTestId(),
        w.labId(),
        w.targetPrice(),
        w.diagnosticTestId(),
        w.labId(),
        w.labId());
  }

  public void drop(long lab, long test, BigDecimal price) {
    db.update(
        """
        with fired as (
        update test_price_watches set active=false,triggered_at=now()
        where active and diagnostic_test_id=? and (lab_id is null or lab_id=?) and target_price>=?
        and exists(select from labs where id=? and verified) returning patient_id
        )
        insert into notifications(user_id,type,title,message,reference_type,reference_id)
        select distinct patient_id,'PRICE_DROP','Price alert',t.name||' now costs INR '||h.new_price||' at '||l.name,'PRICE_HISTORY',h.id
        from fired cross join (select * from price_history where lab_id=? and test_id=? order by id desc limit 1) h
        join labs l on l.id=h.lab_id join diagnostic_tests t on t.id=h.test_id on conflict do nothing
        """,
        test,
        lab,
        price,
        lab,
        lab,
        test);
  }

  public Map<String, Object> join(long user, Wait w) {
    var s =
        slots.lock(w.slotId(), w.labId()).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    if (!s.active
        || !s.startTime.isAfter(Instant.now())
        || db.id(
                "select count(*) from appointments where slot_id=? and patient_id<>? and"
                    + " status<>'CANCELLED'",
                s.id,
                user)
            == 0) throw new ResponseStatusException(CONFLICT, "Expected a booked future slot");
    return db.one(
        "insert into slot_waitlists(patient_id,lab_id,slot_id) values(?,?,?) returning"
            + " id,slot_id,lab_id,status",
        user,
        w.labId(),
        s.id);
  }

  public void event(long id, Status status) {
    String type =
        switch (status) {
          case PENDING -> "BOOKING_SUCCESS";
          case CONFIRMED -> "APPOINTMENT_CONFIRMED";
          case CANCELLED -> "APPOINTMENT_CANCELLED";
          default -> null;
        };
    if (type == null) return;
    if (status == Status.CONFIRMED)
      db.required("update appointments set pass_code='CC-'||gen_random_uuid() where id=?", id);
    db.update(
        """
        insert into notifications(user_id,type,title,message,reference_type,reference_id)
        select patient_id,?,'Appointment update','Appointment '||booking_reference||' is '||status,'APPOINTMENT',id
        from appointments where id=? on conflict do nothing
        """,
        type,
        id);
    if (status == Status.CANCELLED)
      db.update(
          """
          with waiting as (update slot_waitlists w set status='NOTIFIED',notified_at=now()
          from appointments a where a.id=? and w.slot_id=a.slot_id and w.status='WAITING' and a.start_time>clock_timestamp()
          returning w.patient_id,w.lab_id,w.slot_id,w.id,a.start_time)
          insert into notifications(user_id,type,title,message,reference_type,reference_id)
          select patient_id,'SLOT_AVAILABLE','Slot available',l.name||' at '||to_char(start_time at time zone 'Asia/Kolkata','YYYY-MM-DD HH24:MI')||' IST. Check availability before booking.','WAITLIST',w.id
          from waiting w join labs l on l.id=w.lab_id on conflict do nothing
          """,
          id);
  }

  public Object watches(long user) {
    return db.rows(
        "select id,diagnostic_test_id,lab_id,target_price,active,triggered_at from"
            + " test_price_watches where patient_id=? order by id desc",
        user);
  }

  public Object waits(long user) {
    return db.rows(
        "select id,lab_id,slot_id,status,notified_at from slot_waitlists where patient_id=? order"
            + " by id desc",
        user);
  }

  public void remove(long user, long id, boolean wait) {
    db.required(
        wait
            ? "update slot_waitlists set status='LEFT' where id=? and patient_id=? and"
                + " status='WAITING'"
            : "update test_price_watches set active=false where id=? and patient_id=? and active",
        id,
        user);
  }

  public Object inbox(long user, boolean unread, int page, int size) {
    return db.rows(
        "select id,type,title,message,reference_type,reference_id,is_read,created_at,read_at from"
            + " notifications where user_id=? and (? or not is_read) order by id desc limit ?"
            + " offset ?",
        user,
        !unread,
        size,
        (long) page * size);
  }

  public Object count(long user) {
    return db.one(
        "select count(*) as unread_count from notifications where user_id=? and not is_read", user);
  }

  public void read(long user, Long id) {
    String sql =
        "update notifications set is_read=true,read_at=coalesce(read_at,now()) where user_id=?";
    if (id == null) db.update(sql + " and not is_read", user);
    else db.required(sql + " and id=?", user, id);
  }
}
