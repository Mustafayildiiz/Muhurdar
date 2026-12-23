package com.muhurdar.core.i18n;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.LocaleResolver;

/** Registers the application locale resolver. */
@Configuration
public class I18nConfig {

  @Bean(name = DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
  public LocaleResolver localeResolver(UserLocaleProvider userLocaleProvider) {
    return new MuhurdarLocaleResolver(userLocaleProvider);
  }
}
