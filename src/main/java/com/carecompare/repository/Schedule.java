package com.carecompare.repository;

import com.carecompare.dto.P1.*;
import com.carecompare.entity.AppointmentSlot;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class Schedule {
  private final JdbcClient db;

  public Schedule(JdbcClient db) {
    this.db = db;
  }

  public boolean lab(long lab, boolean lock) {
    return db.sql("select id from labs where id=?" + (lock ? " for no key update" : ""))
        .param(lab)
        .query(Long.class)
        .optional()
        .isPresent();
  }

  private static final String FREE =
      "not exists(select from appointments a where a.slot_id=s.id and a.status<>'CANCELLED')";

  public List<Slot> slots(long lab, LocalDate date, boolean available) {
    return db.sql(
            "select id,lab_id,start_time,end_time,active from appointment_slots s where lab_id=?"
                + (available ? " and active and start_time>clock_timestamp() and " + FREE : "")
                + " and (cast(? as date) is null or (start_time at time zone"
                + " 'Asia/Kolkata')::date=?) order by start_time")
        .params(lab, date, date)
        .query(Slot.class)
        .list();
  }

  public boolean free(long id) {
    return db.sql("select " + FREE + " from appointment_slots s where id=?")
        .param(id)
        .query(Boolean.class)
        .single();
  }

  public boolean overlaps(long lab, long except, Window w) {
    return db.sql(
            "select exists(select from appointment_slots where active and lab_id=? and id<>? and"
                + " start_time<? and end_time>?)")
        .params(
            lab,
            except,
            w.endTime().atOffset(ZoneOffset.UTC),
            w.startTime().atOffset(ZoneOffset.UTC))
        .query(Boolean.class)
        .single();
  }

  public Slot save(long lab, Long id, Window w) {
    var start = w.startTime().atOffset(ZoneOffset.UTC);
    var end = w.endTime().atOffset(ZoneOffset.UTC);
    String result = " returning id,lab_id,start_time,end_time,active";
    return (id == null
            ? db.sql(
                    "insert into appointment_slots(start_time,end_time,lab_id) values (?,?,?)"
                        + result)
                .params(start, end, lab)
            : db.sql(
                    "update appointment_slots set start_time=?,end_time=?,updated_at=now() where"
                        + " lab_id=? and id=?"
                        + result)
                .params(start, end, lab, id))
        .query(Slot.class)
        .single();
  }

  public void deactivate(long lab, long id) {
    db.sql("update appointment_slots set active=false,updated_at=now() where lab_id=? and id=?")
        .params(lab, id)
        .update();
  }

  public long book(long patient, AppointmentSlot slot, BigDecimal total, List<Item> items) {
    long id =
        db.sql(
                """
                insert into appointments(patient_id,lab_id,slot_id,start_time,end_time,total_amount)
                select ?,lab_id,id,start_time,end_time,? from appointment_slots where id=? returning id
                """)
            .params(patient, total, slot.id)
            .query(Long.class)
            .single();
    for (var i : items)
      db.sql(
              """
              insert into appointment_items(appointment_id,test_id,package_id,name,price,members)
              values(?,?,?,?,?,string_to_array(?,',')::bigint[])
              """)
          .params(
              id,
              i.testId(),
              i.packageId(),
              i.name(),
              i.price(),
              String.join(",", i.testIds().stream().map(Object::toString).toList()))
          .update();
    return id;
  }

  private static final String OWNER = " where (a.lab_id=:lab or a.patient_id=:patient) ";

  public Optional<Long> slotId(Long lab, Long patient, long id) {
    return db.sql("select slot_id from appointments a" + OWNER + " and a.id=:id")
        .param("lab", lab)
        .param("patient", patient)
        .param("id", id)
        .query(Long.class)
        .optional();
  }

  public void change(Long lab, Long patient, long id, Status next) {
    db.sql(
            "update appointments a set"
                + " status=:status,updated_at=clock_timestamp(),cancelled_at=case when"
                + " :status='CANCELLED' then clock_timestamp() end"
                + OWNER
                + " and a.id=:id")
        .param("status", next.name())
        .param("lab", lab)
        .param("patient", patient)
        .param("id", id)
        .update();
  }

  private List<Item> items(long id) {
    return db.sql("select * from appointment_items where appointment_id=? order by id")
        .param(id)
        .query(
            (rs, n) ->
                new Item(
                    rs.getObject("test_id", Long.class),
                    rs.getObject("package_id", Long.class),
                    rs.getString("name"),
                    rs.getBigDecimal("price"),
                    Arrays.asList((Long[]) rs.getArray("members").getArray())))
        .list();
  }

  public List<Appointment> list(
      Long lab, Long patient, Long id, LocalDate date, Status status, int page, int size) {
    return db.sql(
            """
            select a.*,l.name,l.locality,u.full_name,u.phone from appointments a
            join labs l on l.id=a.lab_id join users u on u.id=a.patient_id
            """
                + OWNER
                + """
                and (cast(:id as bigint) is null or a.id=:id)
                and (cast(:date as date) is null or (a.start_time at time zone 'Asia/Kolkata')::date=:date)
                and (cast(:status as text) is null or a.status=:status)
                order by a.start_time desc,a.id desc limit :size offset :offset
                """)
        .param("lab", lab)
        .param("patient", patient)
        .param("id", id)
        .param("date", date)
        .param("status", status == null ? null : status.name())
        .param("size", size)
        .param("offset", (long) page * size)
        .query(
            (r, n) ->
                new Appointment(
                    r.getLong("id"),
                    r.getObject("booking_reference", UUID.class),
                    r.getLong("lab_id"),
                    r.getString("name"),
                    r.getString("locality"),
                    r.getLong("slot_id"),
                    r.getTimestamp("start_time").toInstant(),
                    r.getTimestamp("end_time").toInstant(),
                    Status.valueOf(r.getString("status")),
                    r.getBigDecimal("total_amount"),
                    r.getTimestamp("cancelled_at") == null
                        ? null
                        : r.getTimestamp("cancelled_at").toInstant(),
                    r.getString("full_name"),
                    r.getString("phone"),
                    items(r.getLong("id"))))
        .list();
  }
}
