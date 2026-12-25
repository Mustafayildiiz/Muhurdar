package com.muhurdar.support;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Makes requests really overlap: a row that they all need stays locked until every one of them
 * waits for it. Requests that are only started together may still run one after the other.
 */
public final class RowLock {

  private static final Duration TIMEOUT = Duration.ofSeconds(20);

  private RowLock() {}

  /** Results in the order of the requests; fails if they do not all come to wait for the row. */
  public static <T> List<T> overlap(
      JdbcTemplate jdbcTemplate, String table, Long id, List<Callable<T>> requests)
      throws Exception {
    try (ExecutorService executor = Executors.newFixedThreadPool(requests.size());
        Connection holder = Objects.requireNonNull(jdbcTemplate.getDataSource()).getConnection()) {
      List<Future<T>> results = new ArrayList<>();
      holder.setAutoCommit(false);
      try {
        lock(holder, table, id);
        requests.forEach(request -> results.add(executor.submit(request)));
        awaitWaiting(jdbcTemplate, requests.size());
      } finally {
        holder.rollback();
      }
      List<T> values = new ArrayList<>();
      for (Future<T> result : results) {
        values.add(result.get());
      }
      return values;
    }
  }

  private static void lock(Connection connection, String table, Long id) throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement("SELECT id FROM " + table + " WHERE id = ? FOR UPDATE")) {
      statement.setLong(1, id);
      if (!statement.executeQuery().next()) {
        throw new IllegalArgumentException("No row " + id + " in " + table);
      }
    }
  }

  private static void awaitWaiting(JdbcTemplate jdbcTemplate, int expected)
      throws InterruptedException {
    Instant deadline = Instant.now().plus(TIMEOUT);
    while (waiting(jdbcTemplate) < expected) {
      if (Instant.now().isAfter(deadline)) {
        throw new AssertionError("Only " + waiting(jdbcTemplate) + " requests wait for the row");
      }
      Thread.sleep(20);
    }
  }

  private static int waiting(JdbcTemplate jdbcTemplate) {
    Integer sessions =
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM pg_stat_activity"
                + " WHERE datname = current_database() AND wait_event_type = 'Lock'",
            Integer.class);
    return sessions == null ? 0 : sessions;
  }
}
