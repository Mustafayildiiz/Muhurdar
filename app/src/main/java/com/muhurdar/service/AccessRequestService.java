package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.AccessRequestPreview;
import com.muhurdar.dto.AccessRequestRequest;
import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.UserRef;
import com.muhurdar.mapper.ChangeMapper;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.PermissionRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.repository.UserSpecifications;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Drafting requests for a permission (docs/modules/access-request.md). */
@Service
public class AccessRequestService {

  static final String TARGET_USER_ID = "targetUserId";

  /** Field error of a user who does not exist or is not active. */
  static final String UNKNOWN = "NOT_FOUND";

  private final CurrentUser currentUser;
  private final ChangeService changeService;
  private final ChangeRepository changeRepository;
  private final AccessRequestDetailRepository accessRequestRepository;
  private final UserRepository userRepository;
  private final PermissionRepository permissionRepository;
  private final UserPermissionService userPermissionService;
  private final ApprovalChainFactory chainFactory;
  private final AccessDurationPolicy durationPolicy;
  private final SodPolicy sodPolicy;
  private final ChangeMapper mapper;
  private final Clock clock;

  public AccessRequestService(
      CurrentUser currentUser,
      ChangeService changeService,
      ChangeRepository changeRepository,
      AccessRequestDetailRepository accessRequestRepository,
      UserRepository userRepository,
      PermissionRepository permissionRepository,
      UserPermissionService userPermissionService,
      ApprovalChainFactory chainFactory,
      AccessDurationPolicy durationPolicy,
      SodPolicy sodPolicy,
      ChangeMapper mapper,
      Clock clock) {
    this.currentUser = currentUser;
    this.changeService = changeService;
    this.changeRepository = changeRepository;
    this.accessRequestRepository = accessRequestRepository;
    this.userRepository = userRepository;
    this.permissionRepository = permissionRepository;
    this.userPermissionService = userPermissionService;
    this.chainFactory = chainFactory;
    this.durationPolicy = durationPolicy;
    this.sodPolicy = sodPolicy;
    this.mapper = mapper;
    this.clock = clock;
  }

  /** Creates the draft of an access request; a conflict (R8) only keeps it from being submitted. */
  @Transactional
  public ChangeDetail create(AccessRequestRequest request) {
    Change change = changeService.newDraft(ChangeType.ACCESS_REQUEST);
    AccessRequestDetail detail = new AccessRequestDetail();
    apply(request, change, detail);
    changeRepository.save(change);
    detail.setChange(change);
    accessRequestRepository.saveAndFlush(detail);
    changeService.recordCreation(change);
    return changeService.detail(change.getId());
  }

  /** Replaces the content of an access request; only its requester may do that. */
  @Transactional
  public ChangeDetail update(Long id, AccessRequestRequest request) {
    Change change =
        changeService.lockForEdit(
            id, currentUser.require(), ChangeType.ACCESS_REQUEST, request.version());
    AccessRequestDetail detail =
        accessRequestRepository
            .findById(id)
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    Map<String, Object> before = snapshot(change, detail);
    apply(request, change, detail);
    changeService.storeEdit(change, before, snapshot(change, detail), clock.instant());
    return changeService.detail(id);
  }

  /** The user who fills in the form; most people request a permission for themselves. */
  @Transactional(readOnly = true)
  public UserRef self() {
    changeService.requireCreator();
    return UserRef.from(currentUser.require());
  }

  /** The people a permission can be requested for. */
  @Transactional(readOnly = true)
  public List<UserRef> targetOptions() {
    changeService.requireCreator();
    return userRepository
        .findAll(
            UserSpecifications.sorted(
                UserSpecifications.isActive(true), Sort.by("fullName", "username")))
        .stream()
        .map(UserRef::from)
        .toList();
  }

  /**
   * What submitting a request would lead to now; empty when the user or the permission is unknown.
   *
   * @param riskLevel null for the risk of the permission, which is also used instead of a lower one
   */
  @Transactional(readOnly = true)
  public Optional<AccessRequestPreview> preview(
      Long targetUserId, Long permissionId, RiskLevel riskLevel) {
    changeService.requireCreator();
    User viewer = currentUser.require();
    User target = userRepository.findById(targetUserId).filter(User::isActive).orElse(null);
    Permission permission = permissionRepository.findById(permissionId).orElse(null);
    if (target == null || permission == null) {
      return Optional.empty();
    }
    Change draft = new Change();
    draft.setRequester(viewer);
    draft.setRiskLevel(
        riskLevel == null || riskLevel.isLowerThan(permission.getRiskLevel())
            ? permission.getRiskLevel()
            : riskLevel);
    Optional<Permission> conflict = sodPolicy.conflictOf(target, permission, clock.instant());
    return Optional.of(
        new AccessRequestPreview(
            chainOf(draft, target, permission),
            mapper.toRef(target),
            permission.getCode(),
            conflict.isPresent(),
            // The permissions of others are not for everyone (docs/11).
            conflict
                .filter(held -> userPermissionService.maySee(viewer, target))
                .map(Permission::getCode)
                .orElse(null)));
  }

  private List<ApprovalStepResponse> chainOf(Change draft, User target, Permission permission) {
    try {
      return chainFactory.create(draft, target, permission.getSystem()).stream()
          .map(mapper::toResponse)
          .toList();
    } catch (BusinessException exception) {
      return List.of();
    }
  }

  private void apply(AccessRequestRequest request, Change change, AccessRequestDetail detail) {
    User target =
        userRepository
            .findById(request.targetUserId())
            .filter(User::isActive)
            .orElseThrow(() -> new InvalidFieldException(TARGET_USER_ID, UNKNOWN));
    Permission permission =
        permissionRepository
            .findById(request.permissionId())
            .orElseThrow(() -> new BusinessException(ErrorCode.PERMISSION_NOT_FOUND));
    ChangeService.applyRisk(change, request.riskLevel(), permission.getRiskLevel());
    durationPolicy.require(request.validUntil(), request.riskLevel());
    change.setTitle(request.title().strip());
    detail.setTargetUser(target);
    detail.setPermission(permission);
    detail.setValidUntil(request.validUntil());
    detail.setReason(ChangeService.textOf(request.reason()));
  }

  private static Map<String, Object> snapshot(Change change, AccessRequestDetail detail) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("title", change.getTitle());
    values.put(TARGET_USER_ID, detail.getTargetUser().getId());
    values.put("permissionId", detail.getPermission().getId());
    values.put("validUntil", detail.getValidUntil().toString());
    values.put("reason", detail.getReason());
    values.put("riskLevel", change.getRiskLevel().name());
    values.put("riskFloor", change.getRiskFloor().name());
    return values;
  }
}
