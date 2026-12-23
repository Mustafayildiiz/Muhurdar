package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.PermissionCreateRequest;
import com.muhurdar.dto.PermissionRef;
import com.muhurdar.dto.SystemCreateRequest;
import com.muhurdar.dto.SystemResponse;
import com.muhurdar.dto.SystemUpdateRequest;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Permission;
import com.muhurdar.model.Role;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.PermissionRepository;
import com.muhurdar.repository.TargetSystemRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.repository.UserSpecifications;
import java.text.Collator;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Target systems and their permissions (docs/modules/role-management.md). Everyone may read them
 * for the request forms; only ADMIN changes them.
 */
@Service
public class TargetSystemService {

  /** Field error of a value another record already has; docs/12 has no code of its own for it. */
  static final String DUPLICATE = "DUPLICATE";

  private static final String SYSTEM = "TARGET_SYSTEM";
  private static final String PERMISSION = "PERMISSION";
  private static final String NAME = "name";
  private static final String OWNER_ID = "ownerId";
  private static final String RISK_LEVEL = "riskLevel";
  private static final String CODE = "code";
  private static final Locale TURKISH = Locale.of("tr", "TR");

  private final CurrentUser currentUser;
  private final TargetSystemRepository systemRepository;
  private final PermissionRepository permissionRepository;
  private final UserRepository userRepository;
  private final AuditService auditService;
  private final Clock clock;

  public TargetSystemService(
      CurrentUser currentUser,
      TargetSystemRepository systemRepository,
      PermissionRepository permissionRepository,
      UserRepository userRepository,
      AuditService auditService,
      Clock clock) {
    this.currentUser = currentUser;
    this.systemRepository = systemRepository;
    this.permissionRepository = permissionRepository;
    this.userRepository = userRepository;
    this.auditService = auditService;
    this.clock = clock;
  }

  /** All systems by name, each with its permissions by code. */
  @Transactional(readOnly = true)
  public List<SystemResponse> list() {
    Map<Long, List<PermissionRef>> permissions =
        permissionRepository.findAll(Sort.by(CODE)).stream()
            .collect(
                Collectors.groupingBy(
                    permission -> permission.getSystem().getId(),
                    Collectors.mapping(PermissionRef::from, Collectors.toList())));
    return systemRepository.findAllWithOwner().stream()
        .sorted(Comparator.comparing(TargetSystem::getName, Collator.getInstance(TURKISH)))
        .map(
            system ->
                SystemResponse.of(system, permissions.getOrDefault(system.getId(), List.of())))
        .toList();
  }

  /**
   * People who can own a system: the owner approves requests, which takes an active SYSTEM_OWNER.
   */
  @Transactional(readOnly = true)
  public List<UserRef> ownerOptions() {
    currentUser.requireAnyRole(Role.ADMIN);
    return userRepository
        .findAll(
            UserSpecifications.sorted(
                UserSpecifications.hasRole(Role.SYSTEM_OWNER)
                    .and(UserSpecifications.isActive(true)),
                Sort.by("fullName")))
        .stream()
        .map(UserRef::from)
        .toList();
  }

  @Transactional
  public SystemResponse create(SystemCreateRequest request) {
    currentUser.requireAnyRole(Role.ADMIN);
    Instant now = clock.instant();
    TargetSystem system = new TargetSystem();
    system.setName(request.name().strip());
    system.setOwner(findOwner(request.ownerId()));
    system.setRiskLevel(request.riskLevel());
    system.setCreatedAt(now);
    system.setUpdatedAt(now);
    store(system);
    auditService.record(AuditAction.SYSTEM_CREATED, SYSTEM, system.getId(), null, snapshot(system));
    return SystemResponse.of(system, List.of());
  }

  @Transactional
  public SystemResponse update(Long id, SystemUpdateRequest request) {
    currentUser.requireAnyRole(Role.ADMIN);
    TargetSystem system =
        systemRepository.findByIdForUpdate(id).orElseThrow(TargetSystemService::notFound);
    Map<String, Object> before = snapshot(system);
    if (request.name() != null) {
      system.setName(request.name().strip());
    }
    if (request.ownerId() != null && !request.ownerId().equals(system.getOwner().getId())) {
      system.setOwner(findOwner(request.ownerId()));
    }
    if (request.riskLevel() != null) {
      system.setRiskLevel(request.riskLevel());
    }
    AuditDiff diff = AuditDiffHelper.diff(before, snapshot(system));
    if (!diff.newValue().isEmpty()) {
      system.setUpdatedAt(clock.instant());
      store(system);
      auditService.record(AuditAction.SYSTEM_UPDATED, SYSTEM, id, diff.oldValue(), diff.newValue());
    }
    return SystemResponse.of(
        system,
        permissionRepository.findBySystemId(id).stream()
            .map(PermissionRef::from)
            .sorted(Comparator.comparing(PermissionRef::code))
            .toList());
  }

  @Transactional
  public PermissionRef definePermission(Long systemId, PermissionCreateRequest request) {
    currentUser.requireAnyRole(Role.ADMIN);
    TargetSystem system =
        systemRepository.findById(systemId).orElseThrow(TargetSystemService::notFound);
    if (permissionRepository.findByCode(request.code()).isPresent()) {
      throw new InvalidFieldException(CODE, DUPLICATE);
    }
    Permission permission = new Permission();
    permission.setSystem(system);
    permission.setCode(request.code());
    permission.setRiskLevel(request.riskLevel());
    permission.setCreatedAt(clock.instant());
    try {
      permissionRepository.saveAndFlush(permission);
    } catch (DataIntegrityViolationException exception) {
      // A parallel request took the code after the check above.
      throw new InvalidFieldException(CODE, DUPLICATE);
    }
    Map<String, Object> defined = new LinkedHashMap<>();
    defined.put("systemId", systemId);
    defined.put(CODE, permission.getCode());
    defined.put(RISK_LEVEL, permission.getRiskLevel().name());
    auditService.record(
        AuditAction.PERMISSION_DEFINED, PERMISSION, permission.getId(), null, defined);
    return PermissionRef.from(permission);
  }

  /** Writes the system at once, so that the unique name decides also between parallel requests. */
  private void store(TargetSystem system) {
    try {
      systemRepository.saveAndFlush(system);
    } catch (DataIntegrityViolationException exception) {
      throw new InvalidFieldException(NAME, DUPLICATE);
    }
  }

  private User findOwner(Long ownerId) {
    return userRepository
        .findById(ownerId)
        .filter(User::isActive)
        .filter(
            user -> user.getRoles().stream().anyMatch(role -> role.getName() == Role.SYSTEM_OWNER))
        .orElseThrow(() -> new InvalidFieldException(OWNER_ID, "NOT_FOUND"));
  }

  private static Map<String, Object> snapshot(TargetSystem system) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put(NAME, system.getName());
    values.put(OWNER_ID, system.getOwner().getId());
    values.put(RISK_LEVEL, system.getRiskLevel().name());
    return values;
  }

  private static BusinessException notFound() {
    return new BusinessException(ErrorCode.NOT_FOUND);
  }
}
