package com.carecompare.repository;

import com.carecompare.entity.Lab;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jpa.repository.*;

public interface LabRepository extends JpaRepository<Lab, Long> {
  @Query(
      value =
          """
          select * from labs where (cast(:pin as text) is null or covered_pincodes @> array[cast(:pin as text)])
          and (cast(:wheel as boolean) is null or wheelchair_accessible=:wheel)
          and (cast(:lift as boolean) is null or has_lift=:lift)
          and (not :subsidised or subsidised)
          and (cast(:location as text) is null or lower(locality)=lower(:location)) order by id
          """,
      nativeQuery = true)
  List<Lab> filter(String pin, Boolean wheel, Boolean lift, boolean subsidised, String location);

  interface Row {
    long getLab();

    Long getBundle();

    String getName();

    BigDecimal getPrice();

    int getHours();

    String getMembers();
  }

  @Query(
      nativeQuery = true,
      value =
          """
          select l.lab_id as lab, cast(null as bigint) as bundle,t.name,l.price,l.hours,
                 cast(t.id as text) as members
          from lab_tests l join diagnostic_tests t on t.id=l.test_id
          where (:labId is null or l.lab_id=:labId)
          union all
          select p.lab_id,p.id,p.name,p.price,p.hours,
                 string_agg(cast(pt.test_id as text),',' order by pt.test_id)
          from packages p join package_tests pt on p.id=pt.package_id
          where p.active and (:labId is null or p.lab_id=:labId) group by p.id order by 1,2,3
          """)
  List<Row> offers(Long labId);
}
