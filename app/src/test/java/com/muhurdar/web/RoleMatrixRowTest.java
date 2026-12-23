package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.model.Role;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;

/** The role matrix on the page says the same as the documented one. */
class RoleMatrixRowTest {

  private static final Path DOCUMENT =
      Path.of("../docs/06-authentication-authorization.md").normalize();
  private static final String FOOTNOTE_SIGNS = "¹²³⁴⁵";

  @Test
  void matrixMatchesTheDocument() throws IOException {
    List<List<String>> documented =
        Files.readAllLines(DOCUMENT).stream()
            .filter(line -> line.startsWith("|"))
            .map(line -> Arrays.stream(line.substring(1).split("\\|")).map(String::strip).toList())
            .dropWhile(cells -> !cells.contains(Role.EMPLOYEE.name()))
            .takeWhile(cells -> cells.size() == 1 + Role.values().length)
            .toList();

    assertEquals(
        Arrays.stream(Role.values()).map(Role::name).toList(), documented.getFirst().subList(1, 7));

    Properties texts = new Properties();
    try (Reader reader =
        Files.newBufferedReader(Path.of("src/main/resources/messages_tr.properties"))) {
      texts.load(reader);
    }
    List<List<String>> shown = new ArrayList<>();
    for (RoleMatrixRow row : RoleMatrixRow.ALL) {
      List<String> cells = new ArrayList<>();
      cells.add(texts.getProperty(row.messageKey()));
      row.cells().forEach(cell -> cells.add(signOf(cell)));
      shown.add(cells);
    }
    // The page translates the technical term of the document.
    assertEquals(
        documented.subList(2, documented.size()).stream()
            .map(
                cells ->
                    cells.stream()
                        .map(cell -> "REVOKE açma".equals(cell) ? "Yetki geri alma" : cell)
                        .toList())
            .toList(),
        shown);
  }

  private static String signOf(RoleMatrixRow.Cell cell) {
    if (!cell.allowed()) {
      return "❌";
    }
    return cell.note() == null ? "✅" : "✅" + FOOTNOTE_SIGNS.charAt(cell.note() - 1);
  }
}
