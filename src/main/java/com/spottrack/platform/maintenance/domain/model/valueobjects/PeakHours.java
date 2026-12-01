package com.spottrack.platform.maintenance.domain.model.valueobjects;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The weekday/hour slots of a branch that count as peak for the maintenance blocking policy.
 *
 * <p>From history: take the slots of the opening hours that had capacity elapsed, order their occupancy from
 * highest to lowest and cut at position {@code ceil(N x percentile)}. A slot is peak when its occupancy is above
 * zero and at least the occupancy found at the cut, so ties with the cut are all peak.</p>
 */
public final class PeakHours {

    public record Slot(DayOfWeek day, int hour) {
    }

    private final Set<Slot> peak;
    private final DemandSource source;
    private final int slotCount;
    private final double cutoff;

    private PeakHours(Set<Slot> peak, DemandSource source, int slotCount, double cutoff) {
        this.peak = peak;
        this.source = source;
        this.slotCount = slotCount;
        this.cutoff = cutoff;
    }

    public static PeakHours fromHistory(List<SlotOccupancy> slots, double percentile) {
        if (!(percentile > 0 && percentile <= 100)) {
            throw new IllegalArgumentException("The peak percentile must be in (0, 100], got " + percentile);
        }
        var n = slots.size();
        if (n == 0) {
            return new PeakHours(Set.of(), DemandSource.HISTORY, 0, 0);
        }
        var position = BigDecimal.valueOf(n).multiply(BigDecimal.valueOf(percentile))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.CEILING).intValue();
        position = Math.min(Math.max(position, 1), n);
        var cutoff = slots.stream().map(SlotOccupancy::occupancyRate)
                .sorted(Comparator.reverseOrder())
                .toList().get(position - 1);
        var peak = new LinkedHashSet<Slot>();
        for (var slot : slots) {
            if (slot.occupancyRate() > 0 && slot.occupancyRate() >= cutoff) {
                peak.add(new Slot(slot.day(), slot.hour()));
            }
        }
        return new PeakHours(Set.copyOf(peak), DemandSource.HISTORY, n, cutoff);
    }

    public static PeakHours fromFallback(List<HourRange> ranges, int openingHour, int closingHour) {
        var peak = new LinkedHashSet<Slot>();
        for (var day : DayOfWeek.values()) {
            for (var hour = openingHour; hour < closingHour; hour++) {
                var h = hour;
                if (ranges.stream().anyMatch(r -> r.contains(h))) {
                    peak.add(new Slot(day, hour));
                }
            }
        }
        return new PeakHours(Set.copyOf(peak), DemandSource.FALLBACK, 7 * (closingHour - openingHour), 0);
    }

    public boolean isPeak(DayOfWeek day, int hour) {
        return peak.contains(new Slot(day, hour));
    }

    public DemandSource source() {
        return source;
    }

    public Set<Slot> slots() {
        return peak;
    }

    public int peakSlotCount() {
        return peak.size();
    }

    /** Slots the decision was taken over (those with capacity elapsed; every weekday/hour for the fallback). */
    public int slotCount() {
        return slotCount;
    }

    /** The occupancy found at the percentile cut; 0 for the fallback and for an empty history. */
    public double cutoff() {
        return cutoff;
    }
}
