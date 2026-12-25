package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.UserCreateRequest;
import com.muhurdar.dto.UserEditData;
import com.muhurdar.dto.UserRef;
import com.muhurdar.dto.UserResponse;
import com.muhurdar.dto.UserUpdateRequest;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.repository.RoleRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.repository.UserSpecifications;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Management of the users and their manager hierarchy (docs/modules/user-management.md). Only ADMIN
 * changes users; SECURITY and AUDITOR may read the list.
 */
@Service
public class UserAdminService {

  static final int LOOKUP_LIMIT = 10;

  private static final String LAST_ADMIN = "LAST_ADMIN";

  private static final String ENTITY_TYPE = "USER";
  private static final String ACTIVE = "active";
  private static final String FULL_NAME = "fullName";
  private static final String MANAGER_ID = "managerId";
  private static final String ROLES = "roles";
  private static final int MAX_PAGE_SIZE = 100;
  private static final Set<String> SORTABLE_FIELDS =
      Set.of("id", "username", FULL_NAME, "createdAt");
  private static final Sort BY_NAME = Sort.by(FULL_NAME);

  private final CurrentUser currentUser;
  private final UserRepository userRepository;
  private final RoleRepository roleRepository;
  private final PasswordPolicy passwordPolicy;
  private final PasswordEncoder passwordEncoder;
  private final AuditService auditService;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;

  public UserAdminService(
      CurrentUser currentUser,
      UserRepository userRepository,
      RoleRepository roleRepository,
      PasswordPolicy passwordPolicy,
      PasswordEncoder passwordEncoder,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher,
      Clock clock) {
    this.currentUser = currentUser;
    this.userRepository = userRepository;
    this.roleRepository = roleRepository;
    this.passwordPolicy = passwordPolicy;
    this.passwordEncoder = passwordEncoder;
    this.auditService = auditService;
    this.eventPublisher = eventPublisher;
    this.clock = clock;
  }

  /** Lists users; every filter is optional. */
  @Transactional(readOnly = true)
  public PageResponse<UserResponse> search(
      String text, Role role, Boolean active, Pageable pageable) {
    currentUser.requireAnyRole(Role.ADMIN, Role.SECURITY, Role.AUDITOR);
    Specification<User> filter = matching(text);
    if (role != null) {
      filter = filter.and(UserSpecifications.hasRole(role));
    }
    if (active != null) {
      filter = filter.and(UserSpecifications.isActive(active));
    }
    int size = Math.clamp(pageable.getPageSize(), 1, MAX_PAGE_SIZE);
    // A query offset is an int; pages that far out are empty anyway.
    int number = Math.min(pageable.getPageNumber(), Integer.MAX_VALUE / size);
    Page<User> page =
        userRepository.findAll(
            UserSpecifications.sorted(filter, sortableBy(pageable.getSort())),
            PageRequest.of(number, size));
    // Fills the roles and managers of the users above with one query instead of one per row.
    userRepository.findWithRolesAndManagerByIdIn(page.map(User::getId).getContent());
    return PageResponse.from(page.map(UserResponse::from));
  }

  /** Active users for the pickers of the forms. */
  @Transactional(readOnly = true)
  public List<UserRef> lookup(String text) {
    Specification<User> filter = matching(text).and(UserSpecifications.isActive(true));
    return userRepository
        .findAll(UserSpecifications.sorted(filter, BY_NAME), PageRequest.of(0, LOOKUP_LIMIT))
        .map(UserRef::from)
        .getContent();
  }

  @Transactional(readOnly = true)
  public UserEditData editData(Long id) {
    currentUser.requireAnyRole(Role.ADMIN);
    User user = userRepository.findById(id).orElseThrow(UserAdminService::notFound);
    return new UserEditData(UserResponse.from(user), user.getLocale());
  }

  /**
   * People who can be picked as a manager: active users, and the present manager of {@code userId}
   * even when inactive, because saving the form must not remove it.
   *
   * @param userId the user being edited, or null for a new one
   */
  @Transactional(readOnly = true)
  public List<UserRef> managerOptions(Long userId) {
    currentUser.requireAnyRole(Role.ADMIN);
    Specification<User> filter = UserSpecifications.isActive(true);
    if (userId != null) {
      filter =
          userRepository
              .findManagerId(userId)
              .map(UserSpecifications::hasId)
              .map(filter::or)
              .orElse(filter)
              .and(Specification.not(UserSpecifications.hasId(userId)));
    }
    return userRepository.findAll(UserSpecifications.sorted(filter, BY_NAME)).stream()
        .map(UserRef::from)
        .toList();
  }

  @Transactional
  public UserResponse create(UserCreateRequest request, boolean active) {
    currentUser.requireAnyRole(Role.ADMIN);
    passwordPolicy.validate(request.password());
    if (userRepository.existsByUsername(request.username())) {
      throw new BusinessException(ErrorCode.USERNAME_TAKEN);
    }
    Instant now = clock.instant();
    User user = new User();
    user.setUsername(request.username());
    user.setFullName(request.fullName().strip());
    user.setPasswordHash(passwordEncoder.encode(request.password()));
    user.setManager(request.managerId() == null ? null : findManager(request.managerId()));
    user.setRoles(new HashSet<>(roleRepository.findByNameIn(request.roles())));
    user.setLocale(request.locale());
    user.setActive(active);
    user.setCreatedAt(now);
    user.setUpdatedAt(now);
    try {
      userRepository.saveAndFlush(user);
    } catch (DataIntegrityViolationException exception) {
      // A parallel request took the name after the check above.
      throw new BusinessException(ErrorCode.USERNAME_TAKEN, exception);
    }

    UserResponse response = UserResponse.from(user);
    Map<String, Object> created = new LinkedHashMap<>();
    created.put("username", user.getUsername());
    created.put(FULL_NAME, user.getFullName());
    created.put(MANAGER_ID, request.managerId());
    created.put(ROLES, response.roles().stream().map(Role::name).toList());
    created.put("locale", user.getLocale());
    created.put(ACTIVE, active);
    auditService.record(AuditAction.USER_CREATED, ENTITY_TYPE, user.getId(), null, created);
    return response;
  }

  @Transactional
  public UserResponse update(Long id, UserUpdateRequest request) {
    currentUser.requireAnyRole(Role.ADMIN);
    lockShared(request.managerId() != null, Boolean.FALSE.equals(request.active()));
    User user = changeableUser(id);

    Map<String, Object> before = snapshot(user);
    if (request.managerId() != null) {
      user.setManager(
          request.managerId().map(managerId -> newManagerOf(id, managerId)).orElse(null));
    }
    if (request.fullName() != null) {
      user.setFullName(request.fullName().strip());
    }
    if (request.password() != null) {
      passwordPolicy.validate(request.password());
      user.setPasswordHash(passwordEncoder.encode(request.password()));
    }
    AuditDiff diff = AuditDiffHelper.diff(before, snapshot(user));
    boolean detailsChanged = !diff.newValue().isEmpty();
    if (detailsChanged) {
      auditService.record(
          AuditAction.USER_UPDATED, ENTITY_TYPE, id, diff.oldValue(), diff.newValue());
    }

    boolean activityChanged = request.active() != null && request.active() != user.isActive();
    if (activityChanged) {
      if (!request.active()) {
        requireAnotherAdministrator(user, ACTIVE);
      }
      changeActivity(user, request.active());
    }
    if (detailsChanged || activityChanged) {
      user.setUpdatedAt(clock.instant());
    }
    return UserResponse.from(user);
  }

  /** Saves the details and the roles together: when one is rejected, neither is stored. */
  @Transactional
  public UserResponse update(Long id, UserUpdateRequest request, Set<Role> roles) {
    currentUser.requireAnyRole(Role.ADMIN);
    lockShared(request.managerId() != null, true);
    update(id, request);
    return changeRoles(id, roles);
  }

  /**
   * Replaces the role list.
   *
   * @param roles the complete new list, at least one role
   */
  @Transactional
  public UserResponse changeRoles(Long id, Set<Role> roles) {
    currentUser.requireAnyRole(Role.ADMIN);
    lockShared(false, !roles.contains(Role.ADMIN));
    User user = changeableUser(id);
    List<Role> before = UserResponse.from(user).roles();
    if (!roles.equals(Set.copyOf(before))) {
      if (addsApproverRole(before, roles) && id.equals(currentUser.require().getId())) {
        throw new BusinessException(ErrorCode.ADMIN_SELF_APPROVER_ROLE);
      }
      if (!roles.contains(Role.ADMIN)) {
        requireAnotherAdministrator(user, ROLES);
      }
      user.setRoles(new HashSet<>(roleRepository.findByNameIn(roles)));
      user.setUpdatedAt(clock.instant());
      auditService.record(
          AuditAction.ROLES_CHANGED,
          ENTITY_TYPE,
          id,
          Map.of(ROLES, before.stream().map(Role::name).toList()),
          Map.of(ROLES, roles.stream().sorted().map(Role::name).toList()));
    }
    return UserResponse.from(user);
  }

  /**
   * Refuses to take away the last active administrator: nobody could manage users any more.
   *
   * @param field the input that would do it
   */
  private void requireAnotherAdministrator(User user, String field) {
    if (!user.isActive() || !UserResponse.from(user).roles().contains(Role.ADMIN)) {
      return;
    }
    if (userRepository.findOtherActiveUsersWithRole(Role.ADMIN, user.getId()).isEmpty()) {
      throw new InvalidFieldException(field, LAST_ADMIN);
    }
  }

  private static boolean addsApproverRole(List<Role> before, Set<Role> after) {
    return after.stream().anyMatch(role -> role.isApproverRole() && !before.contains(role));
  }

  /** How many users hold each role, whether active or not. */
  @Transactional(readOnly = true)
  public Map<Role, Long> countByRole() {
    currentUser.requireAnyRole(Role.ADMIN);
    Map<Role, Long> counts = new EnumMap<>(Role.class);
    for (Role role : Role.values()) {
      counts.put(role, 0L);
    }
    userRepository.countUsersByRole().forEach(count -> counts.put(count.role(), count.users()));
    return counts;
  }

  /** Always in this order and before the row of the user; otherwise two changes could deadlock. */
  private void lockShared(boolean hierarchy, boolean administrators) {
    if (hierarchy) {
      userRepository.lockManagerHierarchy();
    }
    if (administrators) {
      userRepository.lockAdministrators();
    }
  }

  /** Locks the user for a change; demo accounts are shared and stay as they are. */
  private User changeableUser(Long id) {
    User user = userRepository.findByIdForUpdate(id).orElseThrow(UserAdminService::notFound);
    if (user.isDemo()) {
      throw new BusinessException(ErrorCode.DEMO_ACCOUNT_LOCKED);
    }
    return user;
  }

  private void changeActivity(User user, boolean active) {
    user.setActive(active);
    auditService.record(
        active ? AuditAction.USER_ACTIVATED : AuditAction.USER_DEACTIVATED,
        ENTITY_TYPE,
        user.getId(),
        Map.of(ACTIVE, !active),
        Map.of(ACTIVE, active));
    if (!active) {
      eventPublisher.publishEvent(new UserDeactivatedEvent(user.getId()));
    }
  }

  private User newManagerOf(Long userId, Long managerId) {
    User manager = findManager(managerId);
    Set<Long> visited = new HashSet<>();
    Long current = managerId;
    while (current != null && visited.add(current)) {
      if (current.equals(userId)) {
        throw new BusinessException(ErrorCode.MANAGER_CYCLE);
      }
      current = userRepository.findManagerId(current).orElse(null);
    }
    return manager;
  }

  private User findManager(Long managerId) {
    return userRepository
        .findById(managerId)
        .orElseThrow(() -> new InvalidFieldException(MANAGER_ID, "NOT_FOUND"));
  }

  /** The fields whose change is a {@code USER_UPDATED}; the hash itself is never recorded. */
  private static Map<String, Object> snapshot(User user) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put(FULL_NAME, user.getFullName());
    values.put(MANAGER_ID, user.getManager() == null ? null : user.getManager().getId());
    values.put("password", user.getPasswordHash());
    return values;
  }

  private static Specification<User> matching(String text) {
    // PostgreSQL rejects NUL characters in text parameters.
    String wanted = text == null ? "" : text.replace("\0", "").strip();
    return StringUtils.hasText(wanted)
        ? UserSpecifications.containsText(wanted)
        : Specification.unrestricted();
  }

  private static Sort sortableBy(Sort requested) {
    Sort allowed =
        Sort.by(
            requested.stream()
                .filter(order -> SORTABLE_FIELDS.contains(order.getProperty()))
                .toList());
    return allowed.isSorted() ? allowed : BY_NAME;
  }

  private static BusinessException notFound() {
    return new BusinessException(ErrorCode.NOT_FOUND);
  }
}
