package com.carecompare.repository;

import com.carecompare.entity.DiagnosticTest;
import java.util.List;
import org.springframework.data.jpa.repository.*;

public interface TestRepository extends JpaRepository<DiagnosticTest, Long> {
  @Query(
      """
select distinct t from DiagnosticTest t left join fetch t.aliases
where locate(lower(:term),lower(t.name)) > 0 or exists
(select a from DiagnosticTest d join d.aliases a where d=t and locate(lower(:term),lower(a)) > 0)
order by t.id
""")
  List<DiagnosticTest> search(String term);
}
