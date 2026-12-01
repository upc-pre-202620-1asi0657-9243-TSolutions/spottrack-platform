# Preventive maintenance blocking policy (US24)

Preventive maintenance may only block a machine during the branch's valley hours. This is
implemented in the `maintenance` bounded context (`MaintenanceBlock`, `MaintenanceBlockingPolicy`).

## Endpoints (ADMIN only, equipment ownership checked)

| Method | Path | Result |
|---|---|---|
| POST | `/api/v1/maintenance/blocks` | 201 created; 400 invalid interval; 409 overlaps another open block; 422 touches peak hours |
| GET | `/api/v1/maintenance/blocks?equipmentId=&from=&to=` | blocks of the equipment; `from`/`to` are dates on the gym calendar |
| PATCH | `/api/v1/maintenance/blocks/{blockId}/cancel` | 200; 409 if it already ended or was cancelled |

Request times are wall-clock `LocalDateTime` in the gym zone (`spottrack.time-zone`, default `America/Lima`);
the response repeats the zone name. The 422 body (`code = MAINTENANCE_BLOCK_PEAK_HOURS`) carries a `warning`,
the touched `peakSlots`, up to 3 `alternatives` and `demandSource` (`HISTORY` or `FALLBACK`).

`POST /api/v1/maintenance/tickets` with `PREVENTIVE` is unchanged and does NOT go through this policy.

## Peak rule (our decision, not a US24 criterion)

Per branch, over the weekday/hour slots inside opening hours with elapsed capacity in the last
`history-weeks` weeks: sort occupancy descending and cut at position `ceil(N x peak-percentile %)`.
A slot is peak if its occupancy is > 0 and >= the cutoff, so ties with the cutoff are all peak.
Consequences: all-zero history has no peak; all-equal positive slots are all peak (literal rule).

With fewer than `min-history-sessions` sessions in the period the fixed fallback ranges apply
(every day). Fallback ranges mark 6 of 16 hours (37.5 %) in a 06-22 branch.

US18 (usage analytics) keeps its own threshold and behaviour.

Configuration (`application.properties`, all overridable by environment):
`spottrack.maintenance.blocking.{peak-percentile, history-weeks, min-history-sessions, fallback-peak-ranges,
suggestion-count, suggestion-days, suggestion-step-minutes, poll-millis}`.

## Alternatives

Same duration, 30-minute step, the requested day first and then up to 7 days later, up to 3, chronological,
never in the past, never touching a peak slot, inside opening hours and not overlapping open blocks.

## Lifecycle and unavailability

A reconciler (on startup and every `poll-millis`) moves blocks through `SCHEDULED -> ACTIVE -> COMPLETED`
(also `CANCELLED`, `EXPIRED`). The equipment is only put in `MAINTENANCE` during the interval.

- Equipment `AVAILABLE`/`ACTIVE` at start and no open ticket: the block sets `MAINTENANCE` and records
  `causedUnavailability = true`.
- `OCCUPIED`/`RESERVED` at start: the block stays `SCHEDULED` and is retried every poll until the equipment is free
  or the interval ends (then `EXPIRED`). The machine is not blocked until it is free.
- Already `MAINTENANCE`/`OUT_OF_SERVICE` or with an open ticket: the block becomes `ACTIVE` without owning the state.
- At the end (or on cancel of an active block) the equipment is released only if the block owns the state, the
  status is still `MAINTENANCE` and there is no open ticket. `OUT_OF_SERVICE` and `DECOMMISSIONED` are never touched.
- A `SCHEDULED` block whose interval passed while the backend was off becomes `EXPIRED` without activating.

### Manual change to MAINTENANCE while the block already holds it

The gym context publishes `EquipmentStatusUpdatedIntegrationEvent` on every status update, including same-status
updates. `EquipmentStatusChangedByOthersEventHandler` ignores events fired by the block itself (a thread-local
guard around the block's own updates); any other update revokes ownership of the equipment's active owning blocks
(`causedUnavailability = false`), so the block will not release a machine someone else put in maintenance.
Verified end to end (`PATCH /equipments/{id}/status` MAINTENANCE twice).
Known limits: a tiny stale-save race between the reconciler and the handler (the reconciler re-reads the block
under its lock to minimise it) and the revoke is not rolled back if the gym transaction rolls back afterwards.

## Time zones

`GymClock` converts between `ZoneId.systemDefault()` (the zone Hibernate uses for `LocalDateTime`) and the gym zone.
Nothing assumes UTC and no code calls `TimeZone.setDefault`. Blocks are persisted as `Instant`.
Verified with the JVM in UTC and in America/Lima, including a Thursday 20:00 Lima block that is Friday 01:00 UTC.
There are no native or JDBC queries bypassing Hibernate's conversion.

Not converted (unchanged behaviour): default `to = LocalDate.now()` in `UsageAnalyticsController.DateWindow` and
`RelocationInsightsController`, the PDF `generatedAt` in `UsageReportQueryServiceImpl`, and `DevDataSeeder`.

## Pre-merge risks

- Seeded sessions already stored in the VM database were written with a different convention. The analytics
  queries now read them on the gym clock, so existing seeded sessions may appear shifted and US18 reports can
  change. The VM database was not reseeded.
- The ticket form's fixed peak-hour notice (06-09 / 18-21) is unchanged and may not match the blocking policy.
- `isFree` for alternatives costs one query per candidate interval.
