package com.muhurdar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

/** Entry point for the Muhurdar web and REST application. */
@SpringBootApplication
public class MuhurdarApplication {

  public static void main(String[] args) {
    ConfigurableApplicationContext context = SpringApplication.run(MuhurdarApplication.class, args);
    if (Boolean.parseBoolean(
        context.getEnvironment().getProperty("muhurdar.seed.reset", "false"))) {
      int exitCode = SpringApplication.exit(context, () -> 0);
      System.exit(exitCode);
    }
  }
}
