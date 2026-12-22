package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.core.security.CurrentActorProvider;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.repository.AuditLogRepository;
import com.muhurdar.repository.UserRepository;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AuditServiceIT.TestConfig.class)
@Testcontainers
@Tag("R7")
class AuditServiceIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

  @LocalServerPort private int port;

  @Autowired private AuditWriter writer;
  @Autowired private AuditService auditService;
  @Autowired private AuditLogRepository auditLogRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private MutableActorHolder actorHolder;

  @BeforeEach
  void clearAuditLogs() {
    jdbcTemplate.execute("DELETE FROM audit_logs");
    actorHolder.clear();
  }

  @AfterEach
  void resetActor() {
    actorHolder.clear();
  }

  @Test
  void auditEntryIsPersistedWhenTransactionCommits() {
    User user = saveUser();
    actorHolder.set(user, Set.of(Role.EMPLOYEE));

    writer.commitChange(42L);

    assertEquals(1L, auditLogRepository.count());
    assertEquals(AuditAction.CHANGE_CREATED, auditLogRepository.findAll().get(0).getAction());
    assertEquals(user.getId(), auditLogRepository.findAll().get(0).getActor().getId());
  }

  @Test
  void auditEntryIsRolledBackWhenTransactionFails() {
    User user = saveUser();
    actorHolder.set(user, Set.of(Role.EMPLOYEE));

    assertThrows(IllegalStateException.class, () -> writer.rollbackChange(43L));

    assertEquals(0L, auditLogRepository.count());
  }

  @Test
  void recordWithoutActiveTransactionThrows() {
    assertThrows(
        IllegalTransactionStateException.class,
        () ->
            auditService.record(
                AuditAction.CHANGE_CREATED, "CHANGE", 1L, null, Map.of("title", "No tx")));
  }

  @Test
  void auditEndpointRejectsNonSecurityAndNonAuditorRolesWith403() throws Exception {
    actorHolder.set(saveUser(), Set.of(Role.EMPLOYEE));

    HttpResponse<String> response = get("/api/audit");
    JsonNode body = JSON.readTree(response.body());

    assertEquals(403, response.statusCode());
    assertEquals("\"ACCESS_DENIED\"", body.path("code").toString());
  }

  @Test
  void auditEndpointReturnsFilteredPageForSecurityAndAuditor() throws Exception {
    User actor = saveUser();
    actorHolder.set(actor, Set.of(Role.SECURITY));
    writer.commitChange(100L);
    writer.commitUserUpdate(actor.getId());

    HttpResponse<String> response =
        get("/api/audit?entityType=CHANGE&entityId=100&action=CHANGE_CREATED");
    JsonNode body = JSON.readTree(response.body());

    assertEquals(200, response.statusCode());
    assertEquals(1, body.path("totalElements").intValue());
    assertEquals("\"CHANGE_CREATED\"", body.path("content").get(0).path("action").toString());
    assertTrue(body.path("content").get(0).path("createdAt").toString().contains("+03:00"));

    actorHolder.set(actor, Set.of(Role.AUDITOR));
    HttpResponse<String> auditorResponse = get("/api/audit?actorId=" + actor.getId());
    assertEquals(200, auditorResponse.statusCode());
    assertEquals(2, JSON.readTree(auditorResponse.body()).path("totalElements").intValue());
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    HttpRequest request =
        HttpRequest.newBuilder().uri(URI.create("http://localhost:" + port + path)).GET().build();
    return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
  }

  private User saveUser() {
    User user = new User();
    user.setUsername("audit_" + UUID.randomUUID().toString().substring(0, 8));
    user.setPasswordHash("bcrypt-placeholder");
    user.setFullName("Audit Test User");
    user.setCreatedAt(NOW);
    user.setUpdatedAt(NOW);
    return userRepository.saveAndFlush(user);
  }

  @TestConfiguration
  static class TestConfig {

    @Bean
    MutableActorHolder mutableActorHolder() {
      return new MutableActorHolder();
    }

    @Bean
    @Primary
    CurrentActorProvider testCurrentActorProvider(MutableActorHolder holder) {
      return holder;
    }

    @Bean
    AuditWriter auditWriter(AuditService auditService) {
      return new AuditWriter(auditService);
    }
  }

  static class MutableActorHolder implements CurrentActorProvider {

    private final AtomicReference<User> userRef = new AtomicReference<>();
    private final AtomicReference<Set<Role>> rolesRef = new AtomicReference<>(Set.of());

    void set(User user, Set<Role> roles) {
      userRef.set(user);
      rolesRef.set(roles);
    }

    void clear() {
      userRef.set(null);
      rolesRef.set(Set.of());
    }

    @Override
    public Optional<User> currentUser() {
      return Optional.ofNullable(userRef.get());
    }

    @Override
    public Set<Role> currentRoles() {
      return rolesRef.get();
    }
  }

  @Service
  static class AuditWriter {

    private final AuditService auditService;

    AuditWriter(AuditService auditService) {
      this.auditService = auditService;
    }

    @Transactional
    public void commitChange(Long entityId) {
      auditService.record(
          AuditAction.CHANGE_CREATED, "CHANGE", entityId, null, Map.of("title", "Created"));
    }

    @Transactional
    public void commitUserUpdate(Long userId) {
      auditService.record(
          AuditAction.USER_UPDATED,
          "USER",
          userId,
          Map.of("passwordHash", "$2a$10$old"),
          Map.of("passwordChanged", true));
    }

    @Transactional
    public void rollbackChange(Long entityId) {
      auditService.record(
          AuditAction.CHANGE_CREATED, "CHANGE", entityId, null, Map.of("title", "Rolled back"));
      throw new IllegalStateException("Force rollback");
    }
  }
}
