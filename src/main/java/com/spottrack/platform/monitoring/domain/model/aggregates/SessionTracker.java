package com.spottrack.platform.monitoring.domain.model.aggregates;

import com.spottrack.platform.monitoring.domain.model.commands.CreateSessionTrackerCommand;
import com.spottrack.platform.monitoring.domain.model.events.MotionCapturedEvent;
import com.spottrack.platform.monitoring.domain.model.events.SessionTimeCalculatedEvent;
import com.spottrack.platform.monitoring.domain.model.events.UsageSessionEndedEvent;
import com.spottrack.platform.monitoring.domain.model.events.UsageSessionVerifiedEvent;
import com.spottrack.platform.monitoring.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.ReservationId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.SessionTrackerId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.UsageActivity;
import com.spottrack.platform.shared.domain.model.aggregates.AbstractDomainAggregateRoot;
import lombok.Getter;
import lombok.Setter;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

@Getter
@Setter
public class SessionTracker extends AbstractDomainAggregateRoot {
    /** Idle time after the last activity (or after creation, for a walk-up that never saw any) that ends a session. */
    public static final Duration INACTIVITY_LIMIT = Duration.ofMinutes(3);
    /** Longest window a single motion signal may claim, so one bad durationMs can't keep a machine busy for hours. */
    public static final Duration MAX_ACTIVITY_WINDOW = Duration.ofHours(1);

    /**
     * For security measures, we will use uuids as secondary Ids aside from the real DB Long Ids
     */
    Long id;
    SessionTrackerId sessionTrackerId;
    UsageActivity usageActivity;
    /**
     * id of the equipment being used — always present, regardless of whether
     * usage is tied to a reservation.
     */
    EquipmentId equipmentId;
    /**
     * id of the reservation that the session tracker is monitoring; null for
     * walk-up usage (equipment used without a booked reservation).
     */
    ReservationId reservationId;
    boolean sessionIsInactive;
    boolean sessionIsActive;
    /**
     * First motion captured for this session; null until a sensor sees movement.
     * Reservation trackers are born before anyone touches the machine, so
     * createdAt can't stand in for when the equipment really started being used.
     */
    LocalDateTime firstActivityAt;
    LocalDateTime lastActivityAt;
    /**
     * End of the activity window announced by the sensor (signal received + its durationMs);
     * null until a signal carries a duration. The machine counts as in use up to here even
     * when no further signal arrives.
     */
    LocalDateTime activeUntil;
    LocalDateTime createdAt;

    public SessionTracker(CreateSessionTrackerCommand command){
        this.sessionTrackerId = command.sessionTrackerId();
        this.equipmentId = command.equipmentId();
        this.reservationId = command.reservationId();
        this.usageActivity = command.usageActivity();
        this.sessionIsInactive = command.sessionIsInactive();
        this.sessionIsActive = command.sessionIsActive();
        this.createdAt = LocalDateTime.now();
    }


    public SessionTracker(Long id, String sessionTrackerId, String equipmentId, String reservationId, LocalTime continousActivity, LocalTime seconds, boolean sessionIsActive, boolean sessionIsInactive, LocalDateTime firstActivityAt, LocalDateTime lastActivityAt, LocalDateTime activeUntil, LocalDateTime createdAt){
        this.id = id;
        this.sessionTrackerId = new SessionTrackerId(sessionTrackerId);
        this.equipmentId = new EquipmentId(equipmentId);
        this.reservationId = reservationId != null ? new ReservationId(reservationId) : null;
        this.usageActivity = new UsageActivity(continousActivity, seconds);
        this.sessionIsActive = sessionIsActive;
        this.sessionIsInactive = sessionIsInactive;
        this.firstActivityAt = firstActivityAt;
        this.lastActivityAt = lastActivityAt;
        this.activeUntil = activeUntil;
        this.createdAt = createdAt;
    }

    /**
     * Records a motion event and refreshes continuousActivity to the elapsed
     * wall-clock time since the session began. The true activity reported at the
     * end is measured from firstActivityAt to the end of the activity (see
     * activityEnd()), never from continuousActivity.
     */
    public void recordActivity() {
        recordActivity(Duration.ZERO);
    }

    /**
     * Same as recordActivity(), and the sensor also announced the machine stays in use for
     * {@code activityWindow} from now: activeUntil only moves forward, capped at MAX_ACTIVITY_WINDOW.
     */
    public void recordActivity(Duration activityWindow) {
        this.lastActivityAt = LocalDateTime.now();
        if (this.firstActivityAt == null) {
            this.firstActivityAt = this.lastActivityAt;
        }
        if (activityWindow != null && activityWindow.isPositive()) {
            var window = activityWindow.compareTo(MAX_ACTIVITY_WINDOW) > 0 ? MAX_ACTIVITY_WINDOW : activityWindow;
            var until = this.lastActivityAt.plus(window);
            if (this.activeUntil == null || until.isAfter(this.activeUntil)) {
                this.activeUntil = until;
            }
        }
        if (this.createdAt != null) {
            var elapsedSinceCreation = elapsed(this.createdAt, this.lastActivityAt);
            this.usageActivity = new UsageActivity(
                    LocalTime.MIDNIGHT.plus(elapsedSinceCreation),
                    this.usageActivity.seconds());
        }
    }

    /**
     * Captured motion keeps the session's activity clock fresh, which is what
     * prevents the inactivity policy from ending the session prematurely.
     */
    public void captureMotionSensorReading(boolean detected) {
        captureMotionSensorReading(detected, Duration.ZERO);
    }

    public void captureMotionSensorReading(boolean detected, Duration activityWindow) {
        if (detected) {
            recordActivity(activityWindow);
        }
        registerDomainEvent(new MotionCapturedEvent(this.sessionTrackerId, detected));
    }

    /**
     * A session is inactive once INACTIVITY_LIMIT has passed since its activity ended. A walk-up
     * tracker that never saw activity gets the same limit from its creation; a reservation tracker
     * that never saw activity stays alive and ends with its reservation.
     */
    public boolean verifyUsageSession() {
        var now = LocalDateTime.now();
        var end = activityEnd();
        if (end != null) {
            sessionIsInactive = elapsed(end, now).compareTo(INACTIVITY_LIMIT) >= 0;
        } else {
            sessionIsInactive = reservationId == null && createdAt != null
                    && elapsed(createdAt, now).compareTo(INACTIVITY_LIMIT) >= 0;
        }
        registerDomainEvent(new UsageSessionVerifiedEvent(this.sessionTrackerId));
        return sessionIsInactive;
    }

    public void endSession(){
        this.sessionIsActive= false;
        this.sessionIsInactive = true;
        registerDomainEvent(new UsageSessionEndedEvent(
                this.sessionTrackerId,
                this.equipmentId.uuid(),
                this.reservationId != null ? this.reservationId.uuid() : null));
    }


    /**
     * When the equipment stopped being used: the later of the last signal and the window it
     * announced. Null when the session never captured motion.
     */
    private LocalDateTime activityEnd() {
        if (lastActivityAt == null) {
            return activeUntil;
        }
        return activeUntil != null && activeUntil.isAfter(lastActivityAt) ? activeUntil : lastActivityAt;
    }

    /**
     * activityEnd() as of now: a window that hasn't elapsed yet only counts up to the present. Null when the
     * session never captured motion. Same end a finished session is reported with (see calculateSessionTime()).
     */
    public LocalDateTime activityEndAsOf(LocalDateTime now) {
        var end = activityEnd();
        return end != null && end.isAfter(now) ? now : end;
    }

    /**
     * True activity is the span from the first motion to the end of the activity, never negative.
     * A Duration, not a LocalTime, so it can't wrap past midnight. A session that never captured
     * motion reports zero.
     */
    private Duration computeTrueActivity() {
        if (firstActivityAt == null) {
            return Duration.ZERO;
        }
        var activity = elapsed(firstActivityAt, activityEndAsOf(LocalDateTime.now()));
        return activity.isNegative() ? Duration.ZERO : activity;
    }

    /** Elapsed time between two wall-clock readings, measured on the instant line of the system zone. */
    private static Duration elapsed(LocalDateTime from, LocalDateTime to) {
        var zone = ZoneId.systemDefault();
        return Duration.between(from.atZone(zone).toInstant(), to.atZone(zone).toInstant());
    }

    /**
     * Read-only preview of the current true activity — safe to call on a still-active
     * session, doesn't mutate state or fire any event. This is what an admin "peek"
     * action should use.
     */
    public Duration peekTrueActivity() {
        return computeTrueActivity();
    }

    /**
     * Finalizes the session's activity for reporting: computes the true activity and
     * fires SessionTimeCalculatedEvent, which (via SessionTimeCalculatedEventHandler)
     * reports it to Analytics and deletes this tracker. Only meant to be called once a
     * session has actually ended (see UsageSessionEndedEventHandler) — calling this on
     * a still-active session will delete it prematurely.
     */
    public Duration calculateSessionTime() {
        var trueActivity = computeTrueActivity();
        var endedAt = this.firstActivityAt != null ? activityEndAsOf(LocalDateTime.now()) : null;
        registerDomainEvent(new SessionTimeCalculatedEvent(
                this.sessionTrackerId, this.equipmentId, trueActivity.toSeconds(), this.firstActivityAt, endedAt));
        return trueActivity;
    }

}
