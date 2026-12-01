package com.spottrack.platform.e2e.pages;

import com.spottrack.platform.e2e.E2eSettings;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** /login: input email, input de contrasena (autocomplete=current-password), boton .btn-submit. */
public class LoginPage extends BasePage {

    private static final By EMAIL = By.cssSelector("input[type='email']");
    private static final By PASSWORD = By.cssSelector("input[autocomplete='current-password']");
    private static final By SUBMIT = By.cssSelector(".btn-submit");
    private static final By ERROR_BANNER = By.cssSelector(".error-banner");

    public LoginPage(WebDriver driver, E2eSettings settings) {
        super(driver, settings);
    }

    public LoginPage open() {
        go("/login");
        visible(EMAIL);
        return this;
    }

    public DashboardPage loginAs(String email, String password) {
        submit(email, password);
        return new DashboardPage(driver, settings);
    }

    public LoginPage loginExpectingError(String email, String password) {
        submit(email, password);
        visible(ERROR_BANNER);
        return this;
    }

    public boolean isErrorShown() {
        return driver.findElements(ERROR_BANNER).stream().anyMatch(e -> e.isDisplayed());
    }

    private void submit(String email, String password) {
        var emailInput = visible(EMAIL);
        emailInput.clear();
        emailInput.sendKeys(email);
        var passwordInput = visible(PASSWORD);
        passwordInput.clear();
        passwordInput.sendKeys(password);
        clickable(SUBMIT).click();
    }
}
