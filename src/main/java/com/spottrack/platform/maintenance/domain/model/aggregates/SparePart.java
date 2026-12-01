package com.spottrack.platform.maintenance.domain.model.aggregates;

import com.spottrack.platform.maintenance.domain.model.valueobjects.SparePartId;
import com.spottrack.platform.shared.domain.model.aggregates.AbstractDomainAggregateRoot;
import lombok.Getter;

import java.util.UUID;

/**
 * The stock of one spare part in one branch.
 *
 * <p>{@code lowStockAlertRaised} makes the restock alert fire once: it is set only after the alert was actually
 * created ({@link #markLowStockAlertRaised()}), so a usage that leaves the stock at or below the minimum level keeps
 * asking for the alert until one exists. It is cleared when the stock goes back above the minimum.</p>
 */
@Getter
public class SparePart extends AbstractDomainAggregateRoot<SparePart> {

    public static final int MAX_NAME_LENGTH = 80;

    private SparePartId sparePartId;
    private String gymId;
    private String branchId;
    private String name;
    private int quantityOnHand;
    private int minimumLevel;
    private boolean lowStockAlertRaised;

    protected SparePart() {}

    public SparePart(String gymId, String branchId, String name, int initialQuantity, int minimumLevel) {
        requireNotBlank(gymId, "gymId");
        requireNotBlank(branchId, "branchId");
        requireValidName(name);
        if (initialQuantity < 0) {
            throw new IllegalArgumentException("The initial quantity must not be negative");
        }
        requireValidMinimum(minimumLevel);
        this.sparePartId = new SparePartId(UUID.randomUUID().toString());
        this.gymId = gymId;
        this.branchId = branchId;
        this.name = name.trim();
        this.quantityOnHand = initialQuantity;
        this.minimumLevel = minimumLevel;
        this.lowStockAlertRaised = false;
    }

    public SparePart(String sparePartId, String gymId, String branchId, String name, int quantityOnHand,
                     int minimumLevel, boolean lowStockAlertRaised) {
        this.sparePartId = new SparePartId(sparePartId);
        this.gymId = gymId;
        this.branchId = branchId;
        this.name = name;
        this.quantityOnHand = quantityOnHand;
        this.minimumLevel = minimumLevel;
        this.lowStockAlertRaised = lowStockAlertRaised;
    }

    public boolean isLowStock() {
        return quantityOnHand <= minimumLevel;
    }

    public boolean hasEnough(int units) {
        return quantityOnHand >= units;
    }

    /** True while the stock is at or below the minimum and no restock alert has been created for it yet. */
    public boolean needsLowStockAlert() {
        return isLowStock() && !lowStockAlertRaised;
    }

    /** Records that the restock alert exists; it has no effect when the stock is above the minimum again. */
    public void markLowStockAlertRaised() {
        if (isLowStock()) {
            this.lowStockAlertRaised = true;
        }
    }

    /** Takes units out for a repair; returns true when the restock alert is still due after this usage. */
    public boolean deduct(int units) {
        requirePositive(units);
        if (!hasEnough(units)) {
            throw new IllegalStateException("Only " + quantityOnHand + " unit(s) of " + name + " are in stock");
        }
        this.quantityOnHand -= units;
        return needsLowStockAlert();
    }

    public void restock(int units) {
        requirePositive(units);
        this.quantityOnHand += units;
        rearmIfAboveMinimum();
    }

    /** Signed correction of the stock; the result must not be negative. */
    public void adjust(int delta) {
        if (delta == 0) {
            throw new IllegalArgumentException("The adjustment must not be zero");
        }
        if (quantityOnHand + delta < 0) {
            throw new IllegalStateException("The adjustment would leave " + (quantityOnHand + delta) + " unit(s) of " + name);
        }
        this.quantityOnHand += delta;
        rearmIfAboveMinimum();
    }

    public void changeMinimumLevel(int minimumLevel) {
        requireValidMinimum(minimumLevel);
        this.minimumLevel = minimumLevel;
        rearmIfAboveMinimum();
    }

    private void rearmIfAboveMinimum() {
        if (quantityOnHand > minimumLevel) {
            this.lowStockAlertRaised = false;
        }
    }

    private static void requirePositive(int units) {
        if (units < 1) {
            throw new IllegalArgumentException("The quantity must be at least 1");
        }
    }

    private static void requireValidMinimum(int minimumLevel) {
        if (minimumLevel < 0) {
            throw new IllegalArgumentException("The minimum level must not be negative");
        }
    }

    private static void requireValidName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("The name must not be blank");
        }
        if (name.trim().length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("The name must have at most " + MAX_NAME_LENGTH + " characters");
        }
    }

    private static void requireNotBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be null or blank");
        }
    }
}
