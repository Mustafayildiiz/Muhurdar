package com.muhurdar.api;

import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.PendingApproval;
import com.muhurdar.service.ChangeDecisionService;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Approval inbox REST endpoint; the decisions belong to {@link ChangeController}. */
@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {

  private final ChangeDecisionService decisionService;

  public ApprovalController(ChangeDecisionService decisionService) {
    this.decisionService = decisionService;
  }

  @GetMapping("/pending")
  public PageResponse<PendingApproval> pending(Pageable pageable) {
    return decisionService.pending(pageable);
  }
}
