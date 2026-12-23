package com.carecompare.controller;

import com.carecompare.dto.*;
import com.carecompare.entity.*;
import com.carecompare.service.Catalog;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class Api {
  private final Catalog catalog;

  public Api(Catalog catalog) {
    this.catalog = catalog;
  }

  @GetMapping("/health")
  public Map<String, String> health() {
    return Map.of("status", "UP");
  }

  @GetMapping("/tests")
  public List<DiagnosticTest> tests() {
    return catalog.search("");
  }

  @GetMapping("/tests/search")
  public List<DiagnosticTest> search(@RequestParam String query) {
    return catalog.search(query);
  }

  @GetMapping("/tests/{id}")
  public DiagnosticTest test(@PathVariable long id) {
    return catalog.test(id);
  }

  @GetMapping("/labs")
  public List<Lab> labs(
      @RequestParam(required = false)
          @jakarta.validation.constraints.Pattern(regexp = "[1-9][0-9]{5}")
          String pincode,
      @RequestParam(required = false) Boolean wheelchairAccessible,
      @RequestParam(required = false) Boolean hasLift) {
    return catalog.filter(pincode, wheelchairAccessible, hasLift, false, null);
  }

  @GetMapping("/labs/{id}")
  public Lab lab(@PathVariable long id) {
    return catalog.lab(id);
  }

  @GetMapping("/labs/{id}/tests")
  public List<Offer> menu(@PathVariable long id) {
    return catalog.menu(id, false);
  }

  @GetMapping("/labs/{id}/packages")
  public List<Offer> packages(@PathVariable long id) {
    return catalog.menu(id, true);
  }

  @PostMapping("/optimize")
  public Comparison.Recommendation optimize(
      @Valid @RequestBody Request request,
      @RequestParam(required = false)
          @jakarta.validation.constraints.Pattern(regexp = "[1-9][0-9]{5}")
          String pincode,
      @RequestParam(required = false) Boolean wheelchairAccessible,
      @RequestParam(required = false) Boolean hasLift) {
    return catalog.compare(request, pincode, wheelchairAccessible, hasLift).recommended();
  }

  @PostMapping("/compare")
  public Comparison compare(
      @Valid @RequestBody Request request,
      @RequestParam(required = false)
          @jakarta.validation.constraints.Pattern(regexp = "[1-9][0-9]{5}")
          String pincode,
      @RequestParam(required = false) Boolean wheelchairAccessible,
      @RequestParam(required = false) Boolean hasLift) {
    return catalog.compare(request, pincode, wheelchairAccessible, hasLift);
  }
}
