package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.NotificationItem;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Notification;
import com.muhurdar.model.NotificationType;
import com.muhurdar.model.User;
import com.muhurdar.repository.NotificationRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class NotificationServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");
  private static final Long ID = 11L;
  private static final Locale TURKISH = Locale.of("tr");

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final ChangeService changeService = mock(ChangeService.class);
  private final NotificationRepository repository = mock(NotificationRepository.class);
  private final StaticMessageSource messages = new StaticMessageSource();
  private final NotificationService service =
      new NotificationService(
          currentUser, changeService, repository, messages, new MutableClock(NOW));

  private final User user = new User();
  private final Change change = new Change();
  private final Notification notification = new Notification();

  @BeforeEach
  void prepare() {
    user.setId(2L);
    user.setLocale("tr");
    change.setId(7L);
    change.setType(ChangeType.SYSTEM_CHANGE);
    notification.setId(ID);
    notification.setUser(user);
    notification.setChange(change);
    notification.setMessageKey(NotificationType.TURN.messageKey());
    notification.setMessageArgs(List.of("CHG-7"));
    notification.setCreatedAt(NOW);
    messages.addMessage("notification.turn", TURKISH, "Sıra: {0}");
    messages.addMessage("notification.turn", Locale.ENGLISH, "Turn: {0}");
    messages.addMessage("notification.other", TURKISH, "Başka");
    when(currentUser.require()).thenReturn(user);
    when(repository.findByIdAndUserId(ID, 2L)).thenReturn(Optional.of(notification));
  }

  @Test
  void pagesUseTheirLanguageAndTheApiThatOfTheProfile() {
    PageRequest page = PageRequest.of(0, 3);
    when(repository.findByUserIdOrderByCreatedAtDescIdDesc(2L, page))
        .thenReturn(new PageImpl<>(List.of(notification)));
    when(repository.findByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(2L, page))
        .thenReturn(new PageImpl<>(List.of(notification)));

    NotificationItem item = service.items(page, Locale.ENGLISH).content().getFirst();

    assertAll(
        () -> assertEquals("Turn: CHG-7", item.notification().message()),
        () -> assertEquals("CHG-7", item.notification().displayNo()),
        () -> assertEquals(NotificationType.TURN, item.type()),
        () -> assertEquals("Sıra: CHG-7", service.list(true, page).content().getFirst().message()),
        () ->
            assertEquals("Sıra: CHG-7", service.list(false, page).content().getFirst().message()));
  }

  @Test
  void sizeOfAPageIsLimited() {
    notification.setChange(null);
    notification.setMessageKey("notification.other");
    when(repository.findByUserIdOrderByCreatedAtDescIdDesc(2L, PageRequest.of(0, 100)))
        .thenReturn(new PageImpl<>(List.of(notification)));

    NotificationItem item = service.items(PageRequest.of(0, 5000), TURKISH).content().getFirst();

    assertAll(
        () -> assertNull(item.type(), "unknown message"),
        () -> assertNull(item.notification().changeId()),
        () -> assertNull(item.notification().displayNo()));
  }

  @Test
  void readingNamesTheRecordOnlyIfTheUserMaySeeIt() {
    assertEquals(Optional.empty(), service.markRead(ID));
    assertEquals(NOW, notification.getReadAt());

    Instant earlier = NOW.minusSeconds(60);
    notification.setReadAt(earlier);
    when(changeService.isVisible(7L, user)).thenReturn(true);
    assertEquals(Optional.of(7L), service.markRead(ID));
    assertEquals(earlier, notification.getReadAt());

    notification.setChange(null);
    assertEquals(Optional.empty(), service.markRead(ID));
  }

  @Test
  void notificationOfSomebodyElseIsNotFound() {
    BusinessException refused = assertThrows(BusinessException.class, () -> service.markRead(99L));

    assertEquals(ErrorCode.NOT_FOUND, refused.getErrorCode());
  }
}
