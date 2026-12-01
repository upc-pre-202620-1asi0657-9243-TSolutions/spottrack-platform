package com.spottrack.platform.e2e.pages;

import com.spottrack.platform.e2e.E2eSettings;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** /dashboard del admin: contenedor .dash-page. */
public class DashboardPage extends BasePage {

    private static final By PAGE = By.cssSelector(".dash-page");

    public DashboardPage(WebDriver driver, E2eSettings settings) {
        super(driver, settings);
    }

    public DashboardPage waitUntilLoaded() {
        waitForPath("/dashboard");
        visible(PAGE);
        return this;
    }
}
