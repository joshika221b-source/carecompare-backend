package com.carecompare.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "labs")
public class Lab {
  @Id public Long id;
  public String name;
  public String locality;
  public boolean verified;
  public Boolean wheelchairAccessible, hasLift;
  public boolean subsidised;

  @Column(columnDefinition = "text[]")
  public String[] coveredPincodes;

  public BigDecimal homeCharge;
}
