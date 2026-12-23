package com.muhurdar.web;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webmvc.autoconfigure.error.ErrorViewResolver;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.ModelAndView;

/**
 * Renders every HTML error page. It must work when the rest of the application does not, so it uses
 * neither the application shell nor anything that needs the database to succeed.
 */
@Component
public class WebErrorViewResolver implements ErrorViewResolver {

  private static final Logger LOG = LoggerFactory.getLogger(WebErrorViewResolver.class);

  private static final Set<HttpStatus> OWN_TEXTS =
      Set.of(
          HttpStatus.FORBIDDEN,
          HttpStatus.NOT_FOUND,
          HttpStatus.TOO_MANY_REQUESTS,
          HttpStatus.INTERNAL_SERVER_ERROR);

  private final ThemeResolver themeResolver;

  public WebErrorViewResolver(ThemeResolver themeResolver) {
    this.themeResolver = themeResolver;
  }

  @Override
  public ModelAndView resolveErrorView(
      HttpServletRequest request, HttpStatus status, Map<String, Object> attributes) {
    Map<String, Object> model = new HashMap<>();
    model.put("status", status.value());
    model.put("messagePrefix", "error_page." + textKey(status));
    model.put("icon", icon(status));
    model.put(WebModelAdvice.THEME_ATTRIBUTE, theme(request));
    if (status.is5xxServerError()) {
      model.put("traceId", logWithTraceId(request, status));
    }
    return new ModelAndView("error/error-page", model, status);
  }

  private static String textKey(HttpStatus status) {
    if (OWN_TEXTS.contains(status)) {
      return String.valueOf(status.value());
    }
    return status.is5xxServerError() ? "500" : "other";
  }

  private static String icon(HttpStatus status) {
    return switch (status) {
      case FORBIDDEN -> "lock";
      case NOT_FOUND -> "search";
      default -> "alert-triangle";
    };
  }

  private String theme(HttpServletRequest request) {
    try {
      return WebModelAdvice.themeName(themeResolver.resolve(request));
    } catch (RuntimeException exception) {
      LOG.warn("Theme of the error page could not be resolved", exception);
      return "system";
    }
  }

  /** The id shown to the user; support finds the matching log entry with it. */
  private static String logWithTraceId(HttpServletRequest request, HttpStatus status) {
    String traceId = UUID.randomUUID().toString().substring(0, 13);
    LOG.error(
        "Error page {} for {}, trace id {}",
        status.value(),
        request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI),
        traceId,
        (Throwable) request.getAttribute(RequestDispatcher.ERROR_EXCEPTION));
    return traceId;
  }
}
