package com.muhurdar.dto;

import java.util.List;

/** The part of a record that only a system change has (docs/11-api-contract.md). */
public record SystemChangeResponse(
    SystemRef targetSystem, String steps, String backoutPlan, List<String> checklist) {}
