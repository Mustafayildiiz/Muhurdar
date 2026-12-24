package com.muhurdar.service;

/**
 * Published when the requester has cancelled a record.
 *
 * @param openStepId the step whose turn it was; null when none was waiting
 */
public record ChangeCancelledEvent(Long changeId, Long openStepId) {}
