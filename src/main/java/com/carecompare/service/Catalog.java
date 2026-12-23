package com.carecompare.service;

import static org.springframework.http.HttpStatus.NOT_FOUND;

import com.carecompare.dto.*;
import com.carecompare.entity.*;
import com.carecompare.optimization.Optimizer;
import com.carecompare.repository.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class Catalog {
  private final LabRepository labs;
  private final TestRepository tests;
  private final Optimizer optimizer;

  public Catalog(LabRepository labs, TestRepository tests, Optimizer optimizer) {
    this.labs = labs;
    this.tests = tests;
    this.optimizer = optimizer;
  }

  public List<DiagnosticTest> search(String query) {
    return tests.search(query.trim());
  }

  public DiagnosticTest test(long id) {
    return tests
        .findById(id)
        .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Unknown test"));
  }

  public List<Lab> labs() {
    return labs.findAll();
  }

  public Lab lab(long id) {
    return labs.findById(id)
        .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Unknown lab"));
  }

  private List<Offer> offers(Map<Long, Lab> eligible) {
    return labs.offers(eligible.size() == 1 ? eligible.keySet().iterator().next() : null).stream()
        .filter(row -> eligible.containsKey(row.getLab()))
        .map(
            row -> {
              Lab lab = eligible.get(row.getLab());
              return new Offer(
                  lab.id,
                  lab.name,
                  lab.homeCharge,
                  row.getBundle(),
                  row.getName(),
                  row.getPrice(),
                  row.getHours(),
                  Arrays.stream(row.getMembers().split(",")).map(Long::valueOf).toList());
            })
        .toList();
  }

  public List<Offer> menu(long id, boolean packages) {
    return menu(id).stream().filter(o -> (o.packageId() != null) == packages).toList();
  }

  public List<Offer> menu(long id) {
    return offers(Map.of(id, lab(id)));
  }

  public List<Lab> filter(
      String pin, Boolean wheel, Boolean lift, boolean subsidised, String location) {
    if (pin == null && wheel == null && lift == null && !subsidised && location == null)
      return labs();
    return labs.filter(pin, wheel, lift, subsidised, location);
  }

  public Comparison compare(Request request) {
    return compare(request, null, null, null);
  }

  public Comparison compare(Request request, String pin, Boolean wheel, Boolean lift) {
    var verified =
        filter(pin, wheel, lift, false, null).stream()
            .filter(l -> l.verified)
            .collect(Collectors.toMap(l -> l.id, l -> l));
    return optimizer.compare(request, offers(verified));
  }
}
