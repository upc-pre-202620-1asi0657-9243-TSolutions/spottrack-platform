package com.spottrack.platform.e2e.pages;

import com.spottrack.platform.e2e.E2eSettings;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.net.URI;
import java.time.Duration;
import java.util.List;

/** Esperas explicitas compartidas por los Page Objects. */
abstract class BasePage {

    protected static final Duration TIMEOUT = Duration.ofSeconds(15);

    protected final WebDriver driver;
    protected final E2eSettings settings;
    protected final WebDriverWait wait;

    BasePage(WebDriver driver, E2eSettings settings) {
        this.driver = driver;
        this.settings = settings;
        this.wait = new WebDriverWait(driver, TIMEOUT);
    }

    protected void go(String path) {
        driver.get(settings.url(path));
    }

    protected WebElement visible(By locator) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(locator));
    }

    protected WebElement clickable(By locator) {
        return wait.until(ExpectedConditions.elementToBeClickable(locator));
    }

    protected List<WebElement> atLeastOne(By locator) {
        return wait.until(ExpectedConditions.numberOfElementsToBeMoreThan(locator, 0));
    }

    protected void waitForPath(String path) {
        wait.until(d -> pathOf(d.getCurrentUrl()).equals(path));
    }

    public String currentPath() {
        return pathOf(driver.getCurrentUrl());
    }

    private static String pathOf(String url) {
        var path = URI.create(url).getPath();
        return path.length() > 1 ? path.replaceAll("/+$", "") : path;
    }
}
