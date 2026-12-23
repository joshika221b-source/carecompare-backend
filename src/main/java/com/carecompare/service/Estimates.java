package com.carecompare.service;

import static org.springframework.http.HttpStatus.*;

import com.carecompare.dto.*;
import com.carecompare.dto.P2.*;
import java.math.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class Estimates {
  private final DiagnosticTestMatchingService matching;
  private final Catalog catalog;

  public Estimates(DiagnosticTestMatchingService matching, Catalog catalog) {
    this.matching = matching;
    this.catalog = catalog;
  }

  public Object compare(Estimate e) {
    Set<Long> ids = new LinkedHashSet<>();
    if (e.diagnosticTestIds() != null) ids.addAll(e.diagnosticTestIds());
    var quotes = e.quotedPrices() == null ? Map.<Long, BigDecimal>of() : e.quotedPrices();
    ids.addAll(quotes.keySet());
    List<Object> ambiguous = new ArrayList<>();
    List<String> unknown = new ArrayList<>();
    List<String> texts = new ArrayList<>();
    if (e.testNames() != null) texts.addAll(e.testNames());
    if (e.extractedText() != null) texts.add(e.extractedText());
    for (String text : texts) {
      var result = matching.match(text);
      result.matchedTests().forEach(t -> ids.add(t.testId()));
      ambiguous.addAll(result.ambiguousMatches());
      unknown.addAll(result.unmatchedTerms());
      if (result.matchedTests().isEmpty() && !result.incomplete()) unknown.add("Missing test");
    }
    var known = catalog.search("").stream().map(t -> t.id).toList();
    for (long id : ids) if (!known.contains(id)) unknown.add("Unknown test " + id);
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("hospitalName", e.hospitalName());
    out.put("hospitalTotal", e.quotedTotal());
    out.put("diagnosticTestIds", ids);
    out.put("ambiguousMatches", ambiguous);
    out.put("unmatchedTests", unknown);
    boolean incomplete = ids.isEmpty() || !unknown.isEmpty() || !ambiguous.isEmpty();
    out.put("requiresConfirmation", incomplete);
    if (incomplete) return out;
    var plan =
        catalog
            .compare(
                new Request(
                    List.copyOf(ids),
                    null,
                    e.maxLabVisits(),
                    e.estimatedTravelCostPerLab(),
                    e.homeCollectionPreferred(),
                    null,
                    true,
                    false,
                    null))
            .recommended()
            .plan();
    var savings = e.quotedTotal().subtract(plan.total());
    out.put("optimisedTestCost", plan.individualCost().add(plan.packageCost()));
    out.put("travelCost", plan.travelCost());
    out.put("homeCollectionCost", plan.homeCollectionCost());
    out.put("optimisedTotal", plan.total());
    out.put("savingsAmount", savings);
    out.put(
        "savingsPercentage",
        savings.movePointRight(2).divide(e.quotedTotal(), 2, RoundingMode.HALF_UP));
    out.put("selectedLabs", plan.selections().stream().map(Offer::labId).distinct().toList());
    out.put(
        "itemComparison",
        plan.selections().stream()
            .map(
                o -> {
                  Map<String, Object> item = new LinkedHashMap<>();
                  item.put("offer", o);
                  Map<Long, BigDecimal> prices = new LinkedHashMap<>();
                  for (long id : o.diagnosticTestIds())
                    if (quotes.containsKey(id)) prices.put(id, quotes.get(id));
                  item.put("quotedPrices", prices);
                  return item;
                })
            .toList());
    out.put(
        "disclaimer",
        "Price comparison only. Service quality and clinical equivalence are not assessed.");
    return out;
  }
}
