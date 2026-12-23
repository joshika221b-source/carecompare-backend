package com.carecompare.dto;

import java.math.BigDecimal;
import java.util.List;

public record Offer(
    long labId,
    String labName,
    BigDecimal homeCharge,
    Long packageId,
    String name,
    BigDecimal price,
    int hours,
    List<Long> diagnosticTestIds) {}
