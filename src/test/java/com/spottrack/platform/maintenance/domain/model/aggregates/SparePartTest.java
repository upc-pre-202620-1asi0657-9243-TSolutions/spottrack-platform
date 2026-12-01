package com.spottrack.platform.maintenance.domain.model.aggregates;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SparePartTest {

    private static SparePart part(int quantity, int minimum) {
        return new SparePart("gym-1", "branch-1", "Banda de rodamiento", quantity, minimum);
    }

    @Test
    void aboveTheMinimumNoAlertIsDue() {
        var part = part(5, 3);
        assertFalse(part.deduct(1));
        assertEquals(4, part.getQuantityOnHand());
        assertFalse(part.isLowStock());
    }

    @Test
    void reachingTheMinimumMakesTheAlertDueButDoesNotMarkItAsSent() {
        var part = part(4, 3);
        assertTrue(part.deduct(1));
        assertTrue(part.isLowStock());
        assertFalse(part.isLowStockAlertRaised());
    }

    @Test
    void theAlertStaysDueOnTheNextUsageUntilItIsMarked() {
        var part = part(4, 3);
        assertTrue(part.deduct(1));
        assertTrue(part.deduct(1), "the first alert was never created, so the next usage must ask again");
    }

    @Test
    void onceMarkedLaterUsagesDoNotAskAgain() {
        var part = part(4, 3);
        part.deduct(1);
        part.markLowStockAlertRaised();
        assertTrue(part.isLowStockAlertRaised());
        assertFalse(part.deduct(1));
        assertFalse(part.needsLowStockAlert());
    }

    @Test
    void markingHasNoEffectWhileTheStockIsAboveTheMinimum() {
        var part = part(5, 3);
        part.markLowStockAlertRaised();
        assertFalse(part.isLowStockAlertRaised());
    }

    @Test
    void aRestockAboveTheMinimumRearmsTheAlert() {
        var part = part(4, 3);
        part.deduct(1);
        part.markLowStockAlertRaised();
        part.restock(5);
        assertFalse(part.isLowStockAlertRaised());
        assertTrue(part.deduct(6), "back at the minimum after the restock: the alert is due again");
    }

    @Test
    void aRestockThatStaysAtTheMinimumDoesNotRearm() {
        var part = part(4, 3);
        part.deduct(2);
        part.markLowStockAlertRaised();
        part.restock(1);
        assertTrue(part.isLowStockAlertRaised());
        assertFalse(part.needsLowStockAlert());
    }

    @Test
    void raisingTheMinimumLevelDoesNotRearmButLoweringItAboveTheStockDoes() {
        var part = part(4, 3);
        part.deduct(1);
        part.markLowStockAlertRaised();
        part.changeMinimumLevel(5);
        assertTrue(part.isLowStockAlertRaised());
        part.changeMinimumLevel(1);
        assertFalse(part.isLowStockAlertRaised());
    }

    @Test
    void anAdjustmentCannotLeaveNegativeStockOrBeZero() {
        var part = part(2, 1);
        assertThrows(IllegalStateException.class, () -> part.adjust(-3));
        assertThrows(IllegalArgumentException.class, () -> part.adjust(0));
        part.adjust(-2);
        assertEquals(0, part.getQuantityOnHand());
    }

    @Test
    void aPositiveAdjustmentAboveTheMinimumRearms() {
        var part = part(3, 3);
        part.deduct(1);
        part.markLowStockAlertRaised();
        part.adjust(10);
        assertFalse(part.isLowStockAlertRaised());
    }

    @Test
    void cannotTakeMoreThanTheStock() {
        var part = part(2, 1);
        assertThrows(IllegalStateException.class, () -> part.deduct(3));
        assertEquals(2, part.getQuantityOnHand());
    }

    @Test
    void rejectsInvalidData() {
        assertThrows(IllegalArgumentException.class, () -> part(-1, 1));
        assertThrows(IllegalArgumentException.class, () -> part(1, -1));
        assertThrows(IllegalArgumentException.class, () -> new SparePart("g", "b", " ", 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new SparePart("g", "b", "x".repeat(81), 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new SparePart(" ", "b", "x", 1, 1));
        assertThrows(IllegalArgumentException.class, () -> part(3, 1).deduct(0));
        assertThrows(IllegalArgumentException.class, () -> part(3, 1).restock(0));
    }
}
