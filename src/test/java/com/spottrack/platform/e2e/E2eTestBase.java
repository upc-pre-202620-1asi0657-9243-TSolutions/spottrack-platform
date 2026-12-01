package com.spottrack.platform.e2e;

import com.spottrack.platform.e2e.pages.LoginPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInfo;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;

/**
 * Abre un Chrome por prueba (Selenium Manager resuelve el driver) y, al terminar cada
 * prueba, pase o falle, guarda una captura en {@code target/e2e-screenshots/<escenario>.png}.
 */
@Tag("e2e")
public abstract class E2eTestBase {

    private static final Path SCREENSHOTS = Path.of("target", "e2e-screenshots");

    protected E2eSettings settings;
    protected WebDriver driver;

    @BeforeEach
    void openBrowser() {
        settings = E2eSettings.fromSystemProperties();
        var options = new ChromeOptions();
        options.addArguments("--window-size=1440,900", "--lang=es");
        if (settings.headless()) options.addArguments("--headless=new");
        driver = new ChromeDriver(options);
    }

    @AfterEach
    void screenshotAndClose(TestInfo testInfo) throws IOException {
        if (driver == null) return;
        try {
            Files.createDirectories(SCREENSHOTS);
            var shot = ((TakesScreenshot) driver).getScreenshotAs(OutputType.FILE);
            Files.copy(shot.toPath(), SCREENSHOTS.resolve(fileName(testInfo.getDisplayName()) + ".png"),
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            driver.quit();
        }
    }

    /** Inicia sesion con el usuario de {@code -De2e.user} y espera el dashboard. */
    protected void loginAsAdmin() {
        new LoginPage(driver, settings).open().loginAs(settings.user(), settings.password()).waitUntilLoaded();
    }

    private static String fileName(String displayName) {
        var ascii = Normalizer.normalize(displayName, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return ascii.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("(^-|-$)", "").toLowerCase();
    }
}
