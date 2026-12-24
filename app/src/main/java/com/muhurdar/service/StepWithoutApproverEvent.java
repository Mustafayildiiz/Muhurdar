package com.muhurdar.service;

/**
 * Published when the approver of an open step was deactivated and nobody else is suitable. The step
 * stays with that approver; nothing assigns it again when somebody suitable appears later.
 */
public record StepWithoutApproverEvent(Long changeId, Long stepId) {}
