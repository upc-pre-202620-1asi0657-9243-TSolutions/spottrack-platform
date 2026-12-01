package com.spottrack.platform.e2e.pages;

import com.spottrack.platform.e2e.E2eSettings;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** /monitoring/sensors: seccion .sr-registered con un li.sr-sensor por sensor registrado. */
public class SensorsPage extends BasePage {

    private static final By REGISTERED_SECTION = By.cssSelector(".sr-registered");
    private static final By SENSOR = By.cssSelector(".sr-sensors li.sr-sensor");

    public SensorsPage(WebDriver driver, E2eSettings settings) {
        super(driver, settings);
    }

    public SensorsPage open() {
        go("/monitoring/sensors");
        visible(REGISTERED_SECTION);
        return this;
    }

    /** Espera a que la lista muestre al menos un sensor y devuelve cuantos se ven (pagina actual). */
    public int waitForSensors() {
        return atLeastOne(SENSOR).size();
    }
}
