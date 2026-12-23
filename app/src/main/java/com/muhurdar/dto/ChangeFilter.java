package com.muhurdar.dto;

import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import java.time.LocalDate;

/**
 * Filters of the record list; every value may be missing.
 *
 * @param from first creation day
 * @param to last creation day, included
 * @param q record number or a part of the title
 * @param mine only records the user requested
 */
public record ChangeFilter(
    ChangeStatus status,
    ChangeType type,
    RiskLevel riskLevel,
    LocalDate from,
    LocalDate to,
    String q,
    boolean mine) {}
