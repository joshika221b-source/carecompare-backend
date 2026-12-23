package com.carecompare.service;

import static com.carecompare.dto.P1.Status.*;
import static org.springframework.http.HttpStatus.*;

import com.carecompare.dto.Offer;
import com.carecompare.dto.P1.*;
import com.carecompare.entity.AppointmentSlot;
import com.carecompare.repository.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class Bookings {
  private final Schedule schedule;
  private final SlotRepository slots;
  private final Pricing pricing;
  private final Catalog catalog;

  private final Alerts alerts;

  public Bookings(
      Alerts alerts, Schedule schedule, SlotRepository slots, Pricing pricing, Catalog catalog) {
    this.alerts = alerts;
    this.schedule = schedule;
    this.slots = slots;
    this.pricing = pricing;
    this.catalog = catalog;
  }

  private ResponseStatusException missing() {
    return new ResponseStatusException(NOT_FOUND, "Resource not found");
  }

  Long lab(Profile user, Long selected) {
    if (user.role().equals("LAB_ADMIN")) {
      if (selected != null && !selected.equals(user.labId()))
        throw new ResponseStatusException(FORBIDDEN);
      return user.labId();
    }
    if (!user.role().equals("SUPER_ADMIN")) throw new ResponseStatusException(FORBIDDEN);
    if (selected == null) throw new ResponseStatusException(BAD_REQUEST, "X-Lab-Id is required");
    if (!schedule.lab(selected, false)) throw missing();
    return selected;
  }

  public List<Offer> menu(Profile user, Long selected, boolean packages) {
    return catalog.menu(lab(user, selected), packages);
  }

  public Price price(Profile user, Long selected, long id, Price request) {
    long lab = lab(user, selected);
    var old = pricing.price(lab, id).orElseThrow(this::missing);
    if (old.compareTo(request.price()) != 0)
      pricing.update(lab, id, old, request.price(), user.id());
    if (old.compareTo(request.price()) > 0) alerts.drop(lab, id, request.price());
    return request;
  }

  public List<Change> history(Profile user, Long selected, long id) {
    long lab = lab(user, selected);
    pricing.price(lab, id).orElseThrow(this::missing);
    return pricing.history(lab, id);
  }

  public Offer bundle(Profile user, Long selected, Long id, Bundle b) {
    long lab = lab(user, selected);
    if (id != null && !pricing.owns(lab, id)) throw missing();
    if (b == null) {
      pricing.delete(lab, id);
      return null;
    }
    if (!catalog.menu(lab, false).stream()
        .flatMap(o -> o.diagnosticTestIds().stream())
        .toList()
        .containsAll(b.testIds()))
      throw new ResponseStatusException(BAD_REQUEST, "Unavailable test");
    long saved = pricing.save(lab, id, b);
    return catalog.menu(lab, true).stream()
        .filter(o -> o.packageId() == saved)
        .findFirst()
        .orElseThrow();
  }

  public List<Slot> available(long lab, LocalDate date) {
    if (!schedule.lab(lab, false)) throw missing();
    return schedule.slots(lab, date, true);
  }

  public List<Slot> slots(Profile user, Long selected, LocalDate date) {
    return schedule.slots(lab(user, selected), date, false);
  }

  private AppointmentSlot free(long id, Long lab) {
    var s = slots.lock(id, lab).orElseThrow(this::missing);
    if (!s.active || !s.startTime.isAfter(Instant.now()) || !schedule.free(id))
      throw new ResponseStatusException(CONFLICT, "Slot unavailable");
    return s;
  }

  public Slot slot(Profile user, Long selected, Long id, Window w) {
    long lab = lab(user, selected);
    // Serialize the overlap check even when the lab has no slots yet.
    if (!schedule.lab(lab, true)) throw missing();
    if (id != null) free(id, lab);
    if (w == null) {
      schedule.deactivate(lab, id);
      return null;
    }
    if (!w.startTime().isAfter(Instant.now()) || !w.endTime().isAfter(w.startTime()))
      throw new ResponseStatusException(BAD_REQUEST, "Expected a future time range");
    if (schedule.overlaps(lab, id == null ? -1 : id, w))
      throw new ResponseStatusException(CONFLICT, "Overlapping slot");
    return schedule.save(lab, id, w);
  }

  public Appointment book(Profile user, Booking b) {
    var slot = free(b.slotId(), null);
    var tests = b.testIds() == null ? Set.<Long>of() : b.testIds();
    var packages = b.packageIds() == null ? Set.<Long>of() : b.packageIds();
    List<Item> items = new ArrayList<>();
    for (var offer : catalog.menu(slot.labId)) {
      boolean bundled = offer.packageId() != null;
      Long test = bundled ? null : offer.diagnosticTestIds().getFirst();
      if (bundled ? packages.contains(offer.packageId()) : tests.contains(test))
        items.add(
            new Item(
                test, offer.packageId(), offer.name(), offer.price(), offer.diagnosticTestIds()));
    }
    if (items.isEmpty() || items.size() != tests.size() + packages.size())
      throw new ResponseStatusException(BAD_REQUEST, "Select available lab offerings");
    BigDecimal total = items.stream().map(Item::price).reduce(BigDecimal.ZERO, BigDecimal::add);
    long id = schedule.book(user.id(), slot, total, items);
    alerts.event(id, PENDING);
    return detail(null, user.id(), id);
  }

  public List<Appointment> mine(Profile user, Status status, int page, int size) {
    return schedule.list(null, user.id(), null, null, status, page, size);
  }

  public List<Appointment> incoming(
      Profile user, Long selected, LocalDate date, Status status, int page, int size) {
    return schedule.list(lab(user, selected), null, null, date, status, page, size);
  }

  public Appointment incoming(Profile user, Long selected, long id) {
    return detail(lab(user, selected), null, id);
  }

  private Appointment detail(Long lab, Long patient, long id) {
    return schedule.list(lab, patient, id, null, null, 0, 1).stream()
        .findFirst()
        .orElseThrow(this::missing);
  }

  public Appointment cancel(Profile user, long id) {
    return transition(null, user.id(), id, CANCELLED);
  }

  public Appointment change(Profile user, Long selected, long id, Status next) {
    return transition(lab(user, selected), null, id, next);
  }

  private Appointment transition(Long lab, Long patient, long id, Status next) {
    long slot = schedule.slotId(lab, patient, id).orElseThrow(this::missing);
    slots.lock(slot, lab).orElseThrow(this::missing);
    var current = detail(lab, patient, id);
    boolean future = current.startTime().isAfter(Instant.now());
    boolean allowed =
        switch (next) {
          case CONFIRMED -> future && current.status() == PENDING;
          case COMPLETED -> current.status() == CONFIRMED;
          case CANCELLED ->
              future && (current.status() == PENDING || current.status() == CONFIRMED);
          default -> false;
        };
    if (!allowed) throw new ResponseStatusException(CONFLICT, "Invalid status transition");
    schedule.change(lab, patient, id, next);
    alerts.event(id, next);
    return detail(lab, patient, id);
  }
}
