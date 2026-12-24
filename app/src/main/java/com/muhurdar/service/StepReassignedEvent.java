package com.muhurdar.service;

/** Published when an open step went to another approver because the former one was deactivated. */
public record StepReassignedEvent(Long changeId, Long stepId) {}
