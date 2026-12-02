package com.spottrack.platform.monitoring.application.ports;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Shared secret between the backend and the IoT simulator ({@code simulation.api-token}).
 * <p>
 * It authenticates the simulator on the device feed and is also the HMAC key the MQTT password
 * of each simulated sensor is derived from: base64url(HMAC-SHA256(apiToken, deviceId)), no padding.
 * The password is recomputed on demand, so no plaintext secret is stored, and rotating the token
 * changes every simulated password at once. A blank token disables simulated traffic.
 */
public record SimulationSettings(String apiToken) {
    private static final String HMAC = "HmacSHA256";

    public boolean isConfigured() {
        return apiToken != null && !apiToken.isBlank();
    }

    /** Constant-time comparison; false when the token is not configured or none was presented. */
    public boolean tokenMatches(String presented) {
        if (!isConfigured() || presented == null) return false;
        return MessageDigest.isEqual(apiToken.getBytes(StandardCharsets.UTF_8), presented.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IllegalStateException when the token is not configured */
    public String devicePassword(String deviceId) {
        if (!isConfigured()) {
            throw new IllegalStateException("simulation.api-token is not configured");
        }
        try {
            var mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(apiToken.getBytes(StandardCharsets.UTF_8), HMAC));
            var digest = mac.doFinal(deviceId.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available", e);
        }
    }

    @Override
    public String toString() {
        return "SimulationSettings[configured=" + isConfigured() + "]";
    }
}
