package com.carecompare.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public record Request(
    @NotEmpty List<@NotNull @Positive Long> diagnosticTestIds,
    @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal maxBudget,
    @Positive Integer maxLabVisits,
    @PositiveOrZero @Digits(integer = 12, fraction = 2) BigDecimal estimatedTravelCostPerLab,
    boolean homeCollectionPreferred,
    @Positive Integer maxTurnaroundHours,
    Boolean allowPackages,
    boolean sameLabOnly,
    Mode recommendationMode) {
  public enum Mode {
    CHEAPEST_TOTAL,
    MINIMUM_VISITS,
    FASTEST_REPORTS,
    HOME_COLLECTION,
    BALANCED
  }

  public Request {
    if (recommendationMode == null) recommendationMode = Mode.CHEAPEST_TOTAL;
    if (estimatedTravelCostPerLab == null) estimatedTravelCostPerLab = BigDecimal.ZERO;
    if (allowPackages == null) allowPackages = true;
  }
}
