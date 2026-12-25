package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.ChangeFilter;
import com.muhurdar.dto.ChangeSummary;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.mapper.ChangeMapper;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.SystemChangeDetail;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.ChangeSpecifications;
import com.muhurdar.repository.SystemChangeDetailRepository;
import com.muhurdar.repository.TargetSystemRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Records: who sees them, and drafting system changes (docs/modules/change-management.md). */
@Service
public class ChangeService {

  static final String ENTITY_TYPE = "CHANGE";

  private static final String TITLE = "title";
  private static final String RISK_LEVEL = "riskLevel";
  private static final String RISK_FLOOR = "riskFloor";
  private static final String PLANNED_AT = "plannedAt";
  private static final String UPDATED_AT = "updatedAt";
  private static final String INVALID = "INVALID";

  private static final int MAX_PAGE_SIZE = 100;

  /** Later dates are typing errors, and the database could not store all of them. */
  private static final int MAX_YEAR = 9999;

  private static final Set<ChangeStatus> REVIEWED =
      EnumSet.of(ChangeStatus.DRAFT, ChangeStatus.PENDING_APPROVAL, ChangeStatus.APPROVED);

  private static final Set<String> SORTABLE_FIELDS = Set.of("id", "createdAt", UPDATED_AT);

  private final CurrentUser currentUser;
  private final ChangeRepository changeRepository;
  private final SystemChangeDetailRepository systemChangeRepository;
  private final AccessRequestDetailRepository accessRequestRepository;
  private final ApprovalStepRepository approvalStepRepository;
  private final TargetSystemRepository systemRepository;
  private final ChangeActionService actionService;
  private final ChangeTransitions transitions;
  private final ChangeMapper mapper;
  private final AuditService auditService;
  private final PlanReviewService planReviewService;
  private final Clock clock;

  public ChangeService(
      CurrentUser currentUser,
      ChangeRepository changeRepository,
      SystemChangeDetailRepository systemChangeRepository,
      AccessRequestDetailRepository accessRequestRepository,
      ApprovalStepRepository approvalStepRepository,
      TargetSystemRepository systemRepository,
      ChangeActionService actionService,
      ChangeTransitions transitions,
      ChangeMapper mapper,
      AuditService auditService,
      PlanReviewService planReviewService,
      Clock clock) {
    this.currentUser = currentUser;
    this.changeRepository = changeRepository;
    this.systemChangeRepository = systemChangeRepository;
    this.accessRequestRepository = accessRequestRepository;
    this.approvalStepRepository = approvalStepRepository;
    this.systemRepository = systemRepository;
    this.actionService = actionService;
    this.transitions = transitions;
    this.mapper = mapper;
    this.auditService = auditService;
    this.planReviewService = planReviewService;
    this.clock = clock;
  }

  /** Lists the records the user may see, last updated first unless sorted otherwise. */
  @Transactional(readOnly = true)
  public PageResponse<ChangeSummary> search(ChangeFilter filter, Pageable pageable) {
    User user = currentUser.require();
    Specification<Change> matching = visibleTo(user);
    if (filter.mine()) {
      matching = matching.and(ChangeSpecifications.requestedBy(user.getId()));
    }
    if (filter.status() != null) {
      matching = matching.and(ChangeSpecifications.hasStatus(filter.status()));
    }
    if (filter.type() != null) {
      matching = matching.and(ChangeSpecifications.hasType(filter.type()));
    }
    if (filter.riskLevel() != null) {
      matching = matching.and(ChangeSpecifications.hasRiskLevel(filter.riskLevel()));
    }
    if (filter.from() != null) {
      matching = matching.and(ChangeSpecifications.createdFrom(startOf("from", filter.from(), 0)));
    }
    if (filter.to() != null) {
      matching = matching.and(ChangeSpecifications.createdBefore(startOf("to", filter.to(), 1)));
    }
    if (StringUtils.hasText(filter.q())) {
      matching = matching.and(ChangeSpecifications.matches(filter.q().strip()));
    }
    int size = Math.clamp(pageable.getPageSize(), 1, MAX_PAGE_SIZE);
    // A query offset is an int; pages that far out are empty anyway.
    int number = Math.min(pageable.getPageNumber(), Integer.MAX_VALUE / size);
    return PageResponse.from(
        changeRepository
            .findAll(matching, PageRequest.of(number, size, sortableBy(pageable.getSort())))
            .map(mapper::toSummary));
  }

  /** The unfinished records that the user requested, last updated first. */
  @Transactional(readOnly = true)
  public PageResponse<ChangeSummary> openRecords(Pageable pageable) {
    User user = currentUser.require();
    return PageResponse.from(
        changeRepository
            .findAll(
                visibleTo(user)
                    .and(ChangeSpecifications.requestedBy(user.getId()))
                    .and(ChangeSpecifications.isOpen()),
                PageRequest.of(
                    pageable.getPageNumber(), pageable.getPageSize(), sortableBy(Sort.unsorted())))
            .map(mapper::toSummary));
  }

  /** Counts the records of the list for every status, also for those without any. */
  @Transactional(readOnly = true)
  public Map<ChangeStatus, Long> countByStatus() {
    Specification<Change> visible = visibleTo(currentUser.require());
    Map<ChangeStatus, Long> counts = new EnumMap<>(ChangeStatus.class);
    for (ChangeStatus status : ChangeStatus.values()) {
      counts.put(
          status, changeRepository.count(visible.and(ChangeSpecifications.hasStatus(status))));
    }
    return counts;
  }

  /** Numbers of the given records by their id, without the ones that the user may not see. */
  @Transactional(readOnly = true)
  public Map<Long, String> displayNumbers(Collection<Long> ids) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    return changeRepository
        .findAll(visibleTo(currentUser.require()).and(ChangeSpecifications.hasAnyId(ids)))
        .stream()
        .collect(
            Collectors.toMap(Change::getId, change -> change.getType().displayNo(change.getId())));
  }

  @Transactional(readOnly = true)
  public ChangeDetail detail(Long id) {
    User user = currentUser.require();
    Change change = requireVisible(id, user);
    return toDetail(change, systemChangeRepository.findById(id).orElse(null), user);
  }

  /** The level an approver has raised the risk of the record to; empty when nobody did. */
  @Transactional(readOnly = true)
  public Optional<RiskLevel> raisedRiskFloor(Long id) {
    return Optional.ofNullable(requireVisible(id, currentUser.require()).getRaisedRiskFloor());
  }

  /** What kind of record it is; decides what an edit of it has to contain. */
  @Transactional(readOnly = true)
  public ChangeType typeOf(Long id) {
    return requireVisible(id, currentUser.require()).getType();
  }

  /** The record, or {@code NOT_FOUND} when it does not exist or the user may not see it. */
  Change requireVisible(Long id, User user) {
    return changeRepository
        .findOne(visibleTo(user).and(ChangeSpecifications.hasId(id)))
        .orElseThrow(ChangeService::notFound);
  }

  boolean isVisible(Long id, User user) {
    return changeRepository.exists(visibleTo(user).and(ChangeSpecifications.hasId(id)));
  }

  /** Creates the draft of a system change. */
  @Transactional
  public ChangeDetail createSystemChange(SystemChangeRequest request) {
    Change change = newDraft(ChangeType.SYSTEM_CHANGE);
    SystemChangeDetail detail = new SystemChangeDetail();
    apply(request, change, detail, change.getCreatedAt());
    changeRepository.save(change);
    detail.setChange(change);
    systemChangeRepository.saveAndFlush(detail);
    recordCreation(change);
    return toDetail(change, detail, change.getRequester());
  }

  /** Only some roles may open records (docs/06). */
  void requireCreator() {
    currentUser.requireAnyRole(Role.EMPLOYEE, Role.MANAGER, Role.SYSTEM_OWNER, Role.SECURITY);
  }

  /** A new record of the user without any content. */
  Change newDraft(ChangeType type) {
    requireCreator();
    return newRecord(type, clock.instant());
  }

  /** Like {@link #newDraft}, but for whoever the caller has allowed to open the record. */
  Change newRecord(ChangeType type, Instant now) {
    Change change = new Change();
    change.setType(type);
    change.setStatus(ChangeStatus.DRAFT);
    change.setRequester(currentUser.require());
    change.setCreatedAt(now);
    change.setUpdatedAt(now);
    return change;
  }

  void recordCreation(Change change) {
    Map<String, Object> created = new LinkedHashMap<>();
    created.put("type", change.getType().name());
    created.put(TITLE, change.getTitle());
    created.put(RISK_LEVEL, change.getRiskLevel().name());
    created.put(RISK_FLOOR, change.getRiskFloor().name());
    auditService.record(AuditAction.CHANGE_CREATED, ENTITY_TYPE, change.getId(), null, created);
  }

  /**
   * Replaces the content of a system change; only its requester may do that. An approved record
   * becomes the draft of a new revision (R4), unless its content stays the same.
   */
  @Transactional
  public ChangeDetail updateSystemChange(Long id, SystemChangeRequest request) {
    User user = currentUser.require();
    Change change = lockForEdit(id, user, ChangeType.SYSTEM_CHANGE, request.version());
    SystemChangeDetail detail =
        systemChangeRepository.findById(id).orElseThrow(ChangeService::notFound);
    Instant now = clock.instant();
    Map<String, Object> before = snapshot(change, detail);
    apply(request, change, detail, now);
    storeEdit(change, before, snapshot(change, detail), now);
    return toDetail(change, detail, user);
  }

  /** Locks a record whose requester replaces its content. */
  Change lockForEdit(Long id, User user, ChangeType type, Long version) {
    Change change = lockForRequester(id, user);
    if (change.getStatus() == ChangeStatus.PENDING_APPROVAL) {
      throw new BusinessException(ErrorCode.PENDING_EDIT_FORBIDDEN);
    }
    if ((change.getStatus() != ChangeStatus.DRAFT && change.getStatus() != ChangeStatus.APPROVED)
        || change.getType() != type) {
      throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
    }
    requireVersion(change, version);
    return change;
  }

  /**
   * Stores a record with replaced content. An approved one becomes the draft of a new revision
   * (R4); nothing happens when the content is still the same.
   *
   * @param before the content before the edit, like {@code after} by the names of its fields
   */
  void storeEdit(
      Change change, Map<String, Object> before, Map<String, Object> after, Instant now) {
    AuditDiff diff = AuditDiffHelper.diff(before, after);
    if (diff.newValue().isEmpty()) {
      return;
    }
    boolean approved = change.getStatus() == ChangeStatus.APPROVED;
    Map<String, Object> changed = new LinkedHashMap<>(diff.newValue());
    changed.put("revision", approved ? change.getRevision() + 1 : change.getRevision());
    auditService.record(
        AuditAction.CHANGE_UPDATED, ENTITY_TYPE, change.getId(), diff.oldValue(), changed);
    if (approved) {
      transitions.returnToDraft(
          change, List.of(), ChangeReturnedToDraftEvent.Reason.EDITED_AFTER_APPROVAL, now);
    } else {
      transitions.store(change, now);
    }
  }

  /** Locks a record for an action that only its requester may take. */
  Change lockForRequester(Long id, User user) {
    return lockForRequester(id, user, ErrorCode.ACCESS_DENIED);
  }

  /**
   * @param refusal the answer for others who see the record
   */
  Change lockForRequester(Long id, User user, ErrorCode refusal) {
    Change change = lockVisible(id, user);
    if (!actionService.isRequester(change, user)) {
      throw new BusinessException(refusal);
    }
    return change;
  }

  /** Locks a record, or fails with {@code NOT_FOUND} like {@link #requireVisible}. */
  Change lockVisible(Long id, User user) {
    // Checked before the entity is loaded, so that the locking query below reads the newest row.
    if (!isVisible(id, user)) {
      throw notFound();
    }
    return changeRepository.findByIdForUpdate(id).orElseThrow(ChangeService::notFound);
  }

  static void requireVersion(Change change, Long version) {
    if (version == null) {
      throw new InvalidFieldException("version", "NOT_NULL");
    }
    if (!version.equals(change.getVersion())) {
      throw new BusinessException(ErrorCode.CONCURRENT_MODIFICATION);
    }
  }

  /** SECURITY and AUDITOR see all records, ADMIN none, everyone else the ones they belong to. */
  private Specification<Change> visibleTo(User user) {
    if (currentUser.hasAnyRole(Role.SECURITY, Role.AUDITOR)) {
      return Specification.unrestricted();
    }
    if (currentUser.hasAnyRole(Role.EMPLOYEE, Role.MANAGER, Role.SYSTEM_OWNER)) {
      return ChangeSpecifications.involving(user.getId(), clock.instant());
    }
    return ChangeSpecifications.none();
  }

  private void apply(
      SystemChangeRequest request, Change change, SystemChangeDetail detail, Instant now) {
    TargetSystem system =
        systemRepository
            .findById(request.targetSystemId())
            .orElseThrow(() -> new BusinessException(ErrorCode.TARGET_SYSTEM_NOT_FOUND));
    applyRisk(change, request.riskLevel(), system.getRiskLevel());
    change.setTitle(request.title().strip());
    change.setDescription(textOf(request.description()));
    change.setPlannedAt(plannedAt(request.plannedAt(), now));
    detail.setTargetSystem(system);
    detail.setSteps(textOf(request.steps()));
    detail.setBackoutPlan(textOf(request.backoutPlan()));
    detail.setChecklist(request.checklist().stream().map(String::strip).toList());
  }

  /**
   * Sets the risk of a record together with its floor: the risk of what the record is about, unless
   * an approver has raised the one of the record further.
   *
   * @param ofSubject the risk of the target system or the permission
   */
  static void applyRisk(Change change, RiskLevel riskLevel, RiskLevel ofSubject) {
    RiskLevel raised = change.getRaisedRiskFloor();
    RiskLevel floor = raised != null && ofSubject.isLowerThan(raised) ? raised : ofSubject;
    if (riskLevel.isLowerThan(floor)) {
      throw new BusinessException(ErrorCode.RISK_BELOW_FLOOR);
    }
    change.setRiskLevel(riskLevel);
    change.setRiskFloor(floor);
  }

  private static Instant plannedAt(OffsetDateTime plannedAt, Instant now) {
    if (plannedAt == null) {
      return null;
    }
    if (plannedAt.getYear() > MAX_YEAR) {
      throw new InvalidFieldException(PLANNED_AT, INVALID);
    }
    Instant planned = plannedAt.toInstant();
    if (planned.isBefore(now)) {
      throw new BusinessException(ErrorCode.PLANNED_AT_IN_PAST);
    }
    return planned;
  }

  /** Browsers send line breaks as CR LF, API clients mostly as LF; only LF is stored. */
  static String textOf(String input) {
    return StringUtils.hasText(input) ? input.replace("\r\n", "\n").strip() : null;
  }

  ChangeDetail toDetail(Change change, SystemChangeDetail systemChange, User user) {
    AccessRequestDetail accessRequest =
        systemChange == null ? accessRequestRepository.findById(change.getId()).orElse(null) : null;
    boolean plannedAtPassed =
        change.getStatus() == ChangeStatus.APPROVED
            && change.getPlannedAt() != null
            && change.getPlannedAt().isBefore(clock.instant());
    List<ApprovalStep> steps =
        approvalStepRepository.findByChangeIdOrderByRevisionAscStepOrderAsc(change.getId());
    return mapper.toDetail(
        change,
        systemChange,
        accessRequest,
        steps,
        plannedAtPassed,
        actionService.allowedActions(change, steps, user),
        planWarnings(change, systemChange));
  }

  /** Only as long as the plan can still be changed; later nobody can do anything about them. */
  private List<String> planWarnings(Change change, SystemChangeDetail systemChange) {
    return systemChange != null && REVIEWED.contains(change.getStatus())
        ? planReviewService.warnings(systemChange.getSteps(), systemChange.getBackoutPlan())
        : List.of();
  }

  private static Map<String, Object> snapshot(Change change, SystemChangeDetail detail) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put(TITLE, change.getTitle());
    values.put("description", change.getDescription());
    values.put("targetSystemId", detail.getTargetSystem().getId());
    values.put("steps", detail.getSteps());
    values.put("backoutPlan", detail.getBackoutPlan());
    values.put("checklist", List.copyOf(detail.getChecklist()));
    values.put(
        PLANNED_AT,
        change.getPlannedAt() == null
            ? null
            : OffsetDateTime.ofInstant(change.getPlannedAt(), ISTANBUL_ZONE).toString());
    values.put(RISK_LEVEL, change.getRiskLevel().name());
    values.put(RISK_FLOOR, change.getRiskFloor().name());
    return values;
  }

  /** When a day of Istanbul begins; a year that no date can have is an invalid field. */
  public static Instant startOf(String field, LocalDate day, int daysLater) {
    if (day.getYear() < 1 || day.getYear() > MAX_YEAR) {
      throw new InvalidFieldException(field, INVALID);
    }
    return day.plusDays(daysLater).atStartOfDay(ISTANBUL_ZONE).toInstant();
  }

  private static Sort sortableBy(Sort requested) {
    Sort sort =
        Sort.by(
            requested.stream()
                .filter(order -> SORTABLE_FIELDS.contains(order.getProperty()))
                .toList());
    // Equal times would otherwise move between the pages.
    return (sort.isSorted() ? sort : Sort.by(Sort.Direction.DESC, UPDATED_AT))
        .and(Sort.by(Sort.Direction.DESC, "id"));
  }

  private static BusinessException notFound() {
    return new BusinessException(ErrorCode.NOT_FOUND);
  }

  /** Id of the record with a number such as "CHG-12"; empty when the user sees no such record. */
  @Transactional(readOnly = true)
  public Optional<Long> findIdByNumber(String number) {
    return changeRepository
        .findOne(
            visibleTo(currentUser.require()).and(ChangeSpecifications.hasNumber(number.strip())))
        .map(Change::getId);
  }
}
