package com.muhurdar.service;

/** Published when somebody has revoked a permission before its end. */
public record PermissionRevokedEvent(Long userPermissionId) {}
