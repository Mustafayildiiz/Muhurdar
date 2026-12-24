package com.muhurdar.web;

import com.muhurdar.dto.NotificationItem;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.service.NotificationService;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Notifications of the current user. */
@Controller
@RequestMapping(NotificationPageController.PATH)
public class NotificationPageController {

  static final String PATH = "/notifications";

  private static final int PAGE_SIZE = 20;
  private static final String REDIRECT = "redirect:";

  private final NotificationService notificationService;

  public NotificationPageController(NotificationService notificationService) {
    this.notificationService = notificationService;
  }

  @GetMapping
  public String list(@RequestParam(defaultValue = "0") int page, Locale locale, Model model) {
    PageResponse<NotificationItem> items =
        notificationService.items(PageRequest.of(Math.max(page, 0), PAGE_SIZE), locale);
    if (items.content().isEmpty() && items.totalElements() > 0) {
      return REDIRECT + PaginationView.urlOf(PATH, items.totalPages() - 1);
    }
    model.addAttribute("rows", items.content().stream().map(NotificationRow::of).toList());
    model.addAttribute("pagination", PaginationView.of(items, PATH));
    return "notifications/list";
  }

  /** Marks a notification as read and opens its record, if the user may see that one. */
  @PostMapping("/{id}/read")
  public String open(@PathVariable Long id) {
    return REDIRECT
        + notificationService.markRead(id).map(changeId -> "/changes/" + changeId).orElse(PATH);
  }
}
