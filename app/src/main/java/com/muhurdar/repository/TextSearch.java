package com.muhurdar.repository;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import java.util.Locale;

/**
 * Text search that folds case and Turkish letters on both sides, so "yilmaz", "YILMAZ" and "yılmaz"
 * find the same rows.
 */
final class TextSearch {

  private static final String TURKISH_LETTERS = "İIıÇçĞğÖöŞşÜüÂâÎîÛû";
  private static final String PLAIN_LETTERS = "iiiccggoossuuaaiiuu";
  private static final char ESCAPE = '\\';

  private TextSearch() {}

  static Predicate contains(CriteriaBuilder cb, Expression<String> value, String text) {
    return cb.like(folded(cb, value), "%" + escape(fold(text)) + "%", ESCAPE);
  }

  private static Expression<String> folded(CriteriaBuilder cb, Expression<String> value) {
    return cb.lower(
        cb.function(
            "translate",
            String.class,
            value,
            cb.literal(TURKISH_LETTERS),
            cb.literal(PLAIN_LETTERS)));
  }

  private static String fold(String text) {
    StringBuilder folded = new StringBuilder(text.length());
    for (char letter : text.toCharArray()) {
      if (letter == '\0') {
        // PostgreSQL texts cannot hold it, not even as a search parameter.
        continue;
      }
      int index = TURKISH_LETTERS.indexOf(letter);
      folded.append(index < 0 ? letter : PLAIN_LETTERS.charAt(index));
    }
    return folded.toString().toLowerCase(Locale.ROOT);
  }

  private static String escape(String text) {
    return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }
}
