package com.muhurdar;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.muhurdar.core.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;

class MuhurdarApplicationTest {

  @Test
  void applicationHasSpringBootApplicationAnnotation() {
    assertNotNull(MuhurdarApplication.class.getAnnotation(SpringBootApplication.class));
  }

  @Test
  void securityConfigCanBeInstantiated() {
    assertNotNull(new SecurityConfig());
  }
}
