package com.muhurdar.service;

/**
 * Published inside the transaction that deactivates a user, so that open approval steps can be
 * reassigned together with it.
 */
public record UserDeactivatedEvent(Long userId) {}
