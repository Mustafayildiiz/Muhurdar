package com.muhurdar.service;

import com.muhurdar.model.Delegation;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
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
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Loads the fictional Atlas Teknoloji base dataset defined in docs/14-seed-data.md with dates
 * relative to the injected {@link Clock}. The base set deliberately has no audit log entries; the
 * {@link SampleRecords} of the profiles dev and demo write their own.
 */
@Service
public class SeedService {

  private static final String TRUNCATE_ALL_SQL =
      "TRUNCATE TABLE audit_logs, notifications, delegations, change_revisions, approval_steps,"
          + " access_request_details, system_change_details, user_permissions, changes,"
          + " sod_rules, permissions, target_systems, user_roles, roles, users"
          + " RESTART IDENTITY CASCADE";

  private final Environment environment;
  private final Clock clock;
  private final PasswordEncoder passwordEncoder;
  private final JdbcTemplate jdbcTemplate;
  private final RoleRepository roleRepository;
  private final UserRepository userRepository;
  private final TargetSystemRepository targetSystemRepository;
  private final PermissionRepository permissionRepository;
  private final SodRuleRepository sodRuleRepository;
  private final UserPermissionRepository userPermissionRepository;
  private final DelegationRepository delegationRepository;
  private final SampleRecords sampleRecords;
  private final String seedPassword;
  private final String demoPassword;

  public SeedService(
      Environment environment,
      Clock clock,
      PasswordEncoder passwordEncoder,
      JdbcTemplate jdbcTemplate,
      RoleRepository roleRepository,
      UserRepository userRepository,
      TargetSystemRepository targetSystemRepository,
      PermissionRepository permissionRepository,
      SodRuleRepository sodRuleRepository,
      UserPermissionRepository userPermissionRepository,
      DelegationRepository delegationRepository,
      SampleRecords sampleRecords,
      @Value("${muhurdar.seed.password:}") String seedPassword,
      @Value("${muhurdar.demo.password:}") String demoPassword) {
    this.environment = environment;
    this.clock = clock;
    this.passwordEncoder = passwordEncoder;
    this.jdbcTemplate = jdbcTemplate;
    this.roleRepository = roleRepository;
    this.userRepository = userRepository;
    this.targetSystemRepository = targetSystemRepository;
    this.permissionRepository = permissionRepository;
    this.sodRuleRepository = sodRuleRepository;
    this.userPermissionRepository = userPermissionRepository;
    this.delegationRepository = delegationRepository;
    this.sampleRecords = sampleRecords;
    this.seedPassword = seedPassword;
    this.demoPassword = demoPassword;
  }

  @Transactional
  public void seedIfEmpty() {
    if (isDemoProfile()) {
      requirePassword(demoPassword, "DEMO_PASSWORD environment variable is required for demo");
    }
    if (!isSeedProfile()) {
      return;
    }
    if (userRepository.count() > 0) {
      return;
    }
    seedBaseSet();
  }

  @Transactional
  public void resetAndSeed() {
    String password = resolvePassword();
    jdbcTemplate.execute(TRUNCATE_ALL_SQL);
    seedBaseSetWithPassword(password);
  }

  private void seedBaseSet() {
    seedBaseSetWithPassword(resolvePassword());
  }

  private void seedBaseSetWithPassword(String rawPassword) {
    Instant now = clock.instant();
    boolean demo = isDemoProfile();
    String passwordHash = passwordEncoder.encode(rawPassword);

    Map<Role, RoleEntity> roles = seedRoles();
    Map<String, User> users = seedUsers(roles, passwordHash, demo, now);
    Map<String, TargetSystem> systems = seedSystems(users, demo, now);
    Map<String, Permission> permissions = seedPermissions(systems, now);
    seedSodRules(permissions, now);
    seedInitialUserPermissions(users, permissions, now);
    seedInitialDelegations(users, demo, now);
    // Tests count on a dataset without records.
    if (demo || hasProfile("dev")) {
      sampleRecords.create(now, users, systems, permissions);
    }
  }

  private Map<Role, RoleEntity> seedRoles() {
    Map<Role, RoleEntity> result = new EnumMap<>(Role.class);
    for (Role role : Role.values()) {
      result.put(role, roleRepository.save(new RoleEntity(role)));
    }
    return result;
  }

  private Map<String, User> seedUsers(
      Map<Role, RoleEntity> roles, String passwordHash, boolean demo, Instant now) {
    Map<String, User> users = new HashMap<>();

    User dir1 =
        createUser("dir1", "Selin Aydın", Role.MANAGER, null, "tr", demo, passwordHash, now, roles);
    User mgr1 =
        createUser("mgr1", "Burak Demir", Role.MANAGER, dir1, "tr", demo, passwordHash, now, roles);
    User mgr2 =
        createUser("mgr2", "Elif Kaya", Role.MANAGER, dir1, "en", demo, passwordHash, now, roles);
    User emp1 =
        createUser("emp1", "Can Yılmaz", Role.EMPLOYEE, mgr1, "tr", demo, passwordHash, now, roles);
    User emp2 =
        createUser(
            "emp2", "Zeynep Arslan", Role.EMPLOYEE, mgr2, "tr", demo, passwordHash, now, roles);
    User owner1 =
        createUser(
            "owner1", "Murat Çelik", Role.SYSTEM_OWNER, mgr1, "tr", demo, passwordHash, now, roles);
    User owner2 =
        createUser(
            "owner2", "Ayşe Şahin", Role.SYSTEM_OWNER, mgr2, "tr", demo, passwordHash, now, roles);
    User sec1 =
        createUser(
            "sec1", "Kerem Öztürk", Role.SECURITY, mgr2, "tr", demo, passwordHash, now, roles);
    User sec2 =
        createUser("sec2", "Deniz Koç", Role.SECURITY, mgr2, "en", demo, passwordHash, now, roles);
    User auditor1 =
        createUser(
            "auditor1", "Ece Polat", Role.AUDITOR, dir1, "tr", demo, passwordHash, now, roles);
    User admin1 =
        createUser("admin1", "Onur Kurt", Role.ADMIN, dir1, "tr", demo, passwordHash, now, roles);

    users.put("dir1", dir1);
    users.put("mgr1", mgr1);
    users.put("mgr2", mgr2);
    users.put("emp1", emp1);
    users.put("emp2", emp2);
    users.put("owner1", owner1);
    users.put("owner2", owner2);
    users.put("sec1", sec1);
    users.put("sec2", sec2);
    users.put("auditor1", auditor1);
    users.put("admin1", admin1);
    return users;
  }

  private User createUser(
      String username,
      String fullName,
      Role role,
      User manager,
      String locale,
      boolean demo,
      String passwordHash,
      Instant now,
      Map<Role, RoleEntity> roles) {
    User user = new User();
    user.setUsername(username);
    user.setPasswordHash(passwordHash);
    user.setFullName(fullName);
    user.setManager(manager);
    user.setActive(true);
    user.setLocale(locale);
    user.setDemo(demo);
    user.setCreatedAt(now);
    user.setUpdatedAt(now);
    user.setRoles(Set.of(roles.get(role)));
    return userRepository.save(user);
  }

  /**
   * In the demo one person owns every system, so that visitors can follow a record from one account
   * of the login page to the next.
   */
  private Map<String, TargetSystem> seedSystems(
      Map<String, User> users, boolean demo, Instant now) {
    User otherOwner = users.get(demo ? "owner1" : "owner2");
    Map<String, TargetSystem> systems = new HashMap<>();
    systems.put("ERP", createSystem("Muhasebe (ERP)", users.get("owner1"), RiskLevel.HIGH, now));
    systems.put("HR", createSystem("İnsan Kaynakları (İK)", otherOwner, RiskLevel.MEDIUM, now));
    systems.put(
        "CRM", createSystem("Müşteri Yönetimi (CRM)", users.get("owner1"), RiskLevel.LOW, now));
    systems.put("DWH", createSystem("Veri Ambarı", otherOwner, RiskLevel.MEDIUM, now));
    systems.put("PROD", createSystem("Üretim Sunucuları", otherOwner, RiskLevel.HIGH, now));
    return systems;
  }

  private TargetSystem createSystem(String name, User owner, RiskLevel riskLevel, Instant now) {
    TargetSystem system = new TargetSystem();
    system.setName(name);
    system.setOwner(owner);
    system.setRiskLevel(riskLevel);
    system.setCreatedAt(now);
    system.setUpdatedAt(now);
    return targetSystemRepository.save(system);
  }

  private Map<String, Permission> seedPermissions(Map<String, TargetSystem> systems, Instant now) {
    Map<String, Permission> permissions = new HashMap<>();
    addPermission(permissions, systems.get("ERP"), "ERP.INVOICE_CREATE", RiskLevel.MEDIUM, now);
    addPermission(permissions, systems.get("ERP"), "ERP.PAYMENT_APPROVE", RiskLevel.HIGH, now);
    addPermission(permissions, systems.get("ERP"), "ERP.VENDOR_MANAGE", RiskLevel.HIGH, now);
    addPermission(permissions, systems.get("ERP"), "ERP.REPORT_VIEW", RiskLevel.LOW, now);

    addPermission(permissions, systems.get("HR"), "HR.EMPLOYEE_VIEW", RiskLevel.LOW, now);
    addPermission(permissions, systems.get("HR"), "HR.PAYROLL_EDIT", RiskLevel.HIGH, now);
    addPermission(permissions, systems.get("HR"), "HR.PAYROLL_APPROVE", RiskLevel.HIGH, now);

    addPermission(permissions, systems.get("CRM"), "CRM.CUSTOMER_VIEW", RiskLevel.LOW, now);
    addPermission(permissions, systems.get("CRM"), "CRM.CUSTOMER_EDIT", RiskLevel.LOW, now);
    addPermission(permissions, systems.get("CRM"), "CRM.EXPORT", RiskLevel.MEDIUM, now);

    addPermission(permissions, systems.get("DWH"), "DWH.QUERY", RiskLevel.LOW, now);
    addPermission(permissions, systems.get("DWH"), "DWH.EXPORT", RiskLevel.MEDIUM, now);
    addPermission(permissions, systems.get("DWH"), "DWH.ADMIN", RiskLevel.HIGH, now);

    addPermission(permissions, systems.get("PROD"), "PROD.READ_LOGS", RiskLevel.MEDIUM, now);
    addPermission(permissions, systems.get("PROD"), "PROD.DEPLOY", RiskLevel.HIGH, now);
    addPermission(permissions, systems.get("PROD"), "PROD.ROOT", RiskLevel.HIGH, now);
    addPermission(permissions, systems.get("PROD"), "PROD.AUDIT_ADMIN", RiskLevel.HIGH, now);
    return permissions;
  }

  private void addPermission(
      Map<String, Permission> map,
      TargetSystem system,
      String code,
      RiskLevel riskLevel,
      Instant now) {
    Permission permission = new Permission();
    permission.setSystem(system);
    permission.setCode(code);
    permission.setRiskLevel(riskLevel);
    permission.setCreatedAt(now);
    map.put(code, permissionRepository.save(permission));
  }

  private void seedSodRules(Map<String, Permission> permissions, Instant now) {
    createSodRule(
        permissions.get("ERP.INVOICE_CREATE"),
        permissions.get("ERP.PAYMENT_APPROVE"),
        "Faturayı oluşturan ödemesini onaylayamaz",
        now);
    createSodRule(
        permissions.get("ERP.VENDOR_MANAGE"),
        permissions.get("ERP.PAYMENT_APPROVE"),
        "Tedarikçi tanımlayan ödeme onaylayamaz",
        now);
    createSodRule(
        permissions.get("HR.PAYROLL_EDIT"),
        permissions.get("HR.PAYROLL_APPROVE"),
        "Bordroyu düzenleyen onaylayamaz",
        now);
    createSodRule(
        permissions.get("PROD.DEPLOY"),
        permissions.get("PROD.AUDIT_ADMIN"),
        "Üretime deploy eden denetim loglarını yönetemez",
        now);
  }

  private void createSodRule(Permission permA, Permission permB, String description, Instant now) {
    SodRule rule = new SodRule();
    rule.setPermissionA(permA);
    rule.setPermissionB(permB);
    rule.setDescription(description);
    rule.setCreatedAt(now);
    sodRuleRepository.save(rule);
  }

  private void seedInitialUserPermissions(
      Map<String, User> users, Map<String, Permission> permissions, Instant now) {
    createUserPermission(
        users.get("emp1"),
        permissions.get("ERP.INVOICE_CREATE"),
        now.plus(60, ChronoUnit.DAYS),
        now);
    createUserPermission(
        users.get("emp2"), permissions.get("CRM.CUSTOMER_VIEW"), now.plus(5, ChronoUnit.DAYS), now);
    createUserPermission(
        users.get("emp1"), permissions.get("DWH.QUERY"), now.minus(1, ChronoUnit.DAYS), now);
  }

  private void createUserPermission(
      User user, Permission permission, Instant validUntil, Instant now) {
    UserPermission userPermission = new UserPermission();
    userPermission.setUser(user);
    userPermission.setPermission(permission);
    userPermission.setValidUntil(validUntil);
    userPermission.setCreatedAt(now);
    userPermissionRepository.save(userPermission);
  }

  private void seedInitialDelegations(Map<String, User> users, boolean demo, Instant now) {
    createDelegation(
        users.get("mgr1"), users.get("mgr2"), Role.MANAGER, now, now.plus(7, ChronoUnit.DAYS), now);
    createDelegation(
        users.get("sec1"),
        users.get("sec2"),
        Role.SECURITY,
        now.minus(8, ChronoUnit.DAYS),
        now.minus(1, ChronoUnit.DAYS),
        now);
    if (demo) {
      // Security steps go to whoever has the fewest; sec1 is on the login page and decides all.
      createDelegation(
          users.get("sec2"),
          users.get("sec1"),
          Role.SECURITY,
          now,
          now.plus(30, ChronoUnit.DAYS),
          now);
    }
  }

  private void createDelegation(
      User fromUser, User toUser, Role role, Instant startsAt, Instant endsAt, Instant now) {
    Delegation delegation = new Delegation();
    delegation.setFromUser(fromUser);
    delegation.setToUser(toUser);
    delegation.setRole(role);
    delegation.setStartsAt(startsAt);
    delegation.setEndsAt(endsAt);
    delegation.setCreatedAt(now);
    delegationRepository.save(delegation);
  }

  private boolean isDemoProfile() {
    return hasProfile("demo");
  }

  private boolean isSeedProfile() {
    return hasProfile("dev") || hasProfile("test") || hasProfile("demo");
  }

  private boolean hasProfile(String profile) {
    return Arrays.asList(environment.getActiveProfiles()).contains(profile);
  }

  private String resolvePassword() {
    if (isDemoProfile()) {
      return requirePassword(
          demoPassword, "DEMO_PASSWORD environment variable is required for demo");
    }
    return requirePassword(seedPassword, "muhurdar.seed.password must be configured for seeding");
  }

  private static String requirePassword(String value, String message) {
    if (!StringUtils.hasText(value)) {
      throw new IllegalStateException(message);
    }
    return value;
  }
}
