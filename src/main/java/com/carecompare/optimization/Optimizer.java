package com.carecompare.optimization;

import static com.carecompare.dto.Request.Mode.*;
import static com.carecompare.util.Money.sum;
import static java.math.BigDecimal.ZERO;
import static java.util.Comparator.*;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

import com.carecompare.dto.*;
import com.carecompare.dto.Comparison.*;
import com.carecompare.exception.NoPlan;
import java.math.*;
import java.util.*;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class Optimizer {
  private record Choice(Offer offer, BigInteger tests, int lab, BigDecimal fee) {}

  private record State(BigInteger covered, BigInteger labs) {}

  private record Path(BigDecimal cost, int hours, Path prior, Offer item) {}

  private static final Comparator<Plan> PRICE =
      comparing(Plan::total)
          .thenComparingInt(Plan::labVisits)
          .thenComparingInt(Plan::turnaroundHours);

  public Comparison compare(Request r, List<Offer> catalog) {
    var ids = r.diagnosticTestIds();
    if (ids == null || ids.isEmpty() || new HashSet<>(ids).size() != ids.size())
      throw new ResponseStatusException(BAD_REQUEST, "Provide a nonempty list of unique test IDs.");

    boolean home = r.homeCollectionPreferred() || r.recommendationMode() == HOME_COLLECTION;
    int limit = r.sameLabOnly() ? 1 : Objects.requireNonNullElse(r.maxLabVisits(), ids.size());
    Map<Long, Integer> labs = new HashMap<>();
    List<List<Choice>> choices = new ArrayList<>();
    for (long ignored : ids) choices.add(new ArrayList<>());
    for (var o : catalog) {
      if (home && o.homeCharge() == null) continue;
      if (r.maxTurnaroundHours() != null && o.hours() > r.maxTurnaroundHours()) continue;
      if (o.packageId() != null && !r.allowPackages()) continue;
      if (!ids.containsAll(o.diagnosticTestIds())) continue;
      BigInteger mask = BigInteger.ZERO;
      for (long id : o.diagnosticTestIds()) mask = mask.setBit(ids.indexOf(id));
      var fee = r.estimatedTravelCostPerLab().add(home ? o.homeCharge() : ZERO);
      var choice = new Choice(o, mask, labs.computeIfAbsent(o.labId(), k -> labs.size()), fee);
      for (long id : o.diagnosticTestIds()) choices.get(ids.indexOf(id)).add(choice);
    }
    for (int i = 0; i < ids.size(); i++)
      if (choices.get(i).isEmpty()) throw new NoPlan("No eligible offer for test " + ids.get(i));

    // One search shares prefixes between single-lab and multi-lab solutions.
    // Each layer expands singles and eligible packages for the first missing test.
    List<Plan> plans = new ArrayList<>(solve(choices, limit, Integer.MAX_VALUE, home, r));
    if (plans.isEmpty()) throw new NoPlan("No complete coverage within the lab visit limit.");
    var baseline =
        plans.stream().filter(p -> p.labVisits() == 1).min(PRICE).map(Plan::total).orElse(null);
    var cheapest = Collections.min(plans, PRICE);
    Predicate<Plan> affordable =
        p -> r.maxBudget() == null || p.total().compareTo(r.maxBudget()) <= 0;

    // A cheaper slow prefix may hide a fast plan. Solve at every possible
    // deadline to preserve the price/time frontier, even under a budget.
    if (affordable.test(cheapest)
        && (r.recommendationMode() == FASTEST_REPORTS || r.recommendationMode() == BALANCED)) {
      int max = plans.stream().mapToInt(Plan::turnaroundHours).max().orElseThrow();
      choices.stream()
          .flatMap(List::stream)
          .mapToInt(c -> c.offer.hours())
          .distinct()
          .filter(h -> h < max)
          .forEach(h -> plans.addAll(solve(choices, limit, h, home, r)));
    }
    Comparator<Plan> rank =
        switch (r.recommendationMode()) {
          case MINIMUM_VISITS -> comparingInt(Plan::labVisits).thenComparing(PRICE);
          case FASTEST_REPORTS -> comparingInt(Plan::turnaroundHours).thenComparing(PRICE);
          case BALANCED -> comparing(Optimizer::balancedScore).thenComparing(PRICE);
          default -> PRICE;
        };
    var best = plans.stream().filter(affordable).min(rank).orElse(cheapest);
    var gap = affordable.test(best) ? ZERO : best.total().subtract(r.maxBudget());
    var savings = baseline == null ? null : baseline.subtract(best.total());
    String reason =
        gap.signum() > 0
            ? "Cheapest feasible plan exceeds budget by INR " + gap
            : switch (r.recommendationMode()) {
              case MINIMUM_VISITS -> "Fewest labs within budget";
              case FASTEST_REPORTS -> "Earliest complete reports within budget";
              case HOME_COLLECTION -> "Lowest total with home collection";
              case BALANCED -> "Lowest total after weighting visits and reporting time";
              default -> "Lowest total including applicable fees";
            };
    reason +=
        ". Covers "
            + ids.size()
            + " tests through "
            + best.labVisits()
            + " lab(s) in "
            + best.turnaroundHours()
            + " hours for INR "
            + best.total()
            + ".";
    reason +=
        baseline == null
            ? " No single lab can cover this request."
            : savings.signum() < 0
                ? " Costs INR " + savings.abs() + " more than the cheapest single lab."
                : " Saves INR " + savings + " versus the cheapest single lab.";
    Map<Integer, Plan> byCount = new TreeMap<>();
    for (var p : plans) byCount.merge(p.labVisits(), p, (a, b) -> PRICE.compare(a, b) <= 0 ? a : b);
    return new Comparison(
        new Recommendation(best, baseline, savings, gap, reason), List.copyOf(byCount.values()));
  }

  private static BigDecimal balancedScore(Plan p) {
    return p.total().add(BigDecimal.valueOf(100L * p.labVisits() + 10L * p.turnaroundHours()));
  }

  private List<Plan> solve(
      List<List<Choice>> choices, int limit, int deadline, boolean home, Request r) {
    int n = choices.size();
    List<Map<State, Path>> layers = new ArrayList<>();
    for (int i = 0; i <= n; i++) layers.add(new HashMap<>());
    layers
        .getFirst()
        .put(new State(BigInteger.ZERO, BigInteger.ZERO), new Path(ZERO, 0, null, null));
    BigInteger all = BigInteger.ONE.shiftLeft(n).subtract(BigInteger.ONE);
    for (int i = 0; i < n; i++) {
      for (var entry : layers.get(i).entrySet()) {
        State state = entry.getKey();
        Path path = entry.getValue();
        int next = all.andNot(state.covered).getLowestSetBit();
        for (var c : choices.get(next)) {
          if (c.offer.hours() > deadline) continue;
          boolean fresh = !state.labs.testBit(c.lab);
          if (fresh && state.labs.bitCount() >= limit) continue;
          var cost = path.cost.add(c.offer.price());
          if (fresh) cost = cost.add(c.fee);
          var covered = state.covered.or(c.tests);
          var key = new State(covered, state.labs.setBit(c.lab));
          var layer = layers.get(covered.bitCount());
          var old = layer.get(key);
          int hours = Math.max(path.hours, c.offer.hours());
          if (old == null
              || cost.compareTo(old.cost) < 0
              || cost.compareTo(old.cost) == 0 && hours < old.hours)
            layer.put(key, new Path(cost, hours, path, c.offer));
        }
      }
      layers.get(i).clear();
    }
    Map<Integer, Path> winners = new TreeMap<>();
    layers
        .get(n)
        .forEach(
            (state, path) ->
                winners.merge(
                    state.labs.bitCount(),
                    path,
                    (a, b) ->
                        comparing(Path::cost).thenComparingInt(Path::hours).compare(a, b) <= 0
                            ? a
                            : b));
    List<Plan> result = new ArrayList<>();
    winners.forEach(
        (count, path) -> {
          List<Offer> items = new ArrayList<>();
          Map<Long, BigDecimal> fees = new HashMap<>();
          for (Path step = path; step.item != null; step = step.prior) {
            items.add(step.item);
            if (home) fees.put(step.item.labId(), step.item.homeCharge());
          }
          Collections.reverse(items);
          var singles = sum(items, o -> o.packageId() == null ? o.price() : ZERO);
          var packages = sum(items, o -> o.packageId() != null ? o.price() : ZERO);
          result.add(
              new Plan(
                  count,
                  path.hours,
                  singles,
                  packages,
                  r.estimatedTravelCostPerLab().multiply(BigDecimal.valueOf(count)),
                  sum(fees.values(), x -> x),
                  path.cost,
                  items));
        });
    return result;
  }
}
