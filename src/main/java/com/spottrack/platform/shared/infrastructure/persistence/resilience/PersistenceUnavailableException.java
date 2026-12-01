package com.spottrack.platform.shared.infrastructure.persistence.resilience;

/**
 * The database cannot be used right now: the persistence circuit is open (DDR-08),
 * so the call was rejected without touching MySQL.
 */
public class PersistenceUnavailableException extends RuntimeException {

    public PersistenceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
