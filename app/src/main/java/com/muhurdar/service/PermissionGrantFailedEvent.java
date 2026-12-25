package com.muhurdar.service;

/** Published when the permission of an approved request could not be granted. */
public record PermissionGrantFailedEvent(Long changeId, String permissionCode) {}
