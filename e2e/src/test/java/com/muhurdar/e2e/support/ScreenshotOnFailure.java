package com.muhurdar.e2e.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.extension.AfterTestExecutionCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/** Keeps a picture of the page on which a test has failed, before the browser is closed. */
final class ScreenshotOnFailure implements AfterTestExecutionCallback {

  @Override
  public void afterTestExecution(ExtensionContext context) throws IOException {
    if (context.getExecutionException().isEmpty()
        || !(context.getRequiredTestInstance() instanceof BrowserTestBase test)) {
      return;
    }
    String name =
        context.getRequiredTestClass().getSimpleName()
            + "."
            + context.getRequiredTestMethod().getName()
            + context.getDisplayName().replaceFirst("^.*\\(\\)$", "");
    Path file = Settings.screenshots().resolve(name.replaceAll("[^A-Za-z0-9.]+", "-") + ".png");
    Files.createDirectories(file.getParent());
    Files.write(file, test.browser.screenshot());
  }
}
