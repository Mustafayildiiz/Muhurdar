package com.muhurdar.dto;

import com.muhurdar.model.ChangeStatus;

/** Number of records with a status. */
public record StatusCount(ChangeStatus status, long records) {}
