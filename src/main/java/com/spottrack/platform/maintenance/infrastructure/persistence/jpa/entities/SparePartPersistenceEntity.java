package com.spottrack.platform.maintenance.infrastructure.persistence.jpa.entities;

import com.spottrack.platform.shared.infrastructure.persistence.jpa.entities.AuditableAbstractPersistenceEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "spare_parts",
        uniqueConstraints = @UniqueConstraint(name = "uk_spare_parts_branch_name", columnNames = {"branchId", "name"}),
        indexes = @Index(name = "idx_spare_parts_branch", columnList = "branchId"))
@Getter
@Setter
@NoArgsConstructor
public class SparePartPersistenceEntity extends AuditableAbstractPersistenceEntity {

    @Column(nullable = false, unique = true)
    private String sparePartId;

    @Column(nullable = false)
    private String gymId;

    @Column(nullable = false)
    private String branchId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false)
    private int quantityOnHand;

    @Column(nullable = false)
    private int minimumLevel;

    @Column(nullable = false)
    private boolean lowStockAlertRaised;
}
