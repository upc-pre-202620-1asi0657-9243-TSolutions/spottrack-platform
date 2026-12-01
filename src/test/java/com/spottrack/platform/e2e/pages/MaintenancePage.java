package com.spottrack.platform.e2e.pages;

import com.spottrack.platform.e2e.E2eSettings;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/**
 * /maintenance/new-ticket y /maintenance.
 * El formulario pide una maquina (.nt-option-row) y una descripcion (#nt-desc); el tipo y la
 * prioridad tienen valor por defecto. El tablero muestra la descripcion en .ticket-desc y la
 * vista de lista en .ticket-table__desc (la vista elegida queda en localStorage).
 */
public class MaintenancePage extends BasePage {

    private static final By MACHINE_OPTION = By.cssSelector(".nt-option-row");
    private static final By DESCRIPTION = By.cssSelector("#nt-desc");
    private static final By SUBMIT = By.cssSelector("form.nt-form button[type='submit']");
    private static final By TICKET_DESCRIPTION = By.cssSelector(".ticket-desc, .ticket-table__desc");

    public MaintenancePage(WebDriver driver, E2eSettings settings) {
        super(driver, settings);
    }

    public MaintenancePage openNewTicket() {
        go("/maintenance/new-ticket");
        visible(DESCRIPTION);
        return this;
    }

    /** Crea un ticket sobre la primera maquina de la lista y espera volver a /maintenance. */
    public MaintenancePage createTicketOnFirstMachine(String description) {
        clickable(MACHINE_OPTION).click();
        var textarea = visible(DESCRIPTION);
        textarea.clear();
        textarea.sendKeys(description);
        clickable(SUBMIT).click();
        waitForPath("/maintenance");
        return this;
    }

    /** Espera a que algun ticket del tablero (o de la lista) tenga esa descripcion. */
    public boolean waitForTicketWithDescription(String description) {
        return wait.until(d -> d.findElements(TICKET_DESCRIPTION).stream()
                .anyMatch(e -> e.getText().trim().equals(description)));
    }
}
