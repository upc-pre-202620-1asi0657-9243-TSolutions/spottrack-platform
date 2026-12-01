package com.spottrack.platform.e2e.pages;

import com.spottrack.platform.e2e.E2eSettings;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** /equipments: tabla de Angular Material, una fila tr.eq-row por equipo. */
public class EquipmentsPage extends BasePage {

    private static final By EQUIPMENT_ROW = By.cssSelector("tr.eq-row");

    public EquipmentsPage(WebDriver driver, E2eSettings settings) {
        super(driver, settings);
    }

    public EquipmentsPage open() {
        go("/equipments");
        return this;
    }

    /** Espera a que la tabla muestre al menos un equipo y devuelve cuantos hay. */
    public int waitForEquipmentRows() {
        return atLeastOne(EQUIPMENT_ROW).size();
    }
}
