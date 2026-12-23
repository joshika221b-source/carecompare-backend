package com.carecompare.dto;

import java.math.BigDecimal;
import java.util.List;

public record Comparison(Recommendation recommended, List<Plan> byVisitCount) {
  public record Plan(
      int labVisits,
      int turnaroundHours,
      BigDecimal individualCost,
      BigDecimal packageCost,
      BigDecimal travelCost,
      BigDecimal homeCollectionCost,
      BigDecimal total,
      List<Offer> selections) {}

  public record Recommendation(
      Plan plan,
      BigDecimal singleLabBaseline,
      BigDecimal savings,
      BigDecimal shortfall,
      String explanation) {}
}
