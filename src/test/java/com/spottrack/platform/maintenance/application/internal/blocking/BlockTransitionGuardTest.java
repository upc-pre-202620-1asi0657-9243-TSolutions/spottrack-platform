package com.spottrack.platform.maintenance.application.internal.blocking;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockTransitionGuardTest {

    private final BlockTransitionGuard guard = new BlockTransitionGuard();

    @Test
    void theMarkHoldsOnlyInsideTheBlockAndIsRestoredEvenOnFailure() {
        assertFalse(guard.isBlockTransition());

        guard.runAsBlock(() -> assertTrue(guard.isBlockTransition()));
        assertFalse(guard.isBlockTransition());

        assertThrows(IllegalStateException.class, () -> guard.runAsBlock(() -> { throw new IllegalStateException(); }));
        assertFalse(guard.isBlockTransition());
    }

    @Test
    void theMarkDoesNotLeakToAnotherThread() throws Exception {
        var seenElsewhere = new AtomicBoolean(true);
        guard.runAsBlock(() -> seenElsewhere.set(CompletableFuture.supplyAsync(guard::isBlockTransition).join()));

        assertFalse(seenElsewhere.get());
    }

    @Test
    void theLockIsReentrantForTheSameThread() {
        assertEquals("inner", guard.withLock(() -> guard.withLock(() -> "inner")));
    }
}
