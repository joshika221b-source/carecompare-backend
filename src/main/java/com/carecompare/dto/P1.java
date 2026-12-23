package com.carecompare.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public interface P1 {
  enum Status {
    PENDING,
    CONFIRMED,
    COMPLETED,
    CANCELLED
  }

  record Register(
      @NotBlank @Size(max = 120) String fullName,
      @Email @NotBlank @Size(max = 254) String email,
      @NotBlank @Size(min = 8, max = 72) String password,
      @NotBlank @Pattern(regexp = "[+]?[0-9]{10,15}") String phone) {}

  record Login(@NotBlank @Email String email, @NotBlank @Size(max = 72) String password) {}

  record Profile(long id, String fullName, String email, String phone, String role, Long labId) {}

  record Token(String accessToken, Instant expiresAt, Profile user) {}

  record Price(@NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal price) {}

  record Bundle(
      @NotBlank @Size(max = 150) String name,
      @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal price,
      @Positive int hours,
      @NotEmpty Set<@NotNull @Positive Long> testIds) {}

  record Window(@NotNull Instant startTime, @NotNull Instant endTime) {}

  record Slot(long id, long labId, Instant startTime, Instant endTime, boolean active) {}

  record Booking(
      @Positive long slotId,
      Set<@NotNull @Positive Long> testIds,
      Set<@NotNull @Positive Long> packageIds) {}

  record Transition(@NotNull Status status) {}

  record Item(Long testId, Long packageId, String name, BigDecimal price, List<Long> testIds) {}

  record Appointment(
      long id,
      UUID bookingReference,
      long labId,
      String labName,
      String locality,
      long slotId,
      Instant startTime,
      Instant endTime,
      Status status,
      BigDecimal totalAmount,
      Instant cancelledAt,
      String patientName,
      String phone,
      List<Item> items) {}

  record Change(BigDecimal previousPrice, BigDecimal newPrice, long changedBy, Instant changedAt) {}
}
