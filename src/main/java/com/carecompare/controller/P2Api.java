package com.carecompare.controller;

import com.carecompare.dto.P1.Profile;
import com.carecompare.dto.P2.*;
import com.carecompare.service.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class P2Api {
  private final Prescriptions prescriptions;
  private final PrescriptionExtractionService reader;
  private final Estimates estimates;
  private final GroupBookings groups;
  private final Community community;
  private final Alerts alerts;
  private final NaturalSearch natural;
  private final Catalog catalog;
  private final Dashboard dashboard;

  public P2Api(
      Prescriptions prescriptions,
      PrescriptionExtractionService reader,
      Estimates estimates,
      GroupBookings groups,
      Community community,
      Alerts alerts,
      NaturalSearch natural,
      Catalog catalog,
      Dashboard dashboard) {
    this.prescriptions = prescriptions;
    this.reader = reader;
    this.estimates = estimates;
    this.groups = groups;
    this.community = community;
    this.alerts = alerts;
    this.natural = natural;
    this.catalog = catalog;
    this.dashboard = dashboard;
  }

  @PostMapping(value = "/prescriptions/extract", consumes = "multipart/form-data")
  @Operation(summary = "extract", security = @SecurityRequirement(name = "bearer"))
  public Object extract(
      @AuthenticationPrincipal Profile user,
      @RequestPart("file") MultipartFile file,
      @RequestParam(defaultValue = "false") boolean consent) {
    return prescriptions.save(user.id(), reader.extract(file, consent));
  }

  @PostMapping(value = "/prescriptions/confirm")
  @Operation(summary = "confirm", security = @SecurityRequirement(name = "bearer"))
  public Object confirm(@AuthenticationPrincipal Profile user, @Valid @RequestBody Confirmation r) {
    return prescriptions.confirm(user.id(), r);
  }

  @GetMapping(value = "/prescriptions/my")
  @Operation(summary = "history", security = @SecurityRequirement(name = "bearer"))
  public Object history(
      @AuthenticationPrincipal Profile user,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return prescriptions.history(user.id(), page, size);
  }

  @PostMapping(value = "/compare/hospital-estimate")
  @Operation(summary = "estimate", security = @SecurityRequirement(name = "bearer"))
  public Object estimate(@Valid @RequestBody Estimate r) {
    return estimates.compare(r);
  }

  @PostMapping(value = "/appointments/multi-book")
  @Operation(summary = "multi book", security = @SecurityRequirement(name = "bearer"))
  public Object multiBook(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "Idempotency-Key", required = false) String key,
      @Valid @RequestBody Group r) {
    return groups.book(user, r, key);
  }

  @GetMapping(value = "/appointments/{id}/pass")
  @Operation(summary = "pass", security = @SecurityRequirement(name = "bearer"))
  public Object pass(
      @AuthenticationPrincipal Profile user,
      @PathVariable long id,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab) {
    return groups.pass(user, lab, id);
  }

  @PostMapping(value = "/admin/passes/verify")
  @Operation(summary = "check pass", security = @SecurityRequirement(name = "bearer"))
  public Object checkPass(
      @AuthenticationPrincipal Profile user,
      @RequestHeader(value = "X-Lab-Id", required = false) Long lab,
      @Valid @RequestBody Pass r) {
    return groups.verify(user, lab, r);
  }

  @GetMapping(value = "/tests/{id}/explain")
  @Operation(summary = "explain")
  public Object explain(@PathVariable long id) {
    return community.explain(id);
  }

  @PostMapping(value = "/alerts/price-watch")
  @Operation(summary = "watch", security = @SecurityRequirement(name = "bearer"))
  public Object watch(@AuthenticationPrincipal Profile user, @Valid @RequestBody Watch r) {
    return alerts.watch(user.id(), r);
  }

  @GetMapping(value = "/alerts/price-watch/my")
  @Operation(summary = "watches", security = @SecurityRequirement(name = "bearer"))
  public Object watches(@AuthenticationPrincipal Profile user) {
    return alerts.watches(user.id());
  }

  @DeleteMapping(value = "/alerts/price-watch/{id}")
  @Operation(summary = "stop watch", security = @SecurityRequirement(name = "bearer"))
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void stopWatch(@AuthenticationPrincipal Profile user, @PathVariable long id) {
    alerts.remove(user.id(), id, false);
  }

  @PostMapping(value = "/alerts/slot-waitlist")
  @Operation(summary = "join waitlist", security = @SecurityRequirement(name = "bearer"))
  public Object joinWaitlist(@AuthenticationPrincipal Profile user, @Valid @RequestBody Wait r) {
    return alerts.join(user.id(), r);
  }

  @GetMapping(value = "/alerts/slot-waitlist/my")
  @Operation(summary = "waitlists", security = @SecurityRequirement(name = "bearer"))
  public Object waitlists(@AuthenticationPrincipal Profile user) {
    return alerts.waits(user.id());
  }

  @DeleteMapping(value = "/alerts/slot-waitlist/{id}")
  @Operation(summary = "leave waitlist", security = @SecurityRequirement(name = "bearer"))
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void leaveWaitlist(@AuthenticationPrincipal Profile user, @PathVariable long id) {
    alerts.remove(user.id(), id, true);
  }

  @GetMapping(value = "/notifications/my")
  @Operation(summary = "notifications", security = @SecurityRequirement(name = "bearer"))
  public Object notifications(
      @AuthenticationPrincipal Profile user,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
      @RequestParam(defaultValue = "false") boolean unreadOnly) {
    return alerts.inbox(user.id(), unreadOnly, page, size);
  }

  @GetMapping(value = "/notifications/unread-count")
  @Operation(summary = "unread", security = @SecurityRequirement(name = "bearer"))
  public Object unread(@AuthenticationPrincipal Profile user) {
    return alerts.count(user.id());
  }

  @PatchMapping(value = "/notifications/{id}/read")
  @Operation(summary = "mark read", security = @SecurityRequirement(name = "bearer"))
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void markRead(@AuthenticationPrincipal Profile user, @PathVariable long id) {
    alerts.read(user.id(), id);
  }

  @PatchMapping(value = "/notifications/read-all")
  @Operation(summary = "mark all read", security = @SecurityRequirement(name = "bearer"))
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void markAllRead(@AuthenticationPrincipal Profile user) {
    alerts.read(user.id(), null);
  }

  @PostMapping(value = "/search/natural")
  @Operation(summary = "search")
  public Object search(@Valid @RequestBody Search r) {
    return natural.parse(r.query());
  }

  @GetMapping(value = "/schemes")
  @Operation(summary = "schemes")
  public Object schemes(
      @RequestParam(required = false)
          @jakarta.validation.constraints.Pattern(regexp = "[1-9][0-9]{5}")
          String pincode,
      @RequestParam(required = false) String location) {
    return community.schemes(location, pincode);
  }

  @GetMapping(value = "/labs/subsidised")
  @Operation(summary = "subsidised")
  public Object subsidised(
      @RequestParam(required = false)
          @jakarta.validation.constraints.Pattern(regexp = "[1-9][0-9]{5}")
          String pincode,
      @RequestParam(required = false) String location) {
    return catalog.filter(pincode, null, null, true, location);
  }

  @PostMapping(value = "/sponsorships")
  @Operation(summary = "sponsor", security = @SecurityRequirement(name = "bearer"))
  public Object sponsor(@AuthenticationPrincipal Profile user, @Valid @RequestBody Contribution r) {
    return community.sponsor(user.id(), r);
  }

  @GetMapping(value = "/sponsorships/impact")
  @Operation(summary = "impact")
  public Object impact() {
    return community.impact();
  }

  @GetMapping(value = "/admin/users")
  @Operation(summary = "users", security = @SecurityRequirement(name = "bearer"))
  public Object users(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
      @RequestParam(defaultValue = "") String search,
      @RequestParam(required = false) String role) {
    return dashboard.users(search, role, page, size);
  }

  @GetMapping(value = "/admin/labs")
  @Operation(summary = "labs", security = @SecurityRequirement(name = "bearer"))
  public Object labs() {
    return dashboard.labs();
  }

  @PatchMapping(value = "/admin/labs/{id}/verification")
  @Operation(summary = "verify", security = @SecurityRequirement(name = "bearer"))
  public Object verify(
      @AuthenticationPrincipal Profile user,
      @PathVariable long id,
      @Valid @RequestBody Verification r) {
    return dashboard.verify(user.id(), id, r.verified());
  }

  @GetMapping(value = "/admin/analytics")
  @Operation(summary = "analytics", security = @SecurityRequirement(name = "bearer"))
  public Object analytics(
      @RequestParam(required = false) LocalDate from,
      @RequestParam(required = false) LocalDate to) {
    return dashboard.analytics(from, to);
  }

  @PostMapping(value = "/labs/{id}/reviews")
  @Operation(summary = "review", security = @SecurityRequirement(name = "bearer"))
  public Object review(
      @AuthenticationPrincipal Profile user, @PathVariable long id, @Valid @RequestBody Review r) {
    return community.review(user.id(), id, r);
  }

  @GetMapping(value = "/labs/{id}/reviews")
  @Operation(summary = "reviews")
  public Object reviews(
      @PathVariable long id,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
      @RequestParam(defaultValue = "newest") String sort) {
    return community.reviews(id, page, size, sort);
  }
}
