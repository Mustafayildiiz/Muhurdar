package com.muhurdar.web;

import com.muhurdar.dto.PageResponse;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Page links below a list.
 *
 * @param from number of the first shown record, starting at one
 * @param previousUrl null on the first page
 * @param nextUrl null on the last page
 */
public record PaginationView(
    long from, long to, long total, List<PageLink> pages, String previousUrl, String nextUrl) {

  private static final int NEIGHBOURS = 2;

  /** One numbered link; numbers start at one. */
  public record PageLink(int number, String url, boolean current) {}

  /**
   * Builds the links around the shown page.
   *
   * @param listUrl address of the list including its filters
   */
  static PaginationView of(PageResponse<?> page, String listUrl) {
    int current = page.page();
    int last = page.totalPages() - 1;
    long from = (long) current * page.size() + 1;
    return new PaginationView(
        from,
        from + page.content().size() - 1,
        page.totalElements(),
        IntStream.rangeClosed(
                Math.max(0, current - NEIGHBOURS), Math.min(last, current + NEIGHBOURS))
            .mapToObj(index -> new PageLink(index + 1, urlOf(listUrl, index), index == current))
            .toList(),
        current > 0 ? urlOf(listUrl, current - 1) : null,
        current < last ? urlOf(listUrl, current + 1) : null);
  }

  static String urlOf(String listUrl, int page) {
    return UriComponentsBuilder.fromUriString(listUrl)
        .replaceQueryParam("page", page)
        .build(true)
        .toUriString();
  }
}
