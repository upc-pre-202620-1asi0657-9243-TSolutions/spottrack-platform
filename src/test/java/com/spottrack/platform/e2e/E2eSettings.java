package com.spottrack.platform.e2e;

/**
 * Configuracion de las pruebas e2e, leida de propiedades de sistema:
 * {@code -De2e.baseUrl}, {@code -De2e.user}, {@code -De2e.password}, {@code -De2e.headless}.
 * Las credenciales no tienen valor por defecto: se pasan siempre por linea de comandos.
 */
public record E2eSettings(String baseUrl, String user, String password, boolean headless) {

    public static E2eSettings fromSystemProperties() {
        var baseUrl = System.getProperty("e2e.baseUrl", "http://localhost:4200").replaceAll("/+$", "");
        var user = System.getProperty("e2e.user", "");
        var password = System.getProperty("e2e.password", "");
        if (user.isBlank() || password.isBlank()) {
            throw new IllegalStateException("Faltan credenciales: pasa -De2e.user=... y -De2e.password=...");
        }
        return new E2eSettings(baseUrl, user, password,
                Boolean.parseBoolean(System.getProperty("e2e.headless", "false")));
    }

    public String url(String path) {
        return baseUrl + path;
    }
}
