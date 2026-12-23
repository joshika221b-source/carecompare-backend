package com.carecompare.repository;

import com.carecompare.entity.AppointmentSlot;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;

public interface SlotRepository extends JpaRepository<AppointmentSlot, Long> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from AppointmentSlot s where s.id=:id and (:lab is null or s.labId=:lab)")
  Optional<AppointmentSlot> lock(long id, Long lab);
}
