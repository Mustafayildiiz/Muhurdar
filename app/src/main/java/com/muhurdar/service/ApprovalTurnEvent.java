package com.muhurdar.service;

/** Published when a submission or an approval makes a step the one that has to be decided next. */
public record ApprovalTurnEvent(Long changeId, Long stepId) {}
