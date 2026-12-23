package com.carecompare.util;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.function.Function;

public final class Money {
  private Money() {}

  public static <T> BigDecimal sum(Collection<T> items, Function<T, BigDecimal> amount) {
    return items.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
  }
}
