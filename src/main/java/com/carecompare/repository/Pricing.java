package com.carecompare.repository;

import com.carecompare.dto.P1.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class Pricing {
  private final JdbcClient db;

  public Pricing(JdbcClient db) {
    this.db = db;
  }

  public Optional<BigDecimal> price(long lab, long test) {
    return db.sql("select price from lab_tests where lab_id=? and test_id=? for update")
        .params(lab, test)
        .query(BigDecimal.class)
        .optional();
  }

  public void update(long lab, long test, BigDecimal old, BigDecimal price, long actor) {
    db.sql("update lab_tests set price=? where lab_id=? and test_id=?")
        .params(price, lab, test)
        .update();
    db.sql(
            "insert into price_history(lab_id,test_id,previous_price,new_price,changed_by)"
                + " values(?,?,?,?,?)")
        .params(lab, test, old, price, actor)
        .update();
  }

  public List<Change> history(long lab, long test) {
    return db.sql(
            "select previous_price,new_price,changed_by,changed_at from price_history where"
                + " lab_id=? and test_id=? order by id desc")
        .params(lab, test)
        .query(Change.class)
        .list();
  }

  public boolean owns(long lab, long id) {
    return db.sql("select id from packages where lab_id=? and id=? and active for update")
        .params(lab, id)
        .query(Long.class)
        .optional()
        .isPresent();
  }

  public void delete(long lab, long id) {
    db.sql("update packages set active=false where lab_id=? and id=?").params(lab, id).update();
  }

  public long save(long lab, Long id, Bundle b) {
    if (id == null)
      id =
          db.sql("insert into packages(lab_id,name,price,hours) values(?,?,?,?) returning id")
              .params(lab, b.name().strip(), b.price(), b.hours())
              .query(Long.class)
              .single();
    else {
      db.sql("update packages set name=?,price=?,hours=? where lab_id=? and id=?")
          .params(b.name().strip(), b.price(), b.hours(), lab, id)
          .update();
      db.sql(
              "delete from package_tests where package_id=? and exists(select from packages where"
                  + " id=? and lab_id=?)")
          .params(id, id, lab)
          .update();
    }
    for (long test : b.testIds())
      db.sql("insert into package_tests(package_id,test_id) values(?,?)").params(id, test).update();
    return id;
  }
}
