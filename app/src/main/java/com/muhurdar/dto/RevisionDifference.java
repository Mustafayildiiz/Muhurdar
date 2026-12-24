package com.muhurdar.dto;

/**
 * A field that differs between two submitted revisions (docs/11-api-contract.md).
 *
 * @param before value in the first revision as in its snapshot; null when it was empty
 * @param after value in the second revision, likewise
 */
public record RevisionDifference(String field, Object before, Object after) {}
