package com.carecompare.entity;

import jakarta.persistence.*;
import java.util.Set;

@Entity
@Table(name = "diagnostic_tests")
public class DiagnosticTest {
  @Id public Long id;
  public String name;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(name = "test_aliases", joinColumns = @JoinColumn(name = "test_id"))
  @Column(name = "alias")
  public Set<String> aliases;
}
