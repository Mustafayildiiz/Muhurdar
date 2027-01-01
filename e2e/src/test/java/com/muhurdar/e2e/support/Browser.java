package com.muhurdar.e2e.support;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.openqa.selenium.By;
import org.openqa.selenium.Cookie;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

/** Headless Chrome that finds elements only by their {@code data-testid}. */
public final class Browser implements AutoCloseable {

  private static final Duration TIMEOUT = Duration.ofSeconds(15);

  private final ChromeDriver driver;
  private final WebDriverWait wait;
  private final String baseUrl;

  public Browser(String baseUrl) {
    ChromeOptions options = new ChromeOptions();
    // Without motion a dialog is in its place as soon as it is visible.
    options.addArguments(
        "--headless=new", "--window-size=1440,1000", "--force-prefers-reduced-motion");
    this.driver = new ChromeDriver(options);
    this.wait = new WebDriverWait(driver, TIMEOUT);
    this.baseUrl = baseUrl;
  }

  public void open(String path) {
    driver.get(baseUrl + path);
  }

  public String path() {
    return URI.create(driver.getCurrentUrl()).getPath();
  }

  /** The visible element; the same id may also be in a closed dialog or menu. */
  public WebElement find(String testId) {
    return wait.withMessage("No visible element " + testId)
        .until(ignored -> visible(testId).orElse(null));
  }

  /** Whether the element is visible now, without waiting for it. */
  public boolean shows(String testId) {
    return visible(testId).isPresent();
  }

  public String text(String testId) {
    return find(testId).getText().strip();
  }

  public String attribute(String testId, String name) {
    return find(testId).getDomAttribute(name);
  }

  public void click(String testId) {
    wait.withMessage(testId + " cannot be clicked")
        .until(ExpectedConditions.elementToBeClickable(find(testId)))
        .click();
  }

  /**
   * Clicks something that leads to another page and waits until that page and its scripts are
   * ready; before that a click could open no dialog.
   *
   * <p>The old page is marked, because asking for one of its elements while the browser changes the
   * page can fail with errors that do not say so.
   */
  public void follow(String testId) {
    driver.executeScript("window.e2eOldPage = true");
    click(testId);
    new WebDriverWait(driver, TIMEOUT)
        .ignoring(WebDriverException.class)
        .withMessage("No new page after " + testId)
        .until(
            ignored ->
                driver.executeScript(
                    "return !window.e2eOldPage && document.readyState === 'complete'"));
  }

  public void type(String testId, String text) {
    WebElement field = find(testId);
    field.clear();
    field.sendKeys(text);
  }

  /** Chooses an option by its value, which does not depend on the language. */
  public void select(String testId, String value) {
    new Select(find(testId)).selectByValue(value);
  }

  public String selected(String testId) {
    return new Select(find(testId)).getFirstSelectedOption().getDomAttribute("value");
  }

  /** What is in a text field now. */
  public String value(String testId) {
    return find(testId).getDomProperty("value");
  }

  public void awaitCookie(String name, String value) {
    wait.withMessage("No cookie " + name + "=" + value)
        .until(
            ignored -> {
              Cookie cookie = driver.manage().getCookieNamed(name);
              return cookie != null && value.equals(cookie.getValue());
            });
  }

  /** Attribute of the root element, for example the language or the theme of the page. */
  public String pageAttribute(String name) {
    return driver.findElement(By.tagName("html")).getDomAttribute(name);
  }

  /** Test ids of the visible elements that start like this, in the order of the page. */
  public List<String> testIds(String prefix) {
    return driver.findElements(By.cssSelector("[data-testid^='" + prefix + "']")).stream()
        .filter(WebElement::isDisplayed)
        .map(element -> element.getDomAttribute("data-testid"))
        .toList();
  }

  /** Forgets the session and the preference cookies. */
  public void forgetUser() {
    driver.manage().deleteAllCookies();
  }

  public byte[] screenshot() {
    return driver.getScreenshotAs(OutputType.BYTES);
  }

  @Override
  public void close() {
    driver.quit();
  }

  private Optional<WebElement> visible(String testId) {
    return driver.findElements(By.cssSelector("[data-testid='" + testId + "']")).stream()
        .filter(WebElement::isDisplayed)
        .findFirst();
  }
}
