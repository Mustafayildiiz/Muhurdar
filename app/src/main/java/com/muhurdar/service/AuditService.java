package com.muhurdar.service;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentActorProvider;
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
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
  private static final int MAX_PAGE_SIZE = 100;
  private static final Set<String> SORTABLE_FIELDS = Set.of("id", "createdAt", "action");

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
  public PageResponse<AuditLogResponse> search(
      String entityType,
      Long entityId,
      Long actorId,
      AuditAction action,
      Instant from,
      Instant to,
      Pageable pageable) {
    Set<Role> roles = currentActorProvider.currentRoles();
    if (!roles.contains(Role.SECURITY) && !roles.contains(Role.AUDITOR)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
    int pageSize = clampPageSize(pageable.getPageSize());
    Pageable bounded = PageRequest.of(pageable.getPageNumber(), pageSize, pageable.getSort());

    CriteriaBuilder cb = entityManager.getCriteriaBuilder();

    CriteriaQuery<AuditLog> dataQuery = cb.createQuery(AuditLog.class);
    Root<AuditLog> dataRoot = dataQuery.from(AuditLog.class);
    dataQuery.where(buildPredicates(cb, dataRoot, entityType, entityId, actorId, action, from, to));
    dataQuery.orderBy(buildOrders(cb, dataRoot, bounded.getSort()));
    TypedQuery<AuditLog> typedQuery = entityManager.createQuery(dataQuery);
    typedQuery.setFirstResult((int) bounded.getOffset());
    typedQuery.setMaxResults(bounded.getPageSize());
    List<AuditLogResponse> content =
        typedQuery.getResultList().stream().map(this::toResponse).toList();

    CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
    Root<AuditLog> countRoot = countQuery.from(AuditLog.class);
    countQuery.select(cb.count(countRoot));
    countQuery.where(
        buildPredicates(cb, countRoot, entityType, entityId, actorId, action, from, to));
    long total = entityManager.createQuery(countQuery).getSingleResult();

    Page<AuditLogResponse> page = new PageImpl<>(content, bounded, total);
    return PageResponse.from(page);
  }

  static int clampPageSize(int requestedSize) {
    return Math.min(Math.max(requestedSize, 1), MAX_PAGE_SIZE);
  }

  private static Predicate[] buildPredicates(
      CriteriaBuilder cb,
      Root<AuditLog> root,
      String entityType,
      Long entityId,
      Long actorId,
      AuditAction action,
      Instant from,
      Instant to) {
    List<Predicate> predicates = new ArrayList<>();
    if (StringUtils.hasText(entityType)) {
      predicates.add(cb.equal(root.get("entityType"), entityType));
    }
    if (entityId != null) {
      predicates.add(cb.equal(root.get("entityId"), entityId));
    }
    if (actorId != null) {
      predicates.add(cb.equal(root.get("actor").get("id"), actorId));
    }
    if (action != null) {
      predicates.add(cb.equal(root.get("action"), action));
    }
    if (from != null) {
      predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
    }
    if (to != null) {
      predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
    }
    return predicates.toArray(Predicate[]::new);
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
      orders.add(cb.desc(root.get("createdAt")));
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
