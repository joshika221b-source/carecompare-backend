package com.carecompare.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "appointment_slots")
public class AppointmentSlot {
  @Id public Long id;
  public long labId;
  public Instant startTime, endTime;
  public boolean active;
}
