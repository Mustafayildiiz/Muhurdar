package com.muhurdar.service;

/**
 * Published when the approver of an open step was deactivated and nobody else is suitable: the step
 * waits until an administrator changes something.
 */
public record StepWithoutApproverEvent(Long changeId, Long stepId) {}
