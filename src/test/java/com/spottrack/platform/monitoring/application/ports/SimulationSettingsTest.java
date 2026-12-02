package com.spottrack.platform.monitoring.application.ports;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimulationSettingsTest {

    private static final String DEVICE = "066dd222-31ed-496a-bddf-e4711b0ee957";
    private final SimulationSettings settings = new SimulationSettings("test-token");

    @Test
    void devicePasswordIsBase64UrlOfTheHmacSha256WithoutPadding() {
        // python: base64.urlsafe_b64encode(hmac.new(b'test-token', DEVICE, sha256).digest()).rstrip(b'=')
        assertEquals("N-gWNd6OZjnN_g1dc-Q2DgdHBLCscNgXF2TvKzasesg", settings.devicePassword(DEVICE));
    }

    @Test
    void devicePasswordIsDeterministic() {
        assertEquals(settings.devicePassword(DEVICE), new SimulationSettings("test-token").devicePassword(DEVICE));
    }

    @Test
    void devicePasswordDependsOnTheDeviceAndTheToken() {
        assertNotEquals(settings.devicePassword(DEVICE), settings.devicePassword("other-device"));
        assertNotEquals(settings.devicePassword(DEVICE), new SimulationSettings("rotated").devicePassword(DEVICE));
    }

    @Test
    void blankTokenIsNotConfiguredAndDerivesNoPassword() {
        var blank = new SimulationSettings(" ");

        assertFalse(blank.isConfigured());
        assertFalse(new SimulationSettings(null).isConfigured());
        assertThrows(IllegalStateException.class, () -> blank.devicePassword(DEVICE));
    }

    @Test
    void onlyTheExactTokenMatches() {
        assertTrue(settings.tokenMatches("test-token"));
        assertFalse(settings.tokenMatches("test-token "));
        assertFalse(settings.tokenMatches(null));
        assertFalse(new SimulationSettings("").tokenMatches(""));
    }

    @Test
    void toStringNeverShowsTheToken() {
        assertFalse(settings.toString().contains("test-token"));
    }
}
