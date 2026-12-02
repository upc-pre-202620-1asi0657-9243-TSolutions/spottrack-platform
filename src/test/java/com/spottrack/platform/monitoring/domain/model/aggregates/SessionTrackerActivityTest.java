package com.spottrack.platform.monitoring.domain.model.aggregates;

import com.spottrack.platform.monitoring.domain.model.events.SessionTimeCalculatedEvent;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionTrackerActivityTest {

    private static SessionTracker tracker(LocalTime continuousActivity, LocalDateTime lastActivityAt, LocalDateTime createdAt) {
        return new SessionTracker(1L, "tracker-1", "eq-1", null, continuousActivity, LocalTime.MIDNIGHT,
                true, false, lastActivityAt, lastActivityAt, null, createdAt);
    }

    private static SessionTracker tracker(String reservationId, LocalDateTime firstActivityAt, LocalDateTime lastActivityAt,
                                          LocalDateTime activeUntil, LocalDateTime createdAt) {
        return new SessionTracker(1L, "tracker-1", "eq-1", reservationId, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT,
                true, false, firstActivityAt, lastActivityAt, activeUntil, createdAt);
    }

    private static void assertBetween(Duration min, Duration max, Duration actual) {
        assertTrue(actual.compareTo(min) >= 0 && actual.compareTo(max) <= 0, "duration was " + actual);
    }

    @Test
    void recordActivitySetsTheContinuousActivityToTheTimeSinceCreation() {
        var tracker = tracker(LocalTime.MIDNIGHT, null, LocalDateTime.now().minusMinutes(10));

        tracker.recordActivity();

        var continuous = Duration.between(LocalTime.MIDNIGHT, tracker.getUsageActivity().continuousActivity());
        assertTrue(continuous.compareTo(Duration.ofMinutes(10)) >= 0 && continuous.compareTo(Duration.ofMinutes(11)) < 0,
                "continuous activity was " + continuous);
        assertEquals(tracker.getLastActivityAt(), tracker.getFirstActivityAt());
    }

    @Test
    void verifyUsageSessionFlagsASessionIdleForThreeMinutes() {
        var tracker = tracker(LocalTime.MIDNIGHT, LocalDateTime.now().minusMinutes(4), LocalDateTime.now().minusMinutes(20));

        assertTrue(tracker.verifyUsageSession());
    }

    @Test
    void verifyUsageSessionKeepsARecentlyActiveSessionAlive() {
        var tracker = tracker(LocalTime.MIDNIGHT, LocalDateTime.now().minusMinutes(1), LocalDateTime.now().minusMinutes(20));

        assertFalse(tracker.verifyUsageSession());
    }

    @Test
    void peekTrueActivitySpansFromTheFirstToTheLastActivity() {
        var now = LocalDateTime.now();
        var tracker = tracker(null, now.minusMinutes(30), now.minusMinutes(5), null, now.minusMinutes(40));

        assertEquals(Duration.ofMinutes(25), tracker.peekTrueActivity());
    }

    @Test
    void peekTrueActivityIsZeroWithoutAnyRecordedActivity() {
        assertEquals(Duration.ZERO, tracker(LocalTime.of(0, 30), null, LocalDateTime.now()).peekTrueActivity());
    }

    // --- a single motion followed by idle time must not wrap below midnight (~1437 min) ---

    @Test
    void singleMotionThenIdleReportsZeroNotAWrappedDay() {
        var now = LocalDateTime.now();
        var tracker = tracker(null, now.minusMinutes(3), now.minusMinutes(3), null, now.minusMinutes(3));

        var trueActivity = tracker.calculateSessionTime();

        assertEquals(Duration.ZERO, trueActivity);
        var event = assertInstanceOf(SessionTimeCalculatedEvent.class, tracker.domainEvents().iterator().next());
        assertEquals(0L, event.trueActivitySeconds());
    }

    @Test
    void sessionLongerThanADayIsNotWrapped() {
        var now = LocalDateTime.now();
        var tracker = tracker(null, now.minusHours(26), now.minusMinutes(1), null, now.minusHours(26));

        var event = calculate(tracker);

        assertEquals(Duration.ofHours(26).minusMinutes(1).toSeconds(), event.trueActivitySeconds());
    }

    // --- durationMs of a motion signal extends the activity window ---

    @Test
    void motionWithADurationKeepsTheSessionActiveUntilItsWindowEnds() {
        var tracker = tracker(null, null, null, null, LocalDateTime.now());

        tracker.captureMotionSensorReading(true, Duration.ofMinutes(10));

        assertTrue(tracker.getActiveUntil().isAfter(LocalDateTime.now().plusMinutes(9)));
        assertFalse(tracker.verifyUsageSession());
    }

    @Test
    void activityWindowOnlyMovesForward() {
        var tracker = tracker(null, null, null, null, LocalDateTime.now());

        tracker.captureMotionSensorReading(true, Duration.ofMinutes(10));
        var until = tracker.getActiveUntil();
        tracker.captureMotionSensorReading(true, Duration.ofMinutes(1));

        assertEquals(until, tracker.getActiveUntil());
    }

    @Test
    void activityWindowIsCapped() {
        var tracker = tracker(null, null, null, null, LocalDateTime.now());

        tracker.captureMotionSensorReading(true, Duration.ofDays(3));

        assertFalse(tracker.getActiveUntil().isAfter(LocalDateTime.now().plus(SessionTracker.MAX_ACTIVITY_WINDOW)));
    }

    @Test
    void elapsedActivityWindowCountsAsTrueActivity() {
        var now = LocalDateTime.now();
        var tracker = tracker(null, now.minusMinutes(20), now.minusMinutes(20), now.minusMinutes(5), now.minusMinutes(20));

        var event = calculate(tracker);

        assertEquals(Duration.ofMinutes(15).toSeconds(), event.trueActivitySeconds());
        assertEquals(now.minusMinutes(20), event.firstActivityAt());
        assertEquals(now.minusMinutes(5), event.activityEndedAt());
    }

    @Test
    void activityWindowStillRunningOnlyCountsUpToNow() {
        var now = LocalDateTime.now();
        var tracker = tracker(null, now.minusMinutes(10), now.minusMinutes(10), now.plusMinutes(10), now.minusMinutes(10));

        assertBetween(Duration.ofMinutes(10), Duration.ofMinutes(10).plusSeconds(2), tracker.peekTrueActivity());
    }

    @Test
    void sessionIsInactiveThreeMinutesAfterItsActivityWindowEnds() {
        var now = LocalDateTime.now();
        var stillInGrace = tracker(null, now.minusMinutes(20), now.minusMinutes(20), now.minusMinutes(2), now.minusMinutes(20));
        var expired = tracker(null, now.minusMinutes(20), now.minusMinutes(20), now.minusMinutes(4), now.minusMinutes(20));

        assertFalse(stillInGrace.verifyUsageSession());
        assertTrue(expired.verifyUsageSession());
    }

    // --- trackers that never saw activity ---

    @Test
    void walkUpTrackerWithoutActivityEndsThreeMinutesAfterCreation() {
        var now = LocalDateTime.now();

        assertTrue(tracker(null, null, null, null, now.minusMinutes(4)).verifyUsageSession());
        assertFalse(tracker(null, null, null, null, now.minusMinutes(1)).verifyUsageSession());
    }

    @Test
    void reservationTrackerWithoutActivityWaitsForItsReservation() {
        assertFalse(tracker("res-1", null, null, null, LocalDateTime.now().minusHours(1)).verifyUsageSession());
    }

    @Test
    void sessionWithoutActivityReportsNoTimeWindow() {
        var event = calculate(tracker(null, null, null, null, LocalDateTime.now().minusMinutes(4)));

        assertEquals(0L, event.trueActivitySeconds());
        assertNull(event.firstActivityAt());
        assertNull(event.activityEndedAt());
    }

    private static SessionTimeCalculatedEvent calculate(SessionTracker tracker) {
        tracker.calculateSessionTime();
        return assertInstanceOf(SessionTimeCalculatedEvent.class, tracker.domainEvents().iterator().next());
    }
}
