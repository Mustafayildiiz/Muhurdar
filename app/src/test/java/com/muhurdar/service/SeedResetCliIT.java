package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.MuhurdarApplication;
import com.muhurdar.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class SeedResetCliIT {

  @Container
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @Test
  void seedResetArgumentLoadsDatasetAndExitsZero() {
    try (ConfigurableApplicationContext context =
        new SpringApplicationBuilder(MuhurdarApplication.class)
            .run(
                "--spring.profiles.active=test",
                "--muhurdar.seed.reset=true",
                "--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword())) {
      assertEquals(11L, context.getBean(UserRepository.class).count());
      assertEquals(0, SpringApplication.exit(context, () -> 0));
    }
  }
}
