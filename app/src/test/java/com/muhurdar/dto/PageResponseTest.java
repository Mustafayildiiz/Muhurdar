package com.muhurdar.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class PageResponseTest {

  @Test
  void mapsSpringPageToContractShape() {
    PageImpl<String> page = new PageImpl<>(List.of("a", "b"), PageRequest.of(1, 2), 5);

    PageResponse<String> response = PageResponse.from(page);

    assertEquals(List.of("a", "b"), response.content());
    assertEquals(1, response.page());
    assertEquals(2, response.size());
    assertEquals(5, response.totalElements());
    assertEquals(3, response.totalPages());
  }

  @Test
  void emptyPageHasZeroTotals() {
    PageResponse<String> response =
        PageResponse.from(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

    assertTrue(response.content().isEmpty());
    assertEquals(0, response.totalElements());
    assertEquals(0, response.totalPages());
  }
}
