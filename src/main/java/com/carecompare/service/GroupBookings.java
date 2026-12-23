package com.carecompare.service;

import static org.springframework.http.HttpStatus.*;

import com.carecompare.dto.P1.*;
import com.carecompare.dto.P2.*;
import com.carecompare.entity.AppointmentSlot;
import com.carecompare.repository.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class GroupBookings {
  private final Bookings bookings;
  private final SlotRepository slots;
  private final Schedule schedule;
  private final Records db;

  public GroupBookings(Bookings bookings, SlotRepository slots, Schedule schedule, Records db) {
    this.bookings = bookings;
    this.slots = slots;
    this.schedule = schedule;
    this.db = db;
  }

  private Set<Long> unique(List<Long> ids) {
    if (ids == null) return Set.of();
    var values = new TreeSet<>(ids);
    if (values.size() != ids.size())
      throw new ResponseStatusException(BAD_REQUEST, "Duplicate selection");
    return values;
  }

  public Object book(Profile user, Group group, String key) {
    var visits = group.bookings().stream().sorted(Comparator.comparingLong(Visit::slotId)).toList();
    if (visits.stream().map(Visit::labId).distinct().count() != visits.size())
      throw new ResponseStatusException(BAD_REQUEST, "One slot per lab");
    String signature =
        visits.stream()
            .map(
                v ->
                    v.labId()
                        + "/"
                        + v.slotId()
                        + "/"
                        + unique(v.diagnosticTestIds())
                        + "/"
                        + unique(v.packageIds()))
            .toList()
            .toString();
    if (key == null) key = signature;
    else if (key.isBlank() || key.length() > 128) throw new ResponseStatusException(BAD_REQUEST);
    // Serialize retries by patient before acquiring slot locks.
    db.id("select id from users where id=? for no key update", user.id());
    var prior =
        db.rows(
            "select booking_group_reference,request_signature from appointments where patient_id=?"
                + " and retry_key=?",
            user.id(),
            key);
    if (!prior.isEmpty()) {
      var row = prior.getFirst();
      if (!signature.equals(row.get("requestSignature")))
        throw new ResponseStatusException(CONFLICT, "Idempotency key reused");
      return response(user.id(), (UUID) row.get("bookingGroupReference"));
    }
    List<AppointmentSlot> locked = new ArrayList<>();
    for (var v : visits)
      locked.add(
          slots
              .lock(v.slotId(), v.labId())
              .orElseThrow(() -> new ResponseStatusException(NOT_FOUND)));
    for (var s : locked) {
      if (!s.active || !s.startTime.isAfter(Instant.now()) || !schedule.free(s.id))
        throw new ResponseStatusException(CONFLICT, "Slot unavailable");
      if (locked.stream()
          .anyMatch(
              t -> t != s && t.startTime.isBefore(s.endTime) && t.endTime.isAfter(s.startTime)))
        throw new ResponseStatusException(CONFLICT, "Overlapping appointments");
    }
    UUID ref = UUID.randomUUID();
    Set<Long> tests = new HashSet<>();
    for (var v : visits) {
      var appointment =
          bookings.book(
              user, new Booking(v.slotId(), unique(v.diagnosticTestIds()), unique(v.packageIds())));
      for (var item : appointment.items())
        for (long id : item.testIds())
          if (!tests.add(id))
            throw new ResponseStatusException(BAD_REQUEST, "Repeated diagnostic test");
      db.required(
          "update appointments set booking_group_reference=?,retry_key=?,request_signature=? where"
              + " id=? and patient_id=?",
          ref,
          key,
          signature,
          appointment.id(),
          user.id());
      key = null;
    }
    return response(user.id(), ref);
  }

  private Object response(long patient, UUID ref) {
    List<Appointment> result = new ArrayList<>();
    for (var row :
        db.rows(
            "select id from appointments where patient_id=? and booking_group_reference=? order by"
                + " id",
            patient,
            ref))
      result.add(schedule.list(null, patient, (Long) row.get("id"), null, null, 0, 1).getFirst());
    return Map.of(
        "bookingGroupReference",
        ref,
        "status",
        "BOOKED",
        "appointments",
        result,
        "totalAmount",
        result.stream().map(Appointment::totalAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
  }

  private static final String PASS =
      """
      select a.id appointment_id,a.pass_code,a.pass_code qr_payload,l.name lab_name,
      to_char(a.start_time at time zone 'Asia/Kolkata','YYYY-MM-DD') appointment_date,
      to_char(a.start_time at time zone 'Asia/Kolkata','HH24:MI') appointment_time,a.status,a.end_time expires_at
      from appointments a join labs l on l.id=a.lab_id
      where a.status='CONFIRMED' and a.end_time>clock_timestamp() and
      """;

  public Object pass(Profile user, Long selected, long id) {
    if (user.role().equals("PATIENT"))
      return db.one(PASS + " a.patient_id=? and a.id=?", user.id(), id);
    return db.one(PASS + " a.lab_id=? and a.id=?", bookings.lab(user, selected), id);
  }

  public Object verify(Profile user, Long selected, Pass pass) {
    return db.one(
        PASS + " a.lab_id=? and a.pass_code=?", bookings.lab(user, selected), pass.qrPayload());
  }
}
