package com.spottrack.platform.e2e;

import com.spottrack.platform.e2e.pages.EquipmentsPage;
import com.spottrack.platform.e2e.pages.LoginPage;
import com.spottrack.platform.e2e.pages.MaintenancePage;
import com.spottrack.platform.e2e.pages.SensorsPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("E2E webapp - administrador")
class AdminE2eTest extends E2eTestBase {

    @Test
    @DisplayName("a) Login correcto del admin redirige al dashboard")
    void loginCorrectoRedirigeAlDashboard() {
        var dashboard = new LoginPage(driver, settings).open()
                .loginAs(settings.user(), settings.password())
                .waitUntilLoaded();

        assertEquals("/dashboard", dashboard.currentPath());
    }

    @Test
    @DisplayName("b) Login con contraseña incorrecta muestra error y se queda en login")
    void loginConContrasenaIncorrectaMuestraError() {
        var login = new LoginPage(driver, settings).open()
                .loginExpectingError(settings.user(), settings.password() + "-incorrecta");

        assertTrue(login.isErrorShown());
        assertEquals("/login", login.currentPath());
    }

    @Test
    @DisplayName("c) La lista de equipos muestra al menos un equipo")
    void listaDeEquiposMuestraAlMenosUno() {
        loginAsAdmin();

        var rows = new EquipmentsPage(driver, settings).open().waitForEquipmentRows();

        assertTrue(rows >= 1, "se esperaba al menos un equipo, hay " + rows);
    }

    @Test
    @DisplayName("d) Crear un ticket de mantenimiento y verlo en el tablero")
    void crearTicketYVerloEnMantenimiento() {
        loginAsAdmin();
        var description = "E2E Selenium " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));

        var maintenance = new MaintenancePage(driver, settings).openNewTicket()
                .createTicketOnFirstMachine(description);

        assertEquals("/maintenance", maintenance.currentPath());
        assertTrue(maintenance.waitForTicketWithDescription(description));
    }

    @Test
    @DisplayName("e) La página de sensores carga la lista de sensores")
    void paginaDeSensoresCargaLaLista() {
        loginAsAdmin();

        var sensors = new SensorsPage(driver, settings).open().waitForSensors();

        assertTrue(sensors >= 1, "se esperaba al menos un sensor, hay " + sensors);
    }
}
