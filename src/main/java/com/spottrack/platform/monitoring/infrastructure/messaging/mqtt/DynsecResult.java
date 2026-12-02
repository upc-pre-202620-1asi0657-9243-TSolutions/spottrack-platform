package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import java.util.List;

/**
 * Outcome of one dynamic-security command.
 *
 * @param command     the command name echoed by the broker
 * @param error       the broker's error text, or {@code null} when the command succeeded
 * @param clientRoles roles of the client returned by a successful {@code getClient}; empty otherwise
 */
record DynsecResult(String command, String error, List<String> clientRoles) {
    static final String CLIENT_NOT_FOUND = "Client not found";
    static final String CLIENT_ALREADY_EXISTS = "Client already exists";

    DynsecResult {
        clientRoles = clientRoles == null ? List.of() : List.copyOf(clientRoles);
    }

    DynsecResult(String command, String error) {
        this(command, error, List.of());
    }

    boolean ok() {
        return error == null;
    }
}
