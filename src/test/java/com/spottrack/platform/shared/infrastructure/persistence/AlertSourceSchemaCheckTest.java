package com.spottrack.platform.shared.infrastructure.persistence;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.spottrack.platform.shared.domain.model.valueobjects.AlertSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AlertSourceSchemaCheckTest {

    private static final String OLD = "enum('ANOMALY','MAINTENANCE','SENSOR')";
    private static final String CURRENT = "enum('ANOMALY','MAINTENANCE','SENSOR','INVENTORY')";

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AlertSourceSchemaCheck check = new AlertSourceSchemaCheck(jdbc);
    private final Logger logger = (Logger) LoggerFactory.getLogger(AlertSourceSchemaCheck.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void attach() {
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(logs);
    }

    @Test
    void anEnumWithoutInventoryIsReported() {
        assertEquals(List.of(AlertSource.INVENTORY), AlertSourceSchemaCheck.missingIn(OLD));
    }

    @Test
    void aCompleteEnumOrANonEnumColumnIsFine() {
        assertTrue(AlertSourceSchemaCheck.missingIn(CURRENT).isEmpty());
        assertTrue(AlertSourceSchemaCheck.missingIn("varchar(255)").isEmpty());
        assertTrue(AlertSourceSchemaCheck.missingIn(null).isEmpty());
    }

    @Test
    void warnsInTheLogWhenInventoryIsMissingAndOnlyReads() {
        when(jdbc.queryForList(AlertSourceSchemaCheck.COLUMN_TYPE_QUERY, String.class)).thenReturn(List.of(OLD));
        check.check();
        assertEquals(1, logs.list.size());
        assertEquals(Level.WARN, logs.list.get(0).getLevel());
        assertTrue(logs.list.get(0).getFormattedMessage().contains("INVENTORY"));
        assertTrue(logs.list.get(0).getFormattedMessage().contains("spare-parts-stock-policy"));
        verify(jdbc).queryForList(AlertSourceSchemaCheck.COLUMN_TYPE_QUERY, String.class);
        verifyNoMoreInteractions(jdbc);
    }

    @Test
    void staysQuietWhenTheColumnIsUpToDate() {
        when(jdbc.queryForList(AlertSourceSchemaCheck.COLUMN_TYPE_QUERY, String.class)).thenReturn(List.of(CURRENT));
        check.check();
        assertTrue(logs.list.isEmpty());
    }

    @Test
    void neverFailsTheStartupWhenTheSchemaCannotBeRead() {
        when(jdbc.queryForList(anyString(), org.mockito.ArgumentMatchers.<Class<String>>any()))
                .thenThrow(new IllegalStateException("no information_schema"));
        assertDoesNotThrow(check::check);
        assertTrue(logs.list.stream().noneMatch(e -> e.getLevel() == Level.ERROR));
    }
}
