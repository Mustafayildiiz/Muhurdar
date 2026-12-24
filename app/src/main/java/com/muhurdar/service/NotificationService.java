package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.NotificationItem;
import com.muhurdar.dto.NotificationResponse;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.model.Change;
import com.muhurdar.model.Notification;
import com.muhurdar.model.NotificationType;
import com.muhurdar.model.User;
import com.muhurdar.repository.NotificationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.context.MessageSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The notifications of the current user; nobody can see or change those of somebody else. */
@Service
public class NotificationService {

  private static final int MAX_PAGE_SIZE = 100;

  private final CurrentUser currentUser;
  private final ChangeService changeService;
  private final NotificationRepository notificationRepository;
  private final MessageSource messageSource;
  private final Clock clock;

  public NotificationService(
      CurrentUser currentUser,
      ChangeService changeService,
      NotificationRepository notificationRepository,
      MessageSource messageSource,
      Clock clock) {
    this.currentUser = currentUser;
    this.changeService = changeService;
    this.notificationRepository = notificationRepository;
    this.messageSource = messageSource;
    this.clock = clock;
  }

  /** The newest notifications first, in the language of the user's profile. */
  @Transactional(readOnly = true)
  public PageResponse<NotificationResponse> list(boolean unreadOnly, Pageable pageable) {
    User user = currentUser.require();
    Locale locale = Locale.of(user.getLocale());
    return PageResponse.from(
        find(user, unreadOnly, pageable)
            .map(notification -> toItem(notification, locale).notification()));
  }

  /**
   * The newest notifications first.
   *
   * @param locale language of the page; users of the demo choose one without changing their profile
   */
  @Transactional(readOnly = true)
  public PageResponse<NotificationItem> items(Pageable pageable, Locale locale) {
    return PageResponse.from(
        find(currentUser.require(), false, pageable)
            .map(notification -> toItem(notification, locale)));
  }

  @Transactional(readOnly = true)
  public long unreadCount() {
    return notificationRepository.countByUserIdAndReadAtIsNull(currentUser.require().getId());
  }

  /**
   * Marks a notification as read; one that already is keeps its time.
   *
   * @return the record it is about, unless the user may not see that one (any more)
   */
  @Transactional
  public Optional<Long> markRead(Long id) {
    User user = currentUser.require();
    Notification notification =
        notificationRepository
            .findByIdAndUserId(id, user.getId())
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (notification.getReadAt() == null) {
      notification.setReadAt(clock.instant());
    }
    return Optional.ofNullable(notification.getChange())
        .map(Change::getId)
        .filter(changeId -> changeService.isVisible(changeId, user));
  }

  private Page<Notification> find(User user, boolean unreadOnly, Pageable pageable) {
    int size = Math.clamp(pageable.getPageSize(), 1, MAX_PAGE_SIZE);
    // A query offset is an int; pages that far out are empty anyway.
    int number = Math.min(pageable.getPageNumber(), Integer.MAX_VALUE / size);
    PageRequest page = PageRequest.of(number, size);
    return unreadOnly
        ? notificationRepository.findByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(
            user.getId(), page)
        : notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(user.getId(), page);
  }

  private NotificationItem toItem(Notification notification, Locale locale) {
    Change change = notification.getChange();
    List<String> arguments = notification.getMessageArgs();
    return new NotificationItem(
        new NotificationResponse(
            notification.getId(),
            change == null ? null : change.getId(),
            change == null ? null : change.getType().displayNo(change.getId()),
            messageSource.getMessage(notification.getMessageKey(), arguments.toArray(), locale),
            toIstanbulTime(notification.getCreatedAt()),
            toIstanbulTime(notification.getReadAt())),
        NotificationType.ofMessageKey(notification.getMessageKey()).orElse(null));
  }

  private static OffsetDateTime toIstanbulTime(Instant instant) {
    return instant == null ? null : OffsetDateTime.ofInstant(instant, ISTANBUL_ZONE);
  }
}
