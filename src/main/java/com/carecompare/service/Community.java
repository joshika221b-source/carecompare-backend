package com.carecompare.service;

import static org.springframework.http.HttpStatus.*;

import com.carecompare.dto.P2.*;
import com.carecompare.repository.Records;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Community {
  private final Records db;

  public Community(Records db) {
    this.db = db;
  }

  public Object explain(long id) {
    return db.one(
        """
        select id test_id,name test_name,(select min(alias) from test_aliases where test_id=d.id) short_name,
        coalesce(explanation,'Information unavailable') simple_explanation,coalesce(measures,'{}') what_it_measures,
        coalesce(preparation,'Preparation information unavailable') preparation,source_url,
        'For education only. Follow your clinician and laboratory instructions.' disclaimer from diagnostic_tests d where id=?
        """,
        id);
  }

  public Object schemes(String location, String pin) {
    return db.rows(
        """
        select name,description,eligibility,benefits,location,pincode,official_url,scheme_type,is_demo,verified
        from public_schemes where active and (location='India' or
        ((cast(? as text) is null or lower(location)=lower(?)) and (cast(? as text) is null or pincode=?))) order by id
        """,
        location,
        location,
        pin,
        pin);
  }

  public Object sponsor(long user, Contribution c) {
    return db.one(
        """
        insert into sponsorships(sponsor_user_id,amount,anonymous,contribution_type) values(?,?,?,'DIAGNOSTIC_SUPPORT')
        returning id sponsorship_id,amount,status,'Simulation only. No money collected.' message
        """,
        user,
        c.amount(),
        c.anonymous());
  }

  public Object impact() {
    return db.one(
        """
        select coalesce(sum(amount),0) total_simulated_contributions,count(distinct sponsor_user_id) total_contributors,
        count(*) contribution_count,floor(coalesce(sum(amount),0)/500) estimated_tests_supported,true simulation from sponsorships
        """);
  }

  public Object review(long user, long lab, Review r) {
    return db.one(
        """
        insert into reviews(patient_id,lab_id,appointment_id,rating,comment)
        select patient_id,lab_id,id,?,? from appointments where id=? and patient_id=? and lab_id=? and status='COMPLETED'
        returning id,rating,comment,created_at
        """,
        r.rating(),
        r.comment(),
        r.appointmentId(),
        user,
        lab);
  }

  @Transactional(readOnly = true)
  public Object reviews(long lab, int page, int size, String sort) {
    db.id("select id from labs where id=?", lab);
    String order =
        switch (sort) {
          case "highest" -> "rating desc,id desc";
          case "lowest" -> "rating,id desc";
          case "newest" -> "id desc";
          default -> throw new ResponseStatusException(BAD_REQUEST);
        };
    var result =
        db.one(
            "select round(avg(rating),2) average_rating,count(*) total_reviews from reviews where"
                + " lab_id=?",
            lab);
    result.put(
        "ratingDistribution",
        db.rows(
            "select n rating,count(r.id) total from generate_series(1,5) n left join reviews r on"
                + " r.rating=n and r.lab_id=? group by n order by n",
            lab));
    result.put(
        "reviews",
        db.rows(
            "select 'Verified patient' display_name,comment,rating,created_at from reviews where"
                + " lab_id=? order by "
                + order
                + " limit ? offset ?",
            lab,
            size,
            (long) page * size));
    return result;
  }
}
