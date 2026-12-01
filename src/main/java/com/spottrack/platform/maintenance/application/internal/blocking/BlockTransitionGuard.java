package com.spottrack.platform.maintenance.application.internal.blocking;

import org.springframework.stereotype.Component;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Two small pieces of coordination for the blocks of this process.
 * <ul>
 *   <li>Status changes made by a block itself come back as {@code EquipmentStatusUpdatedIntegrationEvent}s on
 *       the same thread (publishing is synchronous); {@link #runAsBlock} marks them so the ownership handler can
 *       tell them from changes made by somebody else.</li>
 *   <li>{@link #withLock} serialises the reconciler with schedule and cancel requests. The ownership handler
 *       deliberately does not take it: it runs inside the equipment update's transaction and would wait for a lock
 *       held by a thread that is waiting for that very equipment row.</li>
 * </ul>
 */
@Component
public class BlockTransitionGuard {

    private final ThreadLocal<Boolean> blockTransition = ThreadLocal.withInitial(() -> false);
    private final ReentrantLock lock = new ReentrantLock();

    public void runAsBlock(Runnable action) {
        var previous = blockTransition.get();
        blockTransition.set(true);
        try {
            action.run();
        } finally {
            blockTransition.set(previous);
        }
    }

    public boolean isBlockTransition() {
        return blockTransition.get();
    }

    public <T> T withLock(Supplier<T> action) {
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }
}
