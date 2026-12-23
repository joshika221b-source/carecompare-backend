package com.carecompare.controller;

import com.carecompare.dto.Offer;
import com.carecompare.dto.P1.*;
import com.carecompare.service.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class P1Api {
  private final Auth auth;
  private final Bookings service;

  public P1Api(Auth auth, Bookings service) {
    this.auth = auth;
    this.service = service;
  }

  @PostMapping("/auth/register")
  @Operation(summary = "register")
  @ResponseStatus(HttpStatus.CREATED)
  public Profile register(@Valid @RequestBody Register r) {
    return auth.register(r);
  }

  @PostMapping("/auth/login")
  @Operation(summary = "login")
  public Token login(@Valid @RequestBody Login r) {
    return auth.login(r);
  }

  @GetMapping("/auth/me")
  @Operation(summary = "me", security = @SecurityRequirement(name = "bearer"))
  public Profile me(@AuthenticationPrincipal Profile user) {
    return user;
  }

  @GetMapping("/labs/{id}/slots")
  @Operation(summary = "available")
  public List<Slot> available(
      @PathVariable long id, @RequestParam(required = false) LocalDate date) {
    return service.available(id, date);
  }

  @PostMapping("/appointments")
  @Operation(summary = "book", security = @SecurityRequirement(name = "bearer"))
  @ResponseStatus(HttpStatus.CREATED)
  public Appointment book(@AuthenticationPrincipal Profile user, @Valid @RequestBody Booking r) {
    return service.book(user, r);
  }

  @GetMapping("/appointments/my")
  @Operation(summary = "mine", security = @SecurityRequirement(name = "bearer"))
  public List<Appointment> mine(
      @AuthenticationPrincipal Profile user,
      @RequestParam(required = false) Status status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return service.mine(user, status, page, size);
  }

  @PatchMapping("/appointments/{id}/cancel")
  @Operation(summary = "cancel", security = @SecurityRequirement(name = "bearer"))
  public Appointment cancel(@AuthenticationPrincipal Profile user, @PathVariable long id) {
    return service.cancel(user, id);
  }

  @GetMapping("/admin/tests")
  @Operation(summary = "tests", security = @SecurityRequirement(name = "bearer"))
  public List<Offer> tests(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab) {
    return service.menu(user, lab, false);
  }

  @PatchMapping("/admin/tests/{id}/price")
  @Operation(summary = "price", security = @SecurityRequirement(name = "bearer"))
  public Price price(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @PathVariable long id,
      @Valid @RequestBody Price r) {
    return service.price(user, lab, id, r);
  }

  @GetMapping("/admin/tests/{id}/price-history")
  @Operation(summary = "history", security = @SecurityRequirement(name = "bearer"))
  public List<Change> history(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @PathVariable long id) {
    return service.history(user, lab, id);
  }

  @GetMapping("/admin/packages")
  @Operation(summary = "packages", security = @SecurityRequirement(name = "bearer"))
  public List<Offer> packages(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab) {
    return service.menu(user, lab, true);
  }

  @PostMapping("/admin/packages")
  @Operation(summary = "create package", security = @SecurityRequirement(name = "bearer"))
  @ResponseStatus(HttpStatus.CREATED)
  public Offer createPackage(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @Valid @RequestBody Bundle r) {
    return service.bundle(user, lab, null, r);
  }

  @PutMapping("/admin/packages/{id}")
  @Operation(summary = "update package", security = @SecurityRequirement(name = "bearer"))
  public Offer updatePackage(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @PathVariable long id,
      @Valid @RequestBody Bundle r) {
    return service.bundle(user, lab, id, r);
  }

  @DeleteMapping("/admin/packages/{id}")
  @Operation(summary = "delete package", security = @SecurityRequirement(name = "bearer"))
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deletePackage(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @PathVariable long id) {
    service.bundle(user, lab, id, null);
  }

  @GetMapping("/admin/slots")
  @Operation(summary = "slots", security = @SecurityRequirement(name = "bearer"))
  public List<Slot> slots(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @RequestParam(required = false) LocalDate date) {
    return service.slots(user, lab, date);
  }

  @PostMapping("/admin/slots")
  @Operation(summary = "create slot", security = @SecurityRequirement(name = "bearer"))
  @ResponseStatus(HttpStatus.CREATED)
  public Slot createSlot(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @Valid @RequestBody Window r) {
    return service.slot(user, lab, null, r);
  }

  @PutMapping("/admin/slots/{id}")
  @Operation(summary = "update slot", security = @SecurityRequirement(name = "bearer"))
  public Slot updateSlot(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @PathVariable long id,
      @Valid @RequestBody Window r) {
    return service.slot(user, lab, id, r);
  }

  @DeleteMapping("/admin/slots/{id}")
  @Operation(summary = "delete slot", security = @SecurityRequirement(name = "bearer"))
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteSlot(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @PathVariable long id) {
    service.slot(user, lab, id, null);
  }

  @GetMapping("/admin/appointments")
  @Operation(summary = "incoming", security = @SecurityRequirement(name = "bearer"))
  public List<Appointment> incoming(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @RequestParam(required = false) LocalDate date,
      @RequestParam(required = false) Status status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return service.incoming(user, lab, date, status, page, size);
  }

  @GetMapping("/admin/appointments/{id}")
  @Operation(summary = "detail", security = @SecurityRequirement(name = "bearer"))
  public Appointment detail(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @PathVariable long id) {
    return service.incoming(user, lab, id);
  }

  @PatchMapping("/admin/appointments/{id}/status")
  @Operation(summary = "change status", security = @SecurityRequirement(name = "bearer"))
  public Appointment changeStatus(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @PathVariable long id,
      @Valid @RequestBody Transition r) {
    return service.change(user, lab, id, r.status());
  }
}
