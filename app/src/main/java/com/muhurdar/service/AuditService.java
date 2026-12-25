package com.muhurdar.service;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentActorProvider;
import com.muhurdar.dto.AuditFilter;
import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.AuditLog;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.repository.AuditLogRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.text.Collator;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Append-only audit recording and authorized audit log search service (R7). Writes participate in
 * the caller's transaction so rolled-back operations leave no audit entry.
 */
@Service
public class AuditService {

  public static final String SYSTEM_FLAG_KEY = "system";

  /** Names under which the new values of an event refer to a record (docs/13). */
  public static final List<String> CHANGE_KEYS = List.of("changeId", "revokeChangeId");

  private static final int MAX_PAGE_SIZE = 100;
  private static final String ID = "id";
  private static final String CREATED_AT = "createdAt";
  private static final String ENTITY_TYPE = "entityType";
  private static final String ENTITY_ID = "entityId";
  private static final Set<String> SORTABLE_FIELDS = Set.of(ID, CREATED_AT, "action");
  private static final Locale TURKISH = Locale.of("tr");

  private final AuditLogRepository auditLogRepository;
  private final EntityManager entityManager;
  private final CurrentActorProvider currentActorProvider;
  private final Clock clock;

  public AuditService(
      AuditLogRepository auditLogRepository,
      EntityManager entityManager,
      CurrentActorProvider currentActorProvider,
      Clock clock) {
    this.auditLogRepository = auditLogRepository;
    this.entityManager = entityManager;
    this.currentActorProvider = currentActorProvider;
    this.clock = clock;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public AuditLog record(
      AuditAction action,
      String entityType,
      Long entityId,
      Map<String, ?> oldValue,
      Map<String, ?> newValue) {
    User actor = currentActorProvider.currentUser().orElse(null);
    return persist(actor, actor == null, action, entityType, entityId, oldValue, newValue);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public AuditLog recordSystem(
      AuditAction action,
      String entityType,
      Long entityId,
      Map<String, ?> oldValue,
      Map<String, ?> newValue) {
    return persist(null, true, action, entityType, entityId, oldValue, newValue);
  }

  /**
   * Records an event caused by a person whose identity is not proven, e.g. a failed login. The
   * actor is unknown, but unlike {@link #recordSystem} the entry is not flagged as a system job.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public AuditLog recordUnauthenticated(
      AuditAction action,
      String entityType,
      Long entityId,
      Map<String, ?> oldValue,
      Map<String, ?> newValue) {
    return persist(null, false, action, entityType, entityId, oldValue, newValue);
  }

  @Transactional(readOnly = true)
  public PageResponse<AuditLogResponse> search(AuditFilter filter, Pageable pageable) {
    requireReader();
    int pageSize = clampPageSize(pageable.getPageSize());
    // A query offset is an int; pages that far out are empty anyway.
    int pageNumber = Math.min(pageable.getPageNumber(), Integer.MAX_VALUE / pageSize);
    Pageable bounded = PageRequest.of(pageNumber, pageSize, pageable.getSort());

    CriteriaBuilder cb = entityManager.getCriteriaBuilder();

    CriteriaQuery<AuditLog> dataQuery = cb.createQuery(AuditLog.class);
    Root<AuditLog> dataRoot = dataQuery.from(AuditLog.class);
    dataQuery.where(buildPredicates(cb, dataRoot, filter));
    dataQuery.orderBy(buildOrders(cb, dataRoot, bounded.getSort()));
    TypedQuery<AuditLog> typedQuery = entityManager.createQuery(dataQuery);
    typedQuery.setFirstResult((int) bounded.getOffset());
    typedQuery.setMaxResults(bounded.getPageSize());
    List<AuditLogResponse> content =
        typedQuery.getResultList().stream().map(this::toResponse).toList();

    CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
    Root<AuditLog> countRoot = countQuery.from(AuditLog.class);
    countQuery.select(cb.count(countRoot));
    countQuery.where(buildPredicates(cb, countRoot, filter));
    long total = entityManager.createQuery(countQuery).getSingleResult();

    Page<AuditLogResponse> page = new PageImpl<>(content, bounded, total);
    return PageResponse.from(page);
  }

  /** Everybody who can be the actor of an event, also people who have left. */
  @Transactional(readOnly = true)
  public List<UserRef> actors() {
    requireReader();
    return entityManager.createQuery("select u from User u", User.class).getResultList().stream()
        .map(UserRef::from)
        .sorted(Comparator.comparing(UserRef::fullName, Collator.getInstance(TURKISH)))
        .toList();
  }

  private void requireReader() {
    Set<Role> roles = currentActorProvider.currentRoles();
    if (!roles.contains(Role.SECURITY) && !roles.contains(Role.AUDITOR)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
  }

  static int clampPageSize(int requestedSize) {
    return Math.min(Math.max(requestedSize, 1), MAX_PAGE_SIZE);
  }

  private static Predicate[] buildPredicates(
      CriteriaBuilder cb, Root<AuditLog> root, AuditFilter filter) {
    List<Predicate> predicates = new ArrayList<>();
    if (StringUtils.hasText(filter.entityType())) {
      predicates.add(cb.equal(root.get(ENTITY_TYPE), filter.entityType()));
    }
    if (filter.entityId() != null) {
      predicates.add(cb.equal(root.get(ENTITY_ID), filter.entityId()));
    }
    if (filter.changeId() != null) {
      predicates.add(isAbout(cb, root, filter.changeId()));
    }
    if (filter.actorId() != null) {
      predicates.add(cb.equal(root.get("actor").get("id"), filter.actorId()));
    }
    if (filter.action() != null) {
      predicates.add(cb.equal(root.get("action"), filter.action()));
    }
    if (filter.from() != null) {
      predicates.add(cb.greaterThanOrEqualTo(root.get(CREATED_AT), filter.from()));
    }
    if (filter.to() != null) {
      predicates.add(cb.lessThanOrEqualTo(root.get(CREATED_AT), filter.to()));
    }
    return predicates.toArray(Predicate[]::new);
  }

  /** Events of the record itself, or of another entity whose new values name the record. */
  private static Predicate isAbout(CriteriaBuilder cb, Root<AuditLog> root, Long changeId) {
    Predicate ofChange = cb.equal(root.get(ENTITY_TYPE), ChangeService.ENTITY_TYPE);
    Predicate[] named =
        CHANGE_KEYS.stream()
            .map(
                key ->
                    cb.equal(
                        cb.function(
                            "jsonb_extract_path_text",
                            String.class,
                            root.get("newValue"),
                            cb.literal(key)),
                        changeId.toString()))
            .toArray(Predicate[]::new);
    return cb.or(
        cb.and(ofChange, cb.equal(root.get(ENTITY_ID), changeId)),
        cb.and(cb.not(ofChange), cb.or(named)));
  }

  private static List<Order> buildOrders(CriteriaBuilder cb, Root<AuditLog> root, Sort sort) {
    List<Order> orders = new ArrayList<>();
    for (Sort.Order order : sort) {
      if (SORTABLE_FIELDS.contains(order.getProperty())) {
        orders.add(
            order.isAscending()
                ? cb.asc(root.get(order.getProperty()))
                : cb.desc(root.get(order.getProperty())));
      }
    }
    if (orders.isEmpty()) {
      orders.add(cb.desc(root.get(CREATED_AT)));
    }
    if (sort.getOrderFor(ID) == null) {
      // Events of one transaction may have the same time; pages need a fixed order.
      orders.add(orders.getLast().isAscending() ? cb.asc(root.get(ID)) : cb.desc(root.get(ID)));
    }
    return orders;
  }

  private AuditLog persist(
      User actor,
      boolean system,
      AuditAction action,
      String entityType,
      Long entityId,
      Map<String, ?> oldValue,
      Map<String, ?> newValue) {
    Map<String, Object> sanitizedOld = AuditDiffHelper.sanitize(oldValue);
    Map<String, Object> sanitizedNew = AuditDiffHelper.sanitize(newValue);
    if (system) {
      Map<String, Object> withSystem =
          sanitizedNew == null ? new LinkedHashMap<>() : new LinkedHashMap<>(sanitizedNew);
      withSystem.put(SYSTEM_FLAG_KEY, true);
      sanitizedNew = withSystem;
    }

    AuditLog entry = new AuditLog();
    entry.setActor(actor);
    entry.setAction(action);
    entry.setEntityType(entityType);
    entry.setEntityId(entityId);
    entry.setOldValue(sanitizedOld);
    entry.setNewValue(sanitizedNew);
    entry.setCreatedAt(clock.instant());
    return auditLogRepository.save(entry);
  }

  private AuditLogResponse toResponse(AuditLog entry) {
    return new AuditLogResponse(
        entry.getId(),
        UserRef.from(entry.getActor()),
        entry.getAction(),
        entry.getEntityType(),
        entry.getEntityId(),
        entry.getOldValue(),
        entry.getNewValue(),
        OffsetDateTime.ofInstant(entry.getCreatedAt(), ClockConfig.ISTANBUL_ZONE));
  }
}
