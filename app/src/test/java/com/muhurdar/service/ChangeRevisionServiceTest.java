package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ChangeRevisionResponse;
import com.muhurdar.dto.RevisionDifference;
import com.muhurdar.mapper.ChangeMapperImpl;
import com.muhurdar.model.ChangeRevision;
import com.muhurdar.model.User;
import com.muhurdar.repository.ChangeRevisionRepository;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class ChangeRevisionServiceTest {

  private static final Long ID = 7L;

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final ChangeService changeService = mock(ChangeService.class);
  private final ChangeRevisionRepository revisionRepository = mock(ChangeRevisionRepository.class);
  private final ChangeRevisionService service =
      new ChangeRevisionService(
          currentUser, changeService, revisionRepository, new ChangeMapperImpl());

  private final User user = new User();

  @BeforeEach
  void prepare() {
    when(currentUser.require()).thenReturn(user);
  }

  @Test
  void listsTheSubmittedCopies() {
    ChangeRevision first = stored(1, Map.of("title", "Bakım"));
    when(revisionRepository.findByChangeIdOrderByRevisionAsc(ID)).thenReturn(List.of(first));

    assertEquals(
        List.of(
            new ChangeRevisionResponse(
                1, OffsetDateTime.parse("2026-12-23T12:00:00+03:00"), Map.of("title", "Bakım"))),
        service.list(ID));
  }

  @Test
  void differencesComeInTheOrderOfThePageAndWithoutIds() {
    Map<String, Object> before = new HashMap<>();
    before.put("title", "Bakım");
    before.put("plannedAt", null);
    before.put("riskLevel", "LOW");
    before.put("targetSystemId", 10);
    before.put("targetSystem", "CRM");
    before.put("checklist", List.of("Yedek"));
    Map<String, Object> after = new HashMap<>(before);
    after.put("plannedAt", "2026-12-24T23:00+03:00");
    after.put("riskLevel", "HIGH");
    after.put("targetSystemId", 11);
    after.put("targetSystem", "ERP");
    after.put("checklist", List.of("Yedek", "Test"));
    stored(1, before);
    stored(2, after);

    assertEquals(
        List.of(
            new RevisionDifference("targetSystem", "CRM", "ERP"),
            new RevisionDifference("plannedAt", null, "2026-12-24T23:00+03:00"),
            new RevisionDifference("checklist", List.of("Yedek"), List.of("Yedek", "Test")),
            new RevisionDifference("riskLevel", "LOW", "HIGH")),
        service.diff(ID, 1, 2));
    assertEquals(List.of(), service.diff(ID, 2, 2));
  }

  @Test
  void differenceOfAnAccessRequestNamesThePermissionAndThePerson() {
    stored(
        1,
        Map.of(
            "permissionId",
            1,
            "permission",
            "ERP_READ",
            "validUntil",
            "2027-01-20",
            "reason",
            "A",
            "targetUserId",
            5,
            "targetUser",
            "Can Yılmaz"));
    stored(
        2,
        Map.of(
            "permissionId",
            2,
            "permission",
            "ERP_WRITE",
            "validUntil",
            "2027-01-10",
            "reason",
            "B",
            "targetUserId",
            6,
            "targetUser",
            "Ece Kaya"));

    assertEquals(
        List.of("targetUser", "permission", "validUntil", "reason"),
        service.diff(ID, 1, 2).stream().map(RevisionDifference::field).toList());
  }

  @Test
  void unknownRevisionAndInvisibleRecordAreNotFound() {
    stored(1, Map.of());
    assertNotFound(() -> service.diff(ID, 1, 2));
    assertNotFound(() -> service.diff(ID, 0, 1));

    when(changeService.requireVisible(ID, user))
        .thenThrow(new BusinessException(ErrorCode.NOT_FOUND));
    assertNotFound(() -> service.list(ID));
    assertNotFound(() -> service.diff(ID, 1, 1));
  }

  private static void assertNotFound(Executable call) {
    assertEquals(ErrorCode.NOT_FOUND, assertThrows(BusinessException.class, call).getErrorCode());
  }

  private ChangeRevision stored(int number, Map<String, Object> snapshot) {
    ChangeRevision revision = new ChangeRevision();
    revision.setRevision(number);
    revision.setSnapshot(snapshot);
    revision.setSubmittedAt(Instant.parse("2026-12-23T09:00:00Z"));
    when(revisionRepository.findByChangeIdAndRevision(ID, number))
        .thenReturn(Optional.of(revision));
    return revision;
  }
}
