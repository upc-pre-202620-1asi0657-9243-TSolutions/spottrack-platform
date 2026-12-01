package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories;

import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.SparePartPersistenceEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SparePartJpaRepository extends JpaRepository<SparePartPersistenceEntity, Long> {

    Optional<SparePartPersistenceEntity> findBySparePartId(String sparePartId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SparePartPersistenceEntity s where s.sparePartId = :sparePartId")
    Optional<SparePartPersistenceEntity> findBySparePartIdForUpdate(@Param("sparePartId") String sparePartId);

    List<SparePartPersistenceEntity> findByBranchIdOrderByNameAsc(String branchId);

    boolean existsByBranchIdAndNameIgnoreCase(String branchId, String name);
}
