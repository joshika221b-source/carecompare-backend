package com.carecompare.service;

import com.carecompare.dto.Request;
import com.carecompare.exception.NoPlan;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.*;
import org.springframework.stereotype.Service;

@Service
public class NaturalSearch {
  private final Catalog catalog;
  private final DiagnosticTestMatchingService matching;

  public NaturalSearch(Catalog catalog, DiagnosticTestMatchingService matching) {
    this.catalog = catalog;
    this.matching = matching;
  }

  private static final String[][] AREAS = {
    {"Tambaram", "600045", "tambaram|thambaram|தாம்பரம்|தாம்பரத்தில்"},
    {"Perungalathur", "600063", "perungalathur|perungulathur|பெருங்களத்தூர்"},
    {"Adyar", "600020", "adyar|adayar|அடையார்"},
    {"Anna Nagar", "600040", "anna ?nagar|அண்ணா நகர்"},
    {"T. Nagar", "600017", "t ?nagar|தி நகர்"}
  };

  public Object parse(String query) {
    String s =
        DiagnosticTestMatchingService.normalize(
            query.replace("₹", " rs ").replaceAll("(?<=\\d),(?=\\d{3}\\b)", ""));
    List<Object> ambiguous = new ArrayList<>();
    var pins = Pattern.compile("\\b[1-9][0-9]{5}\\b").matcher(s);
    String pin = pins.find() ? pins.group() : null, area = null;
    if (pins.find()) ambiguous.add("Multiple PIN codes");
    s = pins.replaceAll(" ");
    for (var a : AREAS) {
      var m = Pattern.compile("(?<![\\p{L}\\p{M}])(?:" + a[2] + ")(?![\\p{L}\\p{M}])").matcher(s);
      if (m.find()) {
        if (area != null || pin != null && !pin.equals(a[1])) ambiguous.add("Check area and PIN");
        area = a[0];
        pin = a[1];
        s = m.replaceAll(" ");
      }
    }
    var cost =
        Pattern.compile(
                "(?:under|below|within|budget|rs|inr|less"
                    + " than)\\s*(?:rs\\s*)?\\b(\\d{1,8})\\b|\\b(\\d{1,8})\\s*(?:kulla|rupees|rs|ரூபாய்க்குள்|ரூபாய்)")
            .matcher(s);
    BigDecimal budget =
        cost.find() ? new BigDecimal(cost.group(1) == null ? cost.group(2) : cost.group(1)) : null;
    if (cost.find()) ambiguous.add("Multiple budgets");
    s = cost.replaceAll(" ");
    var visits = Pattern.compile("\\b([1-9][0-9]?)\\s*labs?\\b").matcher(s);
    Integer limit = visits.find() ? Integer.valueOf(visits.group(1)) : null;
    s = visits.replaceAll(" ");
    String home = "home collection|home sample|வீட்டில்|veetla",
        wheel = "wheelchair accessible|wheelchair|சக்கர நாற்காலி",
        lift = "lift|elevator|லிப்ட்";
    boolean h = Pattern.compile(home).matcher(s).find();
    Boolean w = Pattern.compile(wheel).matcher(s).find() ? true : null,
        l = Pattern.compile(lift).matcher(s).find() ? true : null;
    s =
        s.replaceAll(
            home
                + "|"
                + wheel
                + "|"
                + lift
                + "|\\b(?:near|in|with|la|venum|max|maximum|only|at|most|please|and|for|test|tests)\\b|பரிசோதனை",
            " ");
    var result = matching.match(s);
    ambiguous.addAll(result.ambiguousMatches());
    var ids = result.matchedTests().stream().map(t -> t.testId()).toList();
    Map<String, Object> intent = new LinkedHashMap<>();
    intent.put("diagnosticTestIds", ids);
    intent.put("location", area);
    intent.put("pincode", pin);
    intent.put("maxBudget", budget);
    intent.put("homeCollectionPreferred", h);
    intent.put("wheelchairAccessible", w);
    intent.put("hasLift", l);
    intent.put("maxLabVisits", limit);
    boolean clarify = ids.isEmpty() || !ambiguous.isEmpty() || !result.unmatchedTerms().isEmpty();
    List<?> plans = List.of();
    if (!clarify)
      try {
        plans =
            List.of(
                catalog
                    .compare(
                        new Request(ids, budget, limit, null, h, null, true, false, null),
                        pin,
                        w,
                        l)
                    .recommended());
      } catch (NoPlan ignored) {
      }
    return Map.of(
        "originalQuery",
        query,
        "parsedIntent",
        intent,
        "ambiguousTerms",
        ambiguous,
        "unmatchedTerms",
        result.unmatchedTerms(),
        "requiresClarification",
        clarify,
        "results",
        plans);
  }
}
