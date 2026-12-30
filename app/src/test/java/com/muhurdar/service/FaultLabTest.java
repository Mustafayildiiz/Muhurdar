package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.annotation.Profile;
import org.springframework.mock.env.MockEnvironment;

class FaultLabTest {

  @ParameterizedTest
  @CsvSource({
    "faultlab, true",
    "dev, false",
    "test, false",
    "demo, false",
    "prod, false",
    "prod;demo, false",
    "prod;faultlab, false"
  })
  void faultsExistOnlyInTheirProfileAndNeverInProd(String profiles, boolean expected) {
    MockEnvironment environment = new MockEnvironment();
    environment.setActiveProfiles(profiles.split(";"));

    assertEquals(
        expected, environment.matchesProfiles(FaultLab.class.getAnnotation(Profile.class).value()));
  }
}
