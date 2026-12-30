package com.muhurdar.service;

import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Permission;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.DelegationRepository;
import com.muhurdar.repository.SodRuleRepository;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

/**
 * Five deliberate faults that show whether the test agent finds real ones (docs/09, "Ajan
 * karnesi"). They replace components of the application only in the profile {@code faultlab} and
 * never in {@code prod}, whatever else is active.
 */
@Configuration(proxyBeanMethods = false)
@Profile("faultlab & !prod")
class FaultLab {

  @Bean
  @Primary
  DecisionPolicy faultyDecisionPolicy(
      DelegationResolver delegationResolver,
      AccessRequestDetailRepository accessRequestRepository) {
    return new FaultyDecisionPolicy(delegationResolver, accessRequestRepository);
  }

  @Bean
  @Primary
  ChangeTransitions faultyChangeTransitions(
      ChangeRepository changeRepository,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher) {
    return new FaultyChangeTransitions(changeRepository, auditService, eventPublisher);
  }

  @Bean
  @Primary
  DelegationResolver faultyDelegationResolver(
      DelegationRepository delegationRepository, Clock clock) {
    return new FaultyDelegationResolver(delegationRepository, clock);
  }

  /**
   * R8: the grant relies on the check at the submission. Of two requests that are open at the same
   * time, neither sees the permission of the other then, so both are granted.
   */
  @Bean
  @Primary
  PermissionGranter faultyPermissionGranter(
      AccessRequestDetailRepository accessRequestRepository,
      UserRepository userRepository,
      UserPermissionRepository userPermissionRepository,
      SodRuleRepository sodRuleRepository,
      AccessDurationPolicy durationPolicy,
      ChangeTransitions transitions,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher,
      MessageSource messageSource) {
    SodPolicy blind =
        new SodPolicy(sodRuleRepository, userPermissionRepository) {
          @Override
          Optional<Permission> conflictOf(User user, Permission requested, Instant now) {
            return Optional.empty();
          }
        };
    return new PermissionGranter(
        accessRequestRepository,
        userRepository,
        userPermissionRepository,
        durationPolicy,
        blind,
        transitions,
        auditService,
        eventPublisher,
        messageSource);
  }

  /** R1: a delegate may decide on an own record. R2: a later approver need not wait. */
  private static final class FaultyDecisionPolicy extends DecisionPolicy {

    FaultyDecisionPolicy(
        DelegationResolver delegationResolver,
        AccessRequestDetailRepository accessRequestRepository) {
      super(delegationResolver, accessRequestRepository);
    }

    @Override
    Turn turnOf(Change change, List<ApprovalStep> steps, User user) {
      Turn turn = super.turnOf(change, steps, user);
      if (turn.isAllowed()) {
        return turn;
      }
      List<ApprovalStep> chain =
          steps.stream().filter(step -> step.getRevision() == change.getRevision()).toList();
      Stream<ApprovalStep> open =
          chain.stream().filter(step -> step.getDecision() == Decision.PENDING);
      Stream<ApprovalStep> wronglyOpen =
          switch (turn.objection()) {
            // Only R1 is broken: nobody gets to decide twice (R9).
            case SELF_APPROVAL_FORBIDDEN -> hasActed(chain, user) ? Stream.empty() : open.limit(1);
            case NOT_YOUR_TURN -> open.skip(1);
            default -> Stream.empty();
          };
      return wronglyOpen
          .filter(step -> answersFor(step, user))
          .findFirst()
          .map(step -> new Turn(step, !step.getApprover().getId().equals(user.getId()), null))
          .orElse(turn);
    }
  }

  /** R4: whoever edits an approved record keeps its approvals. */
  private static final class FaultyChangeTransitions extends ChangeTransitions {

    FaultyChangeTransitions(
        ChangeRepository changeRepository,
        AuditService auditService,
        ApplicationEventPublisher eventPublisher) {
      super(changeRepository, auditService, eventPublisher);
    }

    @Override
    void returnToDraft(
        Change change,
        List<ApprovalStep> open,
        ChangeReturnedToDraftEvent.Reason reason,
        Instant now) {
      if (reason == ChangeReturnedToDraftEvent.Reason.EDITED_AFTER_APPROVAL) {
        store(change, now);
      } else {
        super.returnToDraft(change, open, reason, now);
      }
    }
  }

  /** R10: a delegate may still decide after the delegation has ended. */
  private static final class FaultyDelegationResolver extends DelegationResolver {

    FaultyDelegationResolver(DelegationRepository delegationRepository, Clock clock) {
      super(delegationRepository, clock);
    }

    @Override
    boolean isDelegate(User user, User approver, Role role) {
      return super.isDelegate(user, approver, role) || wasDelegate(user, approver, role);
    }
  }
}
