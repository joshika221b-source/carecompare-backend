package com.carecompare;

import static com.carecompare.dto.Request.Mode.*;
import static java.math.BigDecimal.valueOf;
import static org.junit.jupiter.api.Assertions.*;

import com.carecompare.dto.*;
import com.carecompare.exception.NoPlan;
import com.carecompare.optimization.Optimizer;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.web.server.ResponseStatusException;

class OptimizerTest {
  final Optimizer engine = new Optimizer();
  final List<Long> ids = List.of(1L, 2L, 3L, 4L, 5L);
  final List<Offer> offers = new ArrayList<>();

  @BeforeEach
  void fixture() {
    String[] labels = {"CBC", "Thyroid", "Vitamin D", "Lipid", "Blood glucose"};
    int[][] prices = {
      {300, 700, 1500, 600, 100}, {450, 400, 1200, 350, 150}, {350, 650, 800, 500, 200}
    };
    for (int l = 0; l < 3; l++)
      for (int i = 0; i < 5; i++)
        offers.add(
            new Offer(
                l + 1,
                "Lab " + (char) ('A' + l),
                valueOf(80),
                null,
                labels[i],
                valueOf(prices[l][i]),
                6 + l,
                List.of(ids.get(i))));
  }

  Request request(List<Long> tests, BigDecimal budget, Request.Mode mode) {
    return new Request(tests, budget, null, valueOf(150), false, null, true, false, mode);
  }

  @Test
  void exactVisitCosts() {
    var result = engine.compare(request(ids, null, CHEAPEST_TOTAL), offers);
    assertEquals(
        List.of(2650, 2350, 2400),
        result.byVisitCount().stream().map(p -> p.total().intValueExact()).toList());
    var rec = result.recommended();
    assertEquals(2, rec.plan().labVisits());
    assertEquals(valueOf(2350), rec.plan().total());
    assertEquals(valueOf(300), rec.savings());
    assertEquals(
        Set.of("Lab B", "Lab C"),
        new HashSet<>(rec.plan().selections().stream().map(Offer::labName).toList()));
  }

  @Test
  void discountedPackageAndIndividualShareFees() {
    offers.add(new Offer(3, "Lab C", valueOf(80), 1L, "Duo", valueOf(500), 8, List.of(1L, 2L)));
    offers.add(new Offer(3, "Lab C", valueOf(80), 2L, "Extra", valueOf(1), 8, List.of(1L, 2L, 4L)));
    var r = request(ids.subList(0, 3), null, HOME_COLLECTION);
    var p = engine.compare(r, offers).recommended().plan();
    assertEquals(valueOf(1530), p.total());
    assertEquals(valueOf(500), p.packageCost());
    assertEquals(valueOf(80), p.homeCollectionCost());
  }

  @Test
  void impossibleBudgetOverridesPreference() {
    var rec = engine.compare(request(ids, valueOf(2000), MINIMUM_VISITS), offers).recommended();
    assertEquals(valueOf(350), rec.shortfall());
    assertEquals(valueOf(2350), rec.plan().total());
  }

  @Test
  void unavailable() {
    assertThrows(NoPlan.class, () -> engine.compare(request(List.of(99L), null, null), offers));
  }

  @Test
  void invalidLists() {
    for (var list : List.of(List.<Long>of(), List.of(1L, 1L))) {
      var e =
          assertThrows(
              ResponseStatusException.class,
              () -> engine.compare(request(list, null, null), offers));
      assertEquals(400, e.getStatusCode().value());
    }
  }

  @Test
  void visitAndTimeConstraints() {
    var r = new Request(ids, null, 1, valueOf(150), false, 7, false, false, null);
    assertEquals(valueOf(2700), engine.compare(r, offers).recommended().plan().total());
    assertEquals(
        6,
        engine
            .compare(request(ids, null, FASTEST_REPORTS), offers)
            .recommended()
            .plan()
            .turnaroundHours());
    assertEquals(
        7,
        engine
            .compare(request(ids, valueOf(2800), FASTEST_REPORTS), offers)
            .recommended()
            .plan()
            .turnaroundHours());
    assertEquals(
        1,
        engine
            .compare(request(ids, null, MINIMUM_VISITS), offers)
            .recommended()
            .plan()
            .labVisits());
  }
}
