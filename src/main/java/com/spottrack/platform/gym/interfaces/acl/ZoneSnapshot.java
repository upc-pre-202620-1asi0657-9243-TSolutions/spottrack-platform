package com.spottrack.platform.gym.interfaces.acl;

/**
 * Read-only view of a zone of a branch for other bounded contexts.
 *
 * @param zoneId   the zone UUID
 * @param branchId UUID of the branch it belongs to, may be null
 * @param name     display name
 */
public record ZoneSnapshot(String zoneId, String branchId, String name) {
}
