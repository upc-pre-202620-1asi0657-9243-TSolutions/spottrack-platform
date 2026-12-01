package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.repositories;

import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus;
import com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities.MaintenanceBlockPersistenceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MaintenanceBlockJpaRepository extends JpaRepository<MaintenanceBlockPersistenceEntity, Long> {

    Optional<MaintenanceBlockPersistenceEntity> findByBlockId(String blockId);

    List<MaintenanceBlockPersistenceEntity> findByStatusIn(Collection<MaintenanceBlockStatus> statuses);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update MaintenanceBlockPersistenceEntity b set b.causedUnavailability = false
            where b.equipmentId = :equipmentId and b.status = com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus.ACTIVE
              and b.causedUnavailability = true""")
    int revokeOwnershipOfActiveBlocks(@Param("equipmentId") String equipmentId);

    @Query("""
            select b from MaintenanceBlockPersistenceEntity b
            where b.equipmentId = :equipmentId and b.status in :statuses
              and b.startsAt < :end and b.endsAt > :start
            order by b.startsAt""")
    List<MaintenanceBlockPersistenceEntity> findOverlapping(@Param("equipmentId") String equipmentId,
                                                            @Param("statuses") Collection<MaintenanceBlockStatus> statuses,
                                                            @Param("start") Instant start, @Param("end") Instant end);

    @Query("""
            select b from MaintenanceBlockPersistenceEntity b
            where b.equipmentId = :equipmentId
              and (:from is null or b.endsAt > :from) and (:to is null or b.startsAt < :to)
            order by b.startsAt""")
    List<MaintenanceBlockPersistenceEntity> findAnyStatusOverlapping(@Param("equipmentId") String equipmentId,
                                                                     @Param("from") Instant from, @Param("to") Instant to);
}
