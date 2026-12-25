package com.muhurdar.repository;

import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Delegation;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.SystemChangeDetail;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.Instant;
import java.util.Collection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.jpa.domain.Specification;

/** Visibility rule and filters of the change records. */
public final class ChangeSpecifications {

  /** Nineteen digits would no longer fit into a record id. */
  private static final Pattern RECORD_NUMBER =
      Pattern.compile("(?:([A-Z]{3})-)?(\\d{1,18})", Pattern.CASE_INSENSITIVE);

  private static final String ID = "id";
  private static final String CHANGE_ID = "changeId";

  private ChangeSpecifications() {}

  /**
   * Records the user is involved in (docs/06, footnote 4): as requester or target user, as the
   * manager of one of them, as an approver of the chain or the present delegate of one, or as owner
   * of the system. Subqueries instead of joins keep a record from appearing twice.
   */
  public static Specification<Change> involving(Long userId, Instant now) {
    return (root, query, cb) ->
        cb.or(
            cb.equal(root.get("requester").get(ID), userId),
            cb.equal(root.get("requester").get("manager").get(ID), userId),
            cb.exists(ownSystemChange(root, query, cb, userId)),
            cb.exists(relatedAccessRequest(root, query, cb, userId)),
            cb.exists(approvalOf(root, query, cb, userId, now)));
  }

  public static Specification<Change> hasId(Long id) {
    return (root, query, cb) -> cb.equal(root.get(ID), id);
  }

  public static Specification<Change> requestedBy(Long userId) {
    return (root, query, cb) -> cb.equal(root.get("requester").get(ID), userId);
  }

  public static Specification<Change> hasStatus(ChangeStatus status) {
    return (root, query, cb) -> cb.equal(root.get("status"), status);
  }

  public static Specification<Change> hasAnyId(Collection<Long> ids) {
    return (root, query, cb) -> root.get(ID).in(ids);
  }

  /** Neither closed nor cancelled. */
  public static Specification<Change> isOpen() {
    return (root, query, cb) ->
        cb.not(root.get("status").in(ChangeStatus.CLOSED, ChangeStatus.CANCELLED));
  }

  public static Specification<Change> hasType(ChangeType type) {
    return (root, query, cb) -> cb.equal(root.get("type"), type);
  }

  public static Specification<Change> hasRiskLevel(RiskLevel riskLevel) {
    return (root, query, cb) -> cb.equal(root.get("riskLevel"), riskLevel);
  }

  public static Specification<Change> createdFrom(Instant start) {
    return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), start);
  }

  public static Specification<Change> createdBefore(Instant end) {
    return (root, query, cb) -> cb.lessThan(root.get("createdAt"), end);
  }

  /** Finds the text in the title, or the record by its number: "CHG-12", "chg-12" or "12". */
  public static Specification<Change> matches(String text) {
    return hasNumber(text).or(titleContains(text));
  }

  /** The record with the number "CHG-12", "chg-12" or "12"; nothing for any other text. */
  public static Specification<Change> hasNumber(String text) {
    Matcher number = RECORD_NUMBER.matcher(text);
    if (!number.matches()) {
      return none();
    }
    Specification<Change> byNumber = hasId(Long.valueOf(number.group(2)));
    if (number.group(1) == null) {
      return byNumber;
    }
    return ChangeType.ofPrefix(number.group(1))
        .map(ChangeSpecifications::hasType)
        .map(byNumber::and)
        .orElseGet(ChangeSpecifications::none);
  }

  public static Specification<Change> none() {
    return (root, query, cb) -> cb.disjunction();
  }

  private static Specification<Change> titleContains(String text) {
    return (root, query, cb) -> TextSearch.contains(cb, root.get("title"), text);
  }

  private static Subquery<Long> ownSystemChange(
      Root<Change> change, CriteriaQuery<?> query, CriteriaBuilder cb, Long userId) {
    Subquery<Long> details = query.subquery(Long.class);
    Root<SystemChangeDetail> detail = details.from(SystemChangeDetail.class);
    return details
        .select(detail.get(CHANGE_ID))
        .where(
            cb.equal(detail.get(CHANGE_ID), change.get(ID)),
            cb.equal(detail.get("targetSystem").get("owner").get(ID), userId));
  }

  private static Subquery<Long> relatedAccessRequest(
      Root<Change> change, CriteriaQuery<?> query, CriteriaBuilder cb, Long userId) {
    Subquery<Long> details = query.subquery(Long.class);
    Root<AccessRequestDetail> detail = details.from(AccessRequestDetail.class);
    return details
        .select(detail.get(CHANGE_ID))
        .where(
            cb.equal(detail.get(CHANGE_ID), change.get(ID)),
            cb.or(
                cb.equal(detail.get("targetUser").get(ID), userId),
                cb.equal(detail.get("targetUser").get("manager").get(ID), userId),
                cb.equal(detail.get("permission").get("system").get("owner").get(ID), userId)));
  }

  private static Subquery<Long> approvalOf(
      Root<Change> change, CriteriaQuery<?> query, CriteriaBuilder cb, Long userId, Instant now) {
    Subquery<Long> steps = query.subquery(Long.class);
    Root<ApprovalStep> step = steps.from(ApprovalStep.class);
    Path<Long> approverId = step.get("approver").get(ID);
    Subquery<Long> delegations = steps.subquery(Long.class);
    Root<Delegation> delegation = delegations.from(Delegation.class);
    Predicate delegated =
        cb.exists(
            delegations
                .select(delegation.get(ID))
                .where(
                    cb.equal(delegation.get("toUser").get(ID), userId),
                    cb.equal(delegation.get("fromUser").get(ID), approverId),
                    cb.equal(delegation.get("role"), step.get("requiredRole")),
                    cb.lessThanOrEqualTo(delegation.get("startsAt"), now),
                    cb.greaterThan(delegation.get("endsAt"), now)));
    return steps
        .select(step.get(ID))
        .where(
            cb.equal(step.get("change").get(ID), change.get(ID)),
            cb.or(cb.equal(approverId, userId), delegated));
  }
}
