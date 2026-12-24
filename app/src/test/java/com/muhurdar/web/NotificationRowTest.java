package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.dto.NotificationItem;
import com.muhurdar.model.NotificationType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class NotificationRowTest {

  @Test
  void everyTypeHasAnExistingIcon() {
    for (NotificationType type : NotificationType.values()) {
      String icon = NotificationRow.of(new NotificationItem(null, type)).icon();
      assertTrue(Files.exists(Path.of("src/main/resources/static/img/icons", icon + ".svg")), icon);
    }
    assertEquals("bell", NotificationRow.of(new NotificationItem(null, null)).icon());
  }

  @Test
  void largeCountsFitOnTheBell() {
    assertEquals("99", new NotificationBell(99, List.of()).badge());
    assertEquals("99+", new NotificationBell(100, List.of()).badge());
  }
}
