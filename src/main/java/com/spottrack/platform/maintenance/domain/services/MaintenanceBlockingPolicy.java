package com.spottrack.platform.maintenance.domain.services;

import com.spottrack.platform.maintenance.domain.model.valueobjects.DemandProfile;
import com.spottrack.platform.maintenance.domain.model.valueobjects.HourRange;
import com.spottrack.platform.maintenance.domain.model.valueobjects.PeakHours;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TimeInterval;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Predicate;

/**
 * Where preventive maintenance may block a machine: only in the valley, never while the branch is busy.
 *
 * <p>Peak hours are our own rule (not a US24 criterion): the top {@code peakPercentile} % of a branch's
 * weekday/hour slots by occupancy over the last weeks, or fixed fallback ranges when the branch has fewer than
 * {@code minHistorySessions} sessions in that period. All times are the gym's wall clock.</p>
 */
public final class MaintenanceBlockingPolicy {

    public record Settings(double peakPercentile, int minHistorySessions, List<HourRange> fallbackPeakRanges,
                           int suggestionCount, int suggestionDays, int stepMinutes) {
        public Settings {
            fallbackPeakRanges = List.copyOf(fallbackPeakRanges);
            if (suggestionCount < 0 || suggestionDays < 0 || stepMinutes <= 0 || 60 % stepMinutes != 0) {
                throw new IllegalArgumentException("Suggestions need count >= 0, days >= 0 and a step dividing 60 minutes");
            }
        }
    }

    private final Settings settings;

    public MaintenanceBlockingPolicy(Settings settings) {
        this.settings = settings;
    }

    public PeakHours peakHoursOf(DemandProfile profile) {
        if (profile.sessionCount() < settings.minHistorySessions()) {
            return PeakHours.fromFallback(settings.fallbackPeakRanges(), profile.openingHour(), profile.closingHour());
        }
        return PeakHours.fromHistory(profile.slots(), settings.peakPercentile());
    }

    public boolean withinOpeningHours(TimeInterval interval, int openingHour, int closingHour) {
        var midnight = interval.start().toLocalDate().atStartOfDay();
        return !interval.start().isBefore(midnight.plusHours(openingHour))
                && !interval.end().isAfter(midnight.plusHours(closingHour));
    }

    /** The peak slots the interval touches, chronologically. */
    public List<PeakHours.Slot> peakSlotsTouched(TimeInterval interval, PeakHours peak) {
        var touched = new LinkedHashSet<PeakHours.Slot>();
        for (var slot = interval.start().truncatedTo(ChronoUnit.HOURS); slot.isBefore(interval.end()); slot = slot.plusHours(1)) {
            if (peak.isPeak(slot.getDayOfWeek(), slot.getHour())) {
                touched.add(new PeakHours.Slot(slot.getDayOfWeek(), slot.getHour()));
            }
        }
        return new ArrayList<>(touched);
    }

    /**
     * Up to {@code suggestionCount} intervals of the same length that fit the opening hours, avoid every peak slot,
     * start no earlier than {@code now} and satisfy {@code isFree}: the requested day first, then each of the
     * following {@code suggestionDays} days, chronologically.
     */
    public List<TimeInterval> alternatives(TimeInterval requested, PeakHours peak, int openingHour, int closingHour,
                                           LocalDateTime now, Predicate<TimeInterval> isFree) {
        var duration = requested.duration();
        var found = new ArrayList<TimeInterval>();
        var firstDay = requested.start().toLocalDate();
        for (var offset = 0; offset <= settings.suggestionDays() && found.size() < settings.suggestionCount(); offset++) {
            var day = firstDay.plusDays(offset);
            var latestStart = day.atStartOfDay().plusHours(closingHour).minus(duration);
            for (var start = day.atTime(openingHour, 0); !start.isAfter(latestStart)
                    && found.size() < settings.suggestionCount(); start = start.plusMinutes(settings.stepMinutes())) {
                var candidate = new TimeInterval(start, start.plus(duration));
                if (candidate.equals(requested) || candidate.start().isBefore(now)) continue;
                if (!peakSlotsTouched(candidate, peak).isEmpty()) continue;
                if (!isFree.test(candidate)) continue;
                found.add(candidate);
            }
        }
        return found;
    }
}
