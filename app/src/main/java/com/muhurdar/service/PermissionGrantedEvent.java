package com.muhurdar.service;

/** Published when an approved request has given its target user a permission. */
public record PermissionGrantedEvent(Long userPermissionId) {}
