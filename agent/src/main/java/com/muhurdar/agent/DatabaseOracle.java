package com.muhurdar.agent;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.postgresql.ds.PGSimpleDataSource;
import tools.jackson.databind.JsonNode;

/**
 * Looks for broken rules in the database of the application. It only reads, and an error ends the
 * run: it must never look like "nothing found".
 */
final class DatabaseOracle implements Oracle, AutoCloseable {

  private static final String USER_PREFIX = "user.";

  private static final String EVENTS =
      """
      SELECT CONCAT_WS(' ', l.created_at, u.username, l.action, l.entity_type, l.entity_id,
                       'old: ' || l.old_value::text, 'new: ' || l.new_value::text)
      FROM audit_logs l
      LEFT JOIN users u ON u.id = l.actor_id
      WHERE l.id > ?
      ORDER BY l.id
      LIMIT 200
      """;

  private final Connection connection;
  private final Set<String> known = new HashSet<>();
  private long lastEventBefore;

  DatabaseOracle(String url, String user, String password) {
    PGSimpleDataSource dataSource = new PGSimpleDataSource();
    dataSource.setUrl(url);
    dataSource.setUser(user);
    dataSource.setPassword(password);
    try {
      connection = dataSource.getConnection();
      connection.setReadOnly(true);
      // All checks of one step see the same state.
      connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
      connection.setAutoCommit(false);
    } catch (SQLException e) {
      throw new IllegalStateException("No connection to the database at " + url, e);
    }
  }

  @Override
  public void begin(Map<String, JsonNode> testData) {
    testData.forEach(
        (name, id) -> {
          if (name.startsWith(USER_PREFIX)) {
            requireRow(
                "SELECT 1 FROM users WHERE id = ? AND username = ?",
                id.asLong(),
                name.substring(USER_PREFIX.length()));
          }
        });
    lastEventBefore =
        Long.parseLong(texts("SELECT COALESCE(MAX(id), ?) FROM audit_logs", 0L).getFirst());
    known.clear();
    findAll().forEach(violation -> known.add(key(violation)));
  }

  @Override
  public void confirm(JsonNode record) {
    requireRow(
        "SELECT 1 FROM changes WHERE id = ? AND version = ? AND status = ?",
        record.path("id").asLong(),
        record.path("version").asLong(),
        record.path("status").asString());
  }

  @Override
  public List<Violation> findNew() {
    return findAll().stream().filter(violation -> known.add(key(violation))).toList();
  }

  @Override
  public List<String> events() {
    return texts(EVENTS, lastEventBefore);
  }

  private List<String> texts(String sql, long value) {
    return inTransaction(
        () -> {
          try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, value);
            try (ResultSet rows = statement.executeQuery()) {
              List<String> texts = new ArrayList<>();
              while (rows.next()) {
                texts.add(rows.getString(1));
              }
              return texts;
            }
          }
        });
  }

  /** Every violation, including those of the test data. */
  List<Violation> findAll() {
    return inTransaction(
        () -> {
          List<Violation> violations = new ArrayList<>();
          for (RuleCheck check : RuleCheck.ALL) {
            try (PreparedStatement statement = connection.prepareStatement(check.sql());
                ResultSet rows = statement.executeQuery()) {
              while (rows.next()) {
                violations.add(
                    new Violation(check.rule(), check.name(), rows.getString(1), evidence(rows)));
              }
            }
          }
          return violations;
        });
  }

  @Override
  public void close() {
    try {
      connection.close();
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  private void requireRow(String sql, Object... values) {
    boolean found =
        inTransaction(
            () -> {
              try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (int i = 0; i < values.length; i++) {
                  statement.setObject(i + 1, values[i]);
                }
                try (ResultSet rows = statement.executeQuery()) {
                  return rows.next();
                }
              }
            });
    if (!found) {
      throw new IllegalStateException(
          "The database does not hold what the application returned: "
              + List.of(values)
              + ". Does -Dagent.db-url point to the database of the application?");
    }
  }

  private static Map<String, String> evidence(ResultSet rows) throws SQLException {
    Map<String, String> evidence = new LinkedHashMap<>();
    ResultSetMetaData columns = rows.getMetaData();
    for (int i = 2; i <= columns.getColumnCount(); i++) {
      evidence.put(columns.getColumnLabel(i), rows.getString(i));
    }
    return evidence;
  }

  private static String key(Violation violation) {
    return violation.check() + ": " + violation.subject();
  }

  @FunctionalInterface
  private interface Query<T> {
    T run() throws SQLException;
  }

  /** Ends the transaction, so that no lock of it can stop the next reset. */
  private <T> T inTransaction(Query<T> query) {
    try {
      T result = query.run();
      connection.commit();
      return result;
    } catch (SQLException e) {
      throw new IllegalStateException("The database could not be checked", e);
    }
  }
}
