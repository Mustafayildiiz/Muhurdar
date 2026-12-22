package com.muhurdar.core.i18n;

import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.LocaleResolver;

/** Registers the application locale resolver and a default (empty) profile locale provider. */
@Configuration
public class I18nConfig {

  @Bean
  @ConditionalOnMissingBean(UserLocaleProvider.class)
  public UserLocaleProvider defaultUserLocaleProvider() {
    return Optional::empty;
  }

  @Bean(name = DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
  public LocaleResolver localeResolver(UserLocaleProvider userLocaleProvider) {
    return new MuhurdarLocaleResolver(userLocaleProvider);
  }
}
