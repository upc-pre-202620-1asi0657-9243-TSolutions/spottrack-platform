package com.spottrack.platform.profiles.interfaces.acl;

/**
 * ACL view of a client account: enough for another context to show who the client is.
 *
 * @param clientId id of the client profile
 * @param fullName first and last name of the client
 * @param email    email (the account username)
 */
public record ClientSummary(Long clientId, String fullName, String email) {
}
