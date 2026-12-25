package com.muhurdar.web;

import com.muhurdar.dto.AuditFilter;
import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.model.AuditAction;
import com.muhurdar.service.AuditService;
import com.muhurdar.service.ChangeService;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** The audit log for SECURITY and AUDITOR; it can only be read (R7). */
@Controller
@RequestMapping(AuditPageController.PATH)
public class AuditPageController {

  static final String PATH = "/audit";

  private static final int PAGE_SIZE = 20;
  private static final Sort LATEST = Sort.by(Sort.Direction.DESC, "createdAt");
  private static final List<ActionOption> ACTION_OPTIONS =
      Arrays.stream(AuditAction.values())
          .map(action -> new ActionOption(action, AuditRow.messageKeyOf(action)))
          .toList();

  /** An action to filter by, with its value and the key of its name. */
  public record ActionOption(AuditAction value, String messageKey) {}

  private final AuditService auditService;
  private final ChangeService changeService;

  public AuditPageController(AuditService auditService, ChangeService changeService) {
    this.auditService = auditService;
    this.changeService = changeService;
  }

  @GetMapping
  public String list(
      @ModelAttribute("filter") AuditListFilter filter,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    PageResponse<AuditLogResponse> events = search(filter, pageOf(page));
    if (events.content().isEmpty() && events.totalElements() > 0) {
      return "redirect:" + PaginationView.urlOf(filter.listUrl(), events.totalPages() - 1);
    }
    Map<Long, String> numbers =
        changeService.displayNumbers(AuditRow.changeIdsOf(events.content()));
    model.addAttribute("filtered", filter.isSet());
    model.addAttribute(
        "events", events.content().stream().map(e -> AuditDetail.of(e, numbers)).toList());
    model.addAttribute("pagination", PaginationView.of(events, filter.listUrl()));
    model.addAttribute("users", auditService.actors());
    model.addAttribute("actionOptions", ACTION_OPTIONS);
    return "audit/list";
  }

  static PageRequest pageOf(int page) {
    return PageRequest.of(Math.max(page, 0), PAGE_SIZE, LATEST);
  }

  private PageResponse<AuditLogResponse> search(AuditListFilter filter, PageRequest page) {
    AuditFilter search = filter.toFilter(null);
    if (filter.record() != null) {
      Optional<Long> change = changeService.findIdByNumber(filter.record());
      if (change.isEmpty()) {
        // Without such a record there is nothing to find, instead of everything.
        return PageResponse.from(Page.empty(page));
      }
      search = filter.toFilter(change.get());
    }
    return auditService.search(search, page);
  }
}
