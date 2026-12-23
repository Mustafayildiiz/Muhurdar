package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.muhurdar.dto.PageResponse;
import com.muhurdar.model.Role;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class PaginationViewTest {

  @Test
  void singlePageHasNoNeighbours() {
    PaginationView view = PaginationView.of(page(0, 11, 11, 1), "/admin/users");

    assertEquals(1, view.from());
    assertEquals(11, view.to());
    assertEquals(
        List.of(new PaginationView.PageLink(1, "/admin/users?page=0", true)), view.pages());
    assertNull(view.previousUrl());
    assertNull(view.nextUrl());
  }

  @Test
  void linksKeepTheFiltersAndShowTheNearestPages() {
    String url = new UserListFilter("ş&a {b}+%", Role.SECURITY, false).listUrl();
    assertEquals("/admin/users?q=%C5%9F%26a%20%7Bb%7D%2B%25&role=SECURITY&active=false", url);

    PaginationView view = PaginationView.of(page(4, 20, 200, 10), url);

    assertEquals(81, view.from());
    assertEquals(100, view.to());
    assertEquals(
        List.of(3, 4, 5, 6, 7),
        view.pages().stream().map(PaginationView.PageLink::number).toList());
    assertEquals(url + "&page=3", view.previousUrl());
    assertEquals(url + "&page=5", view.nextUrl());
  }

  @Test
  void lastPageEndsWithTheLastRecord() {
    PaginationView view = PaginationView.of(page(2, 5, 45, 3), "/admin/users");

    assertEquals(41, view.from());
    assertEquals(45, view.to());
    assertNull(view.nextUrl());
  }

  @Test
  void emptyFiltersLeaveThePlainAddress() {
    assertEquals("/admin/users", new UserListFilter(" ", null, null).listUrl());
  }

  private static PageResponse<Integer> page(int number, int records, long total, int pages) {
    return new PageResponse<>(Collections.nCopies(records, 0), number, 20, total, pages);
  }
}
