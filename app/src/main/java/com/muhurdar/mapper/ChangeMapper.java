package com.muhurdar.mapper;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.dto.AccessRequestResponse;
import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeAction;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.ChangeRevisionResponse;
import com.muhurdar.dto.ChangeSummary;
import com.muhurdar.dto.PermissionRef;
import com.muhurdar.dto.SystemChangeResponse;
import com.muhurdar.dto.SystemRef;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeRevision;
import com.muhurdar.model.Permission;
import com.muhurdar.model.SystemChangeDetail;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

/** Turns the entities of a record into the types of the API contract. */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ChangeMapper {

  String DISPLAY_NO = "java(change.getType().displayNo(change.getId()))";

  @Mapping(target = "displayNo", expression = DISPLAY_NO)
  ChangeSummary toSummary(Change change);

  @Mapping(target = "displayNo", expression = DISPLAY_NO)
  @Mapping(target = "id", source = "change.id")
  @Mapping(target = "systemChange", source = "systemChange")
  @Mapping(target = "accessRequest", source = "accessRequest")
  @Mapping(target = "approvalSteps", source = "approvalSteps")
  @Mapping(target = "allowedActions", source = "allowedActions")
  @Mapping(target = "planWarnings", source = "planWarnings")
  ChangeDetail toDetail(
      Change change,
      SystemChangeDetail systemChange,
      AccessRequestDetail accessRequest,
      List<ApprovalStep> approvalSteps,
      boolean plannedAtPassed,
      List<ChangeAction> allowedActions,
      List<String> planWarnings);

  ApprovalStepResponse toResponse(ApprovalStep step);

  ChangeRevisionResponse toResponse(ChangeRevision revision);

  SystemChangeResponse toResponse(SystemChangeDetail detail);

  @Mapping(target = "userPermissionId", source = "userPermission.id")
  AccessRequestResponse toResponse(AccessRequestDetail detail);

  SystemRef toRef(TargetSystem system);

  PermissionRef toRef(Permission permission);

  UserRef toRef(User user);

  default OffsetDateTime toIstanbulTime(Instant instant) {
    return instant == null ? null : OffsetDateTime.ofInstant(instant, ClockConfig.ISTANBUL_ZONE);
  }
}
