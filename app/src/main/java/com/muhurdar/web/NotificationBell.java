package com.muhurdar.web;

import java.util.List;

/**
 * The bell of the top bar.
 *
 * @param unread number of all unread notifications
 * @param latest the newest notifications, read or not
 */
public record NotificationBell(long unread, List<NotificationRow> latest) {

  static final int LATEST = 3;

  private static final int LARGEST_COUNT = 99;

  public boolean ringing() {
    return unread > 0;
  }

  /** The number as it fits on the bell. */
  public String badge() {
    return unread > LARGEST_COUNT ? LARGEST_COUNT + "+" : String.valueOf(unread);
  }
}
