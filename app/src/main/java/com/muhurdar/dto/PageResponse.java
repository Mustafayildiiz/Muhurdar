package com.muhurdar.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/** Common page envelope returned by list endpoints (docs/11-api-contract.md). */
public record PageResponse<T>(
    List<T> content, int page, int size, long totalElements, int totalPages) {

  public static <T> PageResponse<T> from(Page<T> page) {
    return new PageResponse<>(
        page.getContent(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }
}
