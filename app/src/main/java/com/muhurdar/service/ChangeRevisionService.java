package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ChangeRevisionResponse;
import com.muhurdar.dto.RevisionDifference;
import com.muhurdar.mapper.ChangeMapper;
import com.muhurdar.repository.ChangeRevisionRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The submitted revisions of a record; whoever sees the record sees them too (docs/04). */
@Service
public class ChangeRevisionService {

  /**
   * The compared fields in the order of the record page. Systems, people and permissions are
   * compared by their unique names, so their ids are left out.
   */
  public static final List<String> FIELDS =
      List.of(
          "title",
          "description",
          "targetSystem",
          "targetUser",
          "permission",
          "plannedAt",
          "validUntil",
          "reason",
          "steps",
          "backoutPlan",
          "checklist",
          "riskLevel",
          "riskFloor");

  private final CurrentUser currentUser;
  private final ChangeService changeService;
  private final ChangeRevisionRepository revisionRepository;
  private final ChangeMapper mapper;

  public ChangeRevisionService(
      CurrentUser currentUser,
      ChangeService changeService,
      ChangeRevisionRepository revisionRepository,
      ChangeMapper mapper) {
    this.currentUser = currentUser;
    this.changeService = changeService;
    this.revisionRepository = revisionRepository;
    this.mapper = mapper;
  }

  /** The submitted revisions, oldest first; a draft that was never submitted has none. */
  @Transactional(readOnly = true)
  public List<ChangeRevisionResponse> list(Long id) {
    changeService.requireVisible(id, currentUser.require());
    return revisionRepository.findByChangeIdOrderByRevisionAsc(id).stream()
        .map(mapper::toResponse)
        .toList();
  }

  /** What differs between two submitted revisions. */
  @Transactional(readOnly = true)
  public List<RevisionDifference> diff(Long id, int from, int to) {
    changeService.requireVisible(id, currentUser.require());
    Map<String, Object> before = snapshotOf(id, from);
    Map<String, Object> after = snapshotOf(id, to);
    return FIELDS.stream()
        .filter(field -> !Objects.equals(before.get(field), after.get(field)))
        .map(field -> new RevisionDifference(field, before.get(field), after.get(field)))
        .toList();
  }

  private Map<String, Object> snapshotOf(Long id, int revision) {
    return revisionRepository
        .findByChangeIdAndRevision(id, revision)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND))
        .getSnapshot();
  }
}
