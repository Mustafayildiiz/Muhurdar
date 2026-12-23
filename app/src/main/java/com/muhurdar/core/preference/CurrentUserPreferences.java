package com.muhurdar.core.preference;

import com.muhurdar.core.security.CurrentActorProvider;
import com.muhurdar.dto.UserPreferences;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

/**
 * Profile preferences of the signed-in user, loaded at most once per request. Empty for anonymous
 * visitors, and also when the database fails: pages and error responses then use the cookie or the
 * request headers instead of failing a second time.
 */
@Component
public class CurrentUserPreferences {

  private static final Logger LOGGER = LoggerFactory.getLogger(CurrentUserPreferences.class);
  private static final String LOOKUP_ATTRIBUTE = CurrentUserPreferences.class.getName();

  private final CurrentActorProvider actorProvider;

  public CurrentUserPreferences(CurrentActorProvider actorProvider) {
    this.actorProvider = actorProvider;
  }

  public Optional<UserPreferences> find(HttpServletRequest request) {
    if (request.getAttribute(LOOKUP_ATTRIBUTE) instanceof Lookup lookup) {
      return lookup.result();
    }
    Optional<UserPreferences> result;
    try {
      result = actorProvider.currentUser().map(UserPreferences::from);
      if (result.isEmpty()) {
        // Not remembered, because the security filters may ask before the user is authenticated.
        return result;
      }
    } catch (DataAccessException | TransactionException exception) {
      LOGGER.warn("Profile preferences could not be loaded", exception);
      result = Optional.empty();
    }
    request.setAttribute(LOOKUP_ATTRIBUTE, new Lookup(result));
    return result;
  }

  private record Lookup(Optional<UserPreferences> result) {}
}
