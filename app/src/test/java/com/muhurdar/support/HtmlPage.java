package com.muhurdar.support;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Looks up elements in the HTML of a page by their {@code data-testid}. */
public final class HtmlPage {

  private HtmlPage() {}

  /** The start tag that carries the test id. */
  public static String tag(String page, String testId) {
    Matcher matcher =
        Pattern.compile("<[a-z]+\\s[^>]*data-testid=\"" + testId + "\"[^>]*>").matcher(page);
    assertTrue(matcher.find(), testId);
    return matcher.group();
  }

  /** The table row that carries the test id. */
  public static String row(String page, String testId) {
    return element(page, testId, "</tr>");
  }

  /** The list item that carries the test id. */
  public static String item(String page, String testId) {
    return element(page, testId, "</li>");
  }

  private static String element(String page, String testId, String endTag) {
    String start = tag(page, testId);
    int from = page.indexOf(start);
    return page.substring(from, page.indexOf(endTag, from));
  }

  public static boolean has(String page, String testId) {
    return page.contains("data-testid=\"" + testId + "\"");
  }

  public static long countOf(String page, String testIdPrefix) {
    return Pattern.compile("data-testid=\"" + testIdPrefix).matcher(page).results().count();
  }

  public static boolean isSelected(String page, String optionValue) {
    return Pattern.compile("<option value=\"" + optionValue + "\"\\s+selected")
        .matcher(page)
        .find();
  }

  /** Looks at one list only, for pages on which several lists have the same values. */
  public static boolean isSelected(String page, String selectTestId, Object optionValue) {
    int start = page.indexOf("data-testid=\"" + selectTestId + "\"");
    String options = page.substring(start, page.indexOf("</select>", start));
    return Pattern.compile("<option value=\"" + optionValue + "\"[^>]*\\sselected=")
        .matcher(options)
        .find();
  }

  public static String location(HttpResponse<String> response) {
    return response.headers().firstValue("Location").orElse("");
  }
}
