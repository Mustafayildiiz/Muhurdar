package com.muhurdar.dto;

import com.muhurdar.model.RiskLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Body of {@code POST} and {@code PUT /api/changes} for a system change (docs/11-api-contract.md).
 *
 * @param steps may be missing in a draft, like the backout plan and the checklist
 * @param version the version the edit is based on; ignored for a new record
 */
public record SystemChangeRequest(
    @NotBlank @Size(max = TITLE_LENGTH) @Pattern(regexp = "\\P{Cntrl}*") String title,
    @NotBlank @Size(max = TEXT_LENGTH) @Pattern(regexp = STORABLE) String description,
    @NotNull Long targetSystemId,
    @Size(max = TEXT_LENGTH) @Pattern(regexp = STORABLE) String steps,
    @Size(max = TEXT_LENGTH) @Pattern(regexp = STORABLE) String backoutPlan,
    @Size(max = CHECKLIST_LENGTH)
        List<@NotBlank @Size(max = CHECKLIST_ITEM_LENGTH) @Pattern(regexp = "\\P{Cntrl}*") String>
            checklist,
    OffsetDateTime plannedAt,
    @NotNull RiskLevel riskLevel,
    Long version) {

  public static final int TITLE_LENGTH = 150;
  public static final int TEXT_LENGTH = 4000;
  public static final int CHECKLIST_LENGTH = 50;
  public static final int CHECKLIST_ITEM_LENGTH = 200;

  /** PostgreSQL texts cannot hold the NUL character. */
  private static final String STORABLE = "[^\\x00]*";

  public SystemChangeRequest {
    checklist = checklist == null ? List.of() : checklist;
  }
}
