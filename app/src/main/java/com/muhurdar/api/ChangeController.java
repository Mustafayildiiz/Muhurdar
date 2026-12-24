package com.muhurdar.api;

import com.muhurdar.dto.AccessRequestRequest;
import com.muhurdar.dto.CancelRequest;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.ChangeFilter;
import com.muhurdar.dto.ChangeRevisionResponse;
import com.muhurdar.dto.ChangeSummary;
import com.muhurdar.dto.DecisionRequest;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.ResultRequest;
import com.muhurdar.dto.RevisionDifference;
import com.muhurdar.dto.RiskRaiseRequest;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.dto.VersionRequest;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.service.AccessRequestService;
import com.muhurdar.service.ChangeDecisionService;
import com.muhurdar.service.ChangeLifecycleService;
import com.muhurdar.service.ChangeRevisionService;
import com.muhurdar.service.ChangeService;
import com.muhurdar.service.ChangeSubmissionService;
import com.muhurdar.service.RiskRaiseService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** Record REST endpoints: list, detail, revisions and every step from the draft to the end. */
@RestController
@RequestMapping(ChangeController.PATH)
public class ChangeController {

  static final String PATH = "/api/changes";

  private final ChangeService changeService;
  private final AccessRequestService accessRequestService;
  private final ChangeSubmissionService submissionService;
  private final ChangeDecisionService decisionService;
  private final RiskRaiseService riskRaiseService;
  private final ChangeLifecycleService lifecycleService;
  private final ChangeRevisionService revisionService;
  private final RecordBodyReader bodyReader;

  public ChangeController(
      ChangeService changeService,
      AccessRequestService accessRequestService,
      ChangeSubmissionService submissionService,
      ChangeDecisionService decisionService,
      RiskRaiseService riskRaiseService,
      ChangeLifecycleService lifecycleService,
      ChangeRevisionService revisionService,
      RecordBodyReader bodyReader) {
    this.changeService = changeService;
    this.accessRequestService = accessRequestService;
    this.submissionService = submissionService;
    this.decisionService = decisionService;
    this.riskRaiseService = riskRaiseService;
    this.lifecycleService = lifecycleService;
    this.revisionService = revisionService;
    this.bodyReader = bodyReader;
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

  /** The body is the one the record was created with, together with its version. */
  @PutMapping("/{id}")
  public ChangeDetail update(
      @PathVariable Long id,
      @io.swagger.v3.oas.annotations.parameters.RequestBody(
              content =
                  @Content(
                      schema =
                          @Schema(oneOf = {SystemChangeRequest.class, AccessRequestRequest.class})))
          @RequestBody
          JsonNode body)
      throws BindException {
    return changeService.typeOf(id) == ChangeType.ACCESS_REQUEST
        ? accessRequestService.update(id, bodyReader.read(body, AccessRequestRequest.class))
        : changeService.updateSystemChange(id, bodyReader.read(body, SystemChangeRequest.class));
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

  @PostMapping("/{id}/cancel")
  public ChangeDetail cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest body) {
    return lifecycleService.cancel(id, body);
  }

  @PostMapping("/{id}/start")
  public ChangeDetail start(@PathVariable Long id, @Valid @RequestBody VersionRequest body) {
    return lifecycleService.start(id, body.version());
  }

  @PostMapping("/{id}/result")
  public ChangeDetail result(@PathVariable Long id, @Valid @RequestBody ResultRequest body) {
    return lifecycleService.recordResult(id, body);
  }

  @PostMapping("/{id}/close")
  public ChangeDetail close(@PathVariable Long id, @Valid @RequestBody VersionRequest body) {
    return lifecycleService.close(id, body.version());
  }

  @GetMapping("/{id}/revisions")
  public List<ChangeRevisionResponse> revisions(@PathVariable Long id) {
    return revisionService.list(id);
  }

  @GetMapping("/{id}/revisions/diff")
  public List<RevisionDifference> diff(
      @PathVariable Long id, @RequestParam int from, @RequestParam int to) {
    return revisionService.diff(id, from, to);
  }
}
