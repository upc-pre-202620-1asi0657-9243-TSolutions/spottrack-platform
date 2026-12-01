package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities;

import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceBlockStatus;
import com.spottrack.platform.shared.infrastructure.persistence.jpa.entities.AuditableAbstractPersistenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "maintenance_blocks", indexes = {
        @Index(name = "idx_maintenance_blocks_equipment", columnList = "equipmentId"),
        @Index(name = "idx_maintenance_blocks_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
public class MaintenanceBlockPersistenceEntity extends AuditableAbstractPersistenceEntity {

    @Column(nullable = false, unique = true)
    private String blockId;

    @Column(nullable = false)
    private String equipmentId;

    @Column(nullable = true)
    private Long scheduledByAdminUserId;

    @Column(nullable = true, length = 500)
    private String reason;

    @Column(nullable = false)
    private Instant startsAt;

    @Column(nullable = false)
    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MaintenanceBlockStatus status;

    @Column(nullable = false)
    private boolean causedUnavailability;
}
