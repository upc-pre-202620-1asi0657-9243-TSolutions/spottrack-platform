package com.spottrack.platform.shared.application.time;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.function.Supplier;

/**
 * Bridges the two wall clocks the platform deals with.
 * <ul>
 *   <li><b>Storage zone</b>: {@link ZoneId#systemDefault()}. Hibernate hands out and takes in every
 *       {@code LocalDateTime} as a wall clock of the JVM zone (and stores it as UTC because the JDBC URLs
 *       carry {@code serverTimezone=UTC}), so that is the zone the persisted sessions and the
 *       {@code LocalDateTime.now()} calls live in. It is never assumed to be UTC.</li>
 *   <li><b>Gym zone</b>: {@code spottrack.time-zone} (America/Lima by default), the zone in which opening hours,
 *       peak hours and maintenance blocks are expressed.</li>
 * </ul>
 * Only the code that reasons about hours of the day or days of the week needs the gym zone; everything else keeps
 * working in the storage zone untouched.
 */
@Component
public class GymClock {

    private final ZoneId gymZone;
    private final Clock clock;
    private final Supplier<ZoneId> storageZone;

    @Autowired
    public GymClock(@Value("${spottrack.time-zone:America/Lima}") String gymZone, Clock clock) {
        this(ZoneId.of(gymZone), clock, ZoneId::systemDefault);
    }

    public GymClock(ZoneId gymZone, Clock clock, Supplier<ZoneId> storageZone) {
        this.gymZone = gymZone;
        this.clock = clock;
        this.storageZone = storageZone;
    }

    public ZoneId zone() {
        return gymZone;
    }

    public Instant now() {
        return clock.instant();
    }

    public LocalDateTime nowInGym() {
        return LocalDateTime.ofInstant(now(), gymZone);
    }

    public LocalDate todayInGym() {
        return nowInGym().toLocalDate();
    }

    /** Wall clock of a persisted {@code LocalDateTime} (storage zone) as seen on the gym's wall clock. */
    public LocalDateTime toGym(LocalDateTime storage) {
        return LocalDateTime.ofInstant(storage.atZone(storageZone.get()).toInstant(), gymZone);
    }

    /** Wall clock of the gym as the {@code LocalDateTime} to hand to persistence (storage zone). */
    public LocalDateTime toStorage(LocalDateTime gym) {
        return LocalDateTime.ofInstant(gym.atZone(gymZone).toInstant(), storageZone.get());
    }

    public Instant toInstant(LocalDateTime gym) {
        return gym.atZone(gymZone).toInstant();
    }

    public LocalDateTime fromInstant(Instant instant) {
        return LocalDateTime.ofInstant(instant, gymZone);
    }

    /** The instant a persisted {@code LocalDateTime} stands for. */
    public Instant instantOfStorage(LocalDateTime storage) {
        return storage.atZone(storageZone.get()).toInstant();
    }

    /** The {@code LocalDateTime} to persist for an instant. */
    public LocalDateTime storageOf(Instant instant) {
        return LocalDateTime.ofInstant(instant, storageZone.get());
    }
}
