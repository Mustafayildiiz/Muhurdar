package com.muhurdar.api;

import com.muhurdar.dto.AuditFilter;
import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.model.AuditAction;
import com.muhurdar.service.AuditService;
import java.time.OffsetDateTime;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only audit log REST endpoint accessible to SECURITY and AUDITOR roles. */
@RestController
@RequestMapping("/api/audit")
public class AuditController {

  private final AuditService auditService;

  public AuditController(AuditService auditService) {
    this.auditService = auditService;
  }

  @GetMapping
  public PageResponse<AuditLogResponse> list(
      @RequestParam(required = false) String entityType,
      @RequestParam(required = false) Long entityId,
      @RequestParam(required = false) Long actorId,
      @RequestParam(required = false) AuditAction action,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          OffsetDateTime from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          OffsetDateTime to,
      @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
          Pageable pageable) {
    return auditService.search(
        new AuditFilter(
            entityType,
            entityId,
            null,
            actorId,
            action,
            from == null ? null : from.toInstant(),
            to == null ? null : to.toInstant()),
        pageable);
  }
}
