package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities;

import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartMovementType;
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
@Table(name = "spare_part_movements", indexes = {
        @Index(name = "idx_spare_part_movements_part", columnList = "sparePartId"),
        @Index(name = "idx_spare_part_movements_ticket", columnList = "ticketId")
})
@Getter
@Setter
@NoArgsConstructor
public class SparePartMovementPersistenceEntity extends AuditableAbstractPersistenceEntity {

    @Column(nullable = false, unique = true)
    private String movementId;

    @Column(nullable = false)
    private String sparePartId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SparePartMovementType type;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private int quantityAfter;

    @Column(nullable = true)
    private String ticketId;

    @Column(nullable = true)
    private Long performedByUserId;

    @Column(nullable = true, length = 500)
    private String reason;

    @Column(nullable = false)
    private Instant occurredAt;
}
