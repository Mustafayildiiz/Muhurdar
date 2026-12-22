package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.User;
import com.muhurdar.repository.AuditLogRepository;
import com.muhurdar.repository.DelegationRepository;
import com.muhurdar.repository.PermissionRepository;
import com.muhurdar.repository.RoleRepository;
import com.muhurdar.repository.SodRuleRepository;
import com.muhurdar.repository.TargetSystemRepository;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.repository.UserRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class SeedServiceIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @LocalServerPort private int port;

  @Autowired private RoleRepository roleRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private TargetSystemRepository targetSystemRepository;
  @Autowired private PermissionRepository permissionRepository;
  @Autowired private SodRuleRepository sodRuleRepository;
  @Autowired private UserPermissionRepository userPermissionRepository;
  @Autowired private DelegationRepository delegationRepository;
  @Autowired private AuditLogRepository auditLogRepository;
  @Autowired private PasswordEncoder passwordEncoder;

  @Test
  void testProfileSeedsCompleteBaseDatasetWithoutAuditEntries() {
    assertBaseDataset();
  }

  @Test
  void resetEndpointRestoresBaseDatasetAndReturns204() throws Exception {
    User extra = new User();
    extra.setUsername("extra_user");
    extra.setPasswordHash(passwordEncoder.encode("ExtraPass123"));
    extra.setFullName("Extra User");
    extra.setCreatedAt(Instant.now());
    extra.setUpdatedAt(Instant.now());
    userRepository.saveAndFlush(extra);
    assertEquals(12L, userRepository.count());

    HttpRequest request =
        HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + "/api/test/reset"))
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();
    HttpResponse<String> response =
        HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

    assertEquals(204, response.statusCode());
    assertBaseDataset();
  }

  private void assertBaseDataset() {
    assertEquals(6L, roleRepository.count());
    assertEquals(11L, userRepository.count());
    assertEquals(5L, targetSystemRepository.count());
    assertEquals(17L, permissionRepository.count());
    assertEquals(4L, sodRuleRepository.count());
    assertEquals(3L, userPermissionRepository.count());
    assertEquals(2L, delegationRepository.count());
    assertEquals(0L, auditLogRepository.count());

    User dir1 = userRepository.findByUsername("dir1").orElseThrow();
    User mgr1 = userRepository.findByUsername("mgr1").orElseThrow();
    User emp1 = userRepository.findByUsername("emp1").orElseThrow();
    User sec2 = userRepository.findByUsername("sec2").orElseThrow();

    assertNull(dir1.getManager());
    assertEquals(dir1.getId(), mgr1.getManager().getId());
    assertEquals(mgr1.getId(), emp1.getManager().getId());
    assertEquals("en", sec2.getLocale());
    assertFalse(emp1.isDemo());
    assertTrue(passwordEncoder.matches("Muhurdar123", emp1.getPasswordHash()));
  }
}
