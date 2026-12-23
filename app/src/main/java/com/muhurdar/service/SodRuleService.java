package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.SodRuleCreateRequest;
import com.muhurdar.dto.SodRuleResponse;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Permission;
import com.muhurdar.model.Role;
import com.muhurdar.model.SodRule;
import com.muhurdar.repository.PermissionRepository;
import com.muhurdar.repository.SodRuleRepository;
import java.time.Clock;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Pairs of permissions that one user must not hold together (R8). Only ADMIN changes them. */
@Service
public class SodRuleService {

  private static final String ENTITY_TYPE = "SOD_RULE";
  private static final String SECOND_PERMISSION = "permissionBId";

  private final CurrentUser currentUser;
  private final SodRuleRepository sodRuleRepository;
  private final PermissionRepository permissionRepository;
  private final AuditService auditService;
  private final Clock clock;

  public SodRuleService(
      CurrentUser currentUser,
      SodRuleRepository sodRuleRepository,
      PermissionRepository permissionRepository,
      AuditService auditService,
      Clock clock) {
    this.currentUser = currentUser;
    this.sodRuleRepository = sodRuleRepository;
    this.permissionRepository = permissionRepository;
    this.auditService = auditService;
    this.clock = clock;
  }

  /** All rules by the codes of their permissions. */
  @Transactional(readOnly = true)
  public List<SodRuleResponse> list() {
    currentUser.requireAnyRole(Role.ADMIN, Role.SECURITY, Role.AUDITOR);
    return sodRuleRepository.findAllWithPermissions().stream()
        .map(SodRuleResponse::from)
        .sorted(
            Comparator.comparing((SodRuleResponse rule) -> rule.permissionA().code())
                .thenComparing(rule -> rule.permissionB().code()))
        .toList();
  }

  @Transactional
  public SodRuleResponse create(SodRuleCreateRequest request) {
    currentUser.requireAnyRole(Role.ADMIN);
    Permission first = findPermission(request.permissionAId());
    Permission second = findPermission(request.permissionBId());
    if (first.getId().equals(second.getId())) {
      throw new InvalidFieldException(SECOND_PERMISSION, "SAME_PERMISSION");
    }
    if (sodRuleRepository.existsPair(first.getId(), second.getId())) {
      throw duplicate();
    }
    SodRule rule = new SodRule();
    rule.setPermissionA(first);
    rule.setPermissionB(second);
    rule.setDescription(request.description().strip());
    rule.setCreatedAt(clock.instant());
    try {
      sodRuleRepository.saveAndFlush(rule);
    } catch (DataIntegrityViolationException exception) {
      // A parallel request stored the pair after the check above.
      throw duplicate();
    }
    auditService.record(
        AuditAction.SOD_RULE_CREATED, ENTITY_TYPE, rule.getId(), null, snapshot(rule));
    return SodRuleResponse.from(rule);
  }

  /**
   * Deletes a rule.
   *
   * @return the deleted rule
   */
  @Transactional
  public SodRuleResponse delete(Long id) {
    currentUser.requireAnyRole(Role.ADMIN);
    SodRule rule =
        sodRuleRepository
            .findById(id)
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    SodRuleResponse deleted = SodRuleResponse.from(rule);
    sodRuleRepository.delete(rule);
    auditService.record(AuditAction.SOD_RULE_DELETED, ENTITY_TYPE, id, snapshot(rule), null);
    return deleted;
  }

  private Permission findPermission(Long id) {
    return permissionRepository
        .findById(id)
        .orElseThrow(() -> new BusinessException(ErrorCode.PERMISSION_NOT_FOUND));
  }

  private static InvalidFieldException duplicate() {
    return new InvalidFieldException(SECOND_PERMISSION, TargetSystemService.DUPLICATE);
  }

  private static Map<String, Object> snapshot(SodRule rule) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("permissionAId", rule.getPermissionA().getId());
    values.put(SECOND_PERMISSION, rule.getPermissionB().getId());
    values.put("description", rule.getDescription());
    return values;
  }
}
