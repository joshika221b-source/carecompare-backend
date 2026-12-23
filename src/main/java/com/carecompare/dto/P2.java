package com.carecompare.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;

public interface P2 {
  record Confirmation(
      @Positive long prescriptionId, @NotEmpty List<@Positive @NotNull Long> diagnosticTestIds) {}

  record Estimate(
      @Size(max = 150) String hospitalName,
      @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal quotedTotal,
      List<@Positive @NotNull Long> diagnosticTestIds,
      @Positive Integer maxLabVisits,
      @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal estimatedTravelCostPerLab,
      boolean homeCollectionPreferred,
      @Size(max = 50) List<@NotBlank @Size(max = 150) String> testNames,
      @Size(max = 10000) String extractedText,
      Map<@Positive Long, @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal>
          quotedPrices) {}

  record Visit(
      @Positive long labId,
      @Positive long slotId,
      List<@NotNull @Positive Long> diagnosticTestIds,
      List<@NotNull @Positive Long> packageIds) {}

  record Group(@NotEmpty @Size(max = 20) List<@Valid @NotNull Visit> bookings) {}

  record Pass(@NotBlank @Size(max = 80) String qrPayload) {}

  record Watch(
      @Positive long diagnosticTestId,
      @Positive Long labId,
      @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal targetPrice) {}

  record Wait(@Positive long labId, @Positive long slotId) {}

  record Search(@NotBlank @Size(max = 500) String query) {}

  record Contribution(
      @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal amount,
      boolean anonymous,
      @Pattern(regexp = "DIAGNOSTIC_SUPPORT") String contributionType) {}

  record Verification(@NotNull Boolean verified) {}

  record Review(
      @Positive long appointmentId, @Min(1) @Max(5) int rating, @Size(max = 1000) String comment) {}
}
