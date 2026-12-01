package com.spottrack.platform.shared.infrastructure.persistence;

import com.spottrack.platform.shared.domain.model.valueobjects.AlertSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * Warns at startup when the {@code alerts.source} column cannot store every {@link AlertSource}. MySQL stores the
 * enum as {@code ENUM(...)} and {@code ddl-auto=update} never widens an existing one, so a database created before
 * a source was added keeps rejecting it until the ALTER in docs/spare-parts-stock-policy.md is run by hand.
 *
 * <p>It only reads {@code information_schema}: it never changes the schema and never stops the application.</p>
 */
@Component
@Slf4j
public class AlertSourceSchemaCheck {

    static final String COLUMN_TYPE_QUERY = "SELECT COLUMN_TYPE FROM information_schema.COLUMNS "
            + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'alerts' AND COLUMN_NAME = 'source'";

    private final JdbcTemplate jdbcTemplate;

    public AlertSourceSchemaCheck(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        try {
            var columnTypes = jdbcTemplate.queryForList(COLUMN_TYPE_QUERY, String.class);
            if (columnTypes.isEmpty()) {
                log.info("alerts.source was not found in the current schema; the alert source check was skipped.");
                return;
            }
            var missing = missingIn(columnTypes.get(0));
            if (!missing.isEmpty()) {
                log.warn("The database column alerts.source cannot store {} (it is {}). Alerts with that source will fail "
                        + "to save until the column is widened. Run the ALTER TABLE in docs/spare-parts-stock-policy.md; "
                        + "this check does not change the schema.", missing, columnTypes.get(0));
            }
        } catch (RuntimeException e) {
            log.info("The alert source schema check could not read the schema and was skipped: {}", e.toString());
        }
    }

    static List<AlertSource> missingIn(String columnType) {
        if (columnType == null || !columnType.toLowerCase().startsWith("enum(")) {
            return List.of();
        }
        return Arrays.stream(AlertSource.values())
                .filter(source -> !columnType.contains("'" + source.name() + "'"))
                .toList();
    }
}
