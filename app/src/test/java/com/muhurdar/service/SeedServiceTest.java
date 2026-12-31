package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.muhurdar.model.Delegation;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.SodRule;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.DelegationRepository;
import com.muhurdar.repository.PermissionRepository;
import com.muhurdar.repository.RoleRepository;
import com.muhurdar.repository.SodRuleRepository;
import com.muhurdar.repository.TargetSystemRepository;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;

class SeedServiceTest {

  private static final Instant FIXED_NOW = Instant.parse("2026-12-22T09:00:00Z");

  private PasswordEncoder passwordEncoder;
  private RoleRepository roleRepository;
  private UserRepository userRepository;
  private TargetSystemRepository targetSystemRepository;
  private PermissionRepository permissionRepository;
  private SodRuleRepository sodRuleRepository;
  private UserPermissionRepository userPermissionRepository;
  private DelegationRepository delegationRepository;
  private SampleRecords sampleRecords;
  private List<User> savedUsers;
  private List<UserPermission> savedUserPermissions;
  private List<Delegation> savedDelegations;

  @BeforeEach
  void setUp() {
    passwordEncoder = mock(PasswordEncoder.class);
    roleRepository = mock(RoleRepository.class);
    userRepository = mock(UserRepository.class);
    targetSystemRepository = mock(TargetSystemRepository.class);
    permissionRepository = mock(PermissionRepository.class);
    sodRuleRepository = mock(SodRuleRepository.class);
    userPermissionRepository = mock(UserPermissionRepository.class);
    delegationRepository = mock(DelegationRepository.class);
    sampleRecords = mock(SampleRecords.class);
    savedUsers = new ArrayList<>();
    savedUserPermissions = new ArrayList<>();
    savedDelegations = new ArrayList<>();

    when(passwordEncoder.encode(any())).thenReturn("$2a$10$encoded");
    when(roleRepository.save(any(RoleEntity.class))).thenAnswer(inv -> inv.getArgument(0));
    when(userRepository.save(any(User.class)))
        .thenAnswer(
            inv -> {
              User user = inv.getArgument(0);
              savedUsers.add(user);
              return user;
            });
    when(targetSystemRepository.save(any(TargetSystem.class)))
        .thenAnswer(inv -> inv.getArgument(0));
    when(permissionRepository.save(any(Permission.class))).thenAnswer(inv -> inv.getArgument(0));
    when(sodRuleRepository.save(any(SodRule.class))).thenAnswer(inv -> inv.getArgument(0));
    when(userPermissionRepository.save(any(UserPermission.class)))
        .thenAnswer(
            inv -> {
              UserPermission permission = inv.getArgument(0);
              savedUserPermissions.add(permission);
              return permission;
            });
    when(delegationRepository.save(any(Delegation.class)))
        .thenAnswer(
            inv -> {
              Delegation delegation = inv.getArgument(0);
              savedDelegations.add(delegation);
              return delegation;
            });
  }

  @Test
  void demoProfileFailsFastWithoutDemoPassword() {
    MockEnvironment env = new MockEnvironment().withProperty("spring.profiles.active", "demo");
    env.setActiveProfiles("demo");
    SeedService service = createService(env, "", "");

    assertThrows(IllegalStateException.class, service::seedIfEmpty);
  }

  @Test
  void demoProfileMarksAllSeededUsersAsDemoAndUsesFixedClock() {
    MockEnvironment env = new MockEnvironment();
    env.setActiveProfiles("prod", "demo");
    SeedService service = createService(env, "", "DemoPass123");

    service.seedIfEmpty();

    assertEquals(11, savedUsers.size());
    assertTrue(savedUsers.stream().allMatch(User::isDemo));
    assertEquals(3, savedUserPermissions.size());
    assertEquals(FIXED_NOW.plus(60, ChronoUnit.DAYS), savedUserPermissions.get(0).getValidUntil());
    assertEquals(FIXED_NOW.plus(5, ChronoUnit.DAYS), savedUserPermissions.get(1).getValidUntil());
    assertEquals(FIXED_NOW.minus(1, ChronoUnit.DAYS), savedUserPermissions.get(2).getValidUntil());
    assertEquals(3, savedDelegations.size());
    assertEquals(FIXED_NOW.plus(7, ChronoUnit.DAYS), savedDelegations.get(0).getEndsAt());
    assertEquals(FIXED_NOW.minus(1, ChronoUnit.DAYS), savedDelegations.get(1).getEndsAt());
    Delegation security = savedDelegations.get(2);
    assertEquals("sec2", security.getFromUser().getUsername());
    assertEquals("sec1", security.getToUser().getUsername());
    assertEquals(FIXED_NOW, security.getStartsAt());
    assertEquals(FIXED_NOW.plus(30, ChronoUnit.DAYS), security.getEndsAt());
  }

  /** Tests, the test agent and the end-to-end flows count on the data of docs/14. */
  @ParameterizedTest
  @CsvSource({
    "'prod,demo', 'owner1', 3",
    "dev, 'owner1 owner2', 2",
    "test, 'owner1 owner2', 2",
    "'test,faultlab', 'owner1 owner2', 2"
  })
  void onlyTheDemoGivesEverySystemToOneOwner(String profiles, String owners, int delegations) {
    MockEnvironment env = new MockEnvironment();
    env.setActiveProfiles(profiles.split(","));
    SeedService service = createService(env, "Seed12345", "DemoPass123");

    service.seedIfEmpty();

    ArgumentCaptor<TargetSystem> systems = ArgumentCaptor.forClass(TargetSystem.class);
    verify(targetSystemRepository, times(5)).save(systems.capture());
    assertEquals(
        owners,
        systems.getAllValues().stream()
            .map(system -> system.getOwner().getUsername())
            .distinct()
            .sorted()
            .collect(Collectors.joining(" ")));
    assertEquals(delegations, savedDelegations.size());
  }

  @ParameterizedTest
  @CsvSource({"dev, 1", "'prod,demo', 1", "test, 0", "'test,faultlab', 0"})
  void onlyDevAndDemoGetSampleRecords(String profiles, int times) {
    MockEnvironment env = new MockEnvironment();
    env.setActiveProfiles(profiles.split(","));
    SeedService service = createService(env, "Seed12345", "DemoPass123");

    service.seedIfEmpty();

    assertEquals(11, savedUsers.size());
    verify(sampleRecords, times(times)).create(eq(FIXED_NOW), any(), any(), any());
  }

  @Test
  void prodOnlyProfileDoesNotSeed() {
    MockEnvironment env = new MockEnvironment();
    env.setActiveProfiles("prod");
    SeedService service = createService(env, "", "");

    service.seedIfEmpty();

    verify(userRepository, never()).save(any(User.class));
  }

  private SeedService createService(MockEnvironment env, String seedPassword, String demoPassword) {
    return new SeedService(
        env,
        Clock.fixed(FIXED_NOW, ZoneId.of("Europe/Istanbul")),
        passwordEncoder,
        mock(JdbcTemplate.class),
        roleRepository,
        userRepository,
        targetSystemRepository,
        permissionRepository,
        sodRuleRepository,
        userPermissionRepository,
        delegationRepository,
        sampleRecords,
        seedPassword,
        demoPassword);
  }
}
