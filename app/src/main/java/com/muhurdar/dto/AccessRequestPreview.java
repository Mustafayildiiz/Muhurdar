package com.muhurdar.dto;

import java.util.List;

/**
 * What submitting an access request would lead to; for the form.
 *
 * @param chain the steps it would get now; empty when there is no suitable approver
 * @param targetUser who would get the permission
 * @param permission code of the requested permission
 * @param conflicting whether the target user has a permission that excludes the requested one (R8)
 * @param conflictingPermission code of that permission; null when the reader may not know it
 */
public record AccessRequestPreview(
    List<ApprovalStepResponse> chain,
    UserRef targetUser,
    String permission,
    boolean conflicting,
    String conflictingPermission) {}
