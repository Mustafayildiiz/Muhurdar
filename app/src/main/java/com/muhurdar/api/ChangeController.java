package com.muhurdar.api;

import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.ChangeFilter;
import com.muhurdar.dto.ChangeSummary;
import com.muhurdar.dto.DecisionRequest;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.RiskRaiseRequest;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.dto.VersionRequest;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.service.ChangeDecisionService;
import com.muhurdar.service.ChangeService;
import com.muhurdar.service.ChangeSubmissionService;
import com.muhurdar.service.RiskRaiseService;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Record REST endpoints: list, detail, the draft of a system change and its approval. */
@RestController
@RequestMapping(ChangeController.PATH)
public class ChangeController {

  static final String PATH = "/api/changes";

  private final ChangeService changeService;
  private final ChangeSubmissionService submissionService;
  private final ChangeDecisionService decisionService;
  private final RiskRaiseService riskRaiseService;

  public ChangeController(
      ChangeService changeService,
      ChangeSubmissionService submissionService,
      ChangeDecisionService decisionService,
      RiskRaiseService riskRaiseService) {
    this.changeService = changeService;
    this.submissionService = submissionService;
    this.decisionService = decisionService;
    this.riskRaiseService = riskRaiseService;
  }

  @GetMapping
  public PageResponse<ChangeSummary> list(
      @RequestParam(required = false) ChangeStatus status,
      @RequestParam(required = false) ChangeType type,
      @RequestParam(required = false) RiskLevel riskLevel,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) String q,
      @RequestParam(defaultValue = "false") boolean mine,
      Pageable pageable) {
    return changeService.search(
        new ChangeFilter(status, type, riskLevel, from, to, q, mine), pageable);
  }

  @GetMapping("/{id}")
  public ChangeDetail detail(@PathVariable Long id) {
    return changeService.detail(id);
  }

  @PostMapping
  public ResponseEntity<ChangeDetail> create(@Valid @RequestBody SystemChangeRequest body) {
    ChangeDetail created = changeService.createSystemChange(body);
    return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
  }

  @PutMapping("/{id}")
  public ChangeDetail update(@PathVariable Long id, @Valid @RequestBody SystemChangeRequest body) {
    return changeService.updateSystemChange(id, body);
  }

  @PostMapping("/{id}/submit")
  public ChangeDetail submit(@PathVariable Long id, @Valid @RequestBody VersionRequest body) {
    return submissionService.submit(id, body.version());
  }

  @PostMapping("/{id}/approve")
  public ChangeDetail approve(@PathVariable Long id, @Valid @RequestBody DecisionRequest body) {
    return decisionService.approve(id, body);
  }

  @PostMapping("/{id}/reject")
  public ChangeDetail reject(@PathVariable Long id, @Valid @RequestBody DecisionRequest body) {
    return decisionService.reject(id, body);
  }

  @PostMapping("/{id}/raise-risk")
  public ChangeDetail raiseRisk(@PathVariable Long id, @Valid @RequestBody RiskRaiseRequest body) {
    return riskRaiseService.raise(id, body);
  }
}
