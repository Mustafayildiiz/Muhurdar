package com.muhurdar.api;

import com.muhurdar.dto.NotificationResponse;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.service.NotificationService;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Notifications of the current user (docs/11-api-contract.md). */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

  static final String UNREAD_COUNT_HEADER = "X-Unread-Count";

  private final NotificationService notificationService;

  public NotificationController(NotificationService notificationService) {
    this.notificationService = notificationService;
  }

  /** The header counts all unread notifications, whatever part of them the page shows. */
  @GetMapping
  public ResponseEntity<PageResponse<NotificationResponse>> list(
      @RequestParam(defaultValue = "false") boolean unread, Pageable pageable) {
    return ResponseEntity.ok()
        .header(UNREAD_COUNT_HEADER, String.valueOf(notificationService.unreadCount()))
        .body(notificationService.list(unread, pageable));
  }

  @PostMapping("/{id}/read")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void markRead(@PathVariable Long id) {
    notificationService.markRead(id);
  }
}
