package com.muhurdar.core.i18n;

import java.util.Locale;
import java.util.Optional;

/**
 * Supplies the language preference stored in the signed-in user's profile. The database backed
 * implementation arrives with the UI skeleton issue; until then no profile locale is available.
 */
@FunctionalInterface
public interface UserLocaleProvider {

  Optional<Locale> resolveCurrentUserLocale();
}
