package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.User;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

class ChangeCsvWriterTest {

  private static final String TURKISH_HEADER =
      "\uFEFFKayıt no;Tür;Başlık;Durum;Risk;Talep sahibi;Oluşturulma;Planlanan tarih;Sonuç\r\n";

  private final ChangeCsvWriter writer = new ChangeCsvWriter(messages());

  @ParameterizedTest
  @ValueSource(strings = {"=1+1", "+90 555", "-2", "@SUM(A1)", "=", "-"})
  void cellThatWouldBeAFormulaBecomesText(String value) {
    assertEquals("'" + value, ChangeCsvWriter.cell(value));
  }

  @Test
  void tabAndCarriageReturnCannotHideAFormula() {
    assertEquals("'\t=1+1", ChangeCsvWriter.cell("\t=1+1"));
    assertEquals("\"'\r=1+1\"", ChangeCsvWriter.cell("\r=1+1"));
  }

  @Test
  void formulaWithASeparatorIsEscapedAndQuoted() {
    assertEquals("\"'=A1;\"\"x\"\"\"", ChangeCsvWriter.cell("=A1;\"x\""));
    assertEquals("\"'=A1\n;B1\"", ChangeCsvWriter.cell("=A1\n;B1"));
  }

  @Test
  void onlyCellsThatNeedItAreQuoted() {
    assertEquals("", ChangeCsvWriter.cell(""));
    assertEquals("Sürüm 1.2-3, a=b", ChangeCsvWriter.cell("Sürüm 1.2-3, a=b"));
    assertEquals("\"a;b\"", ChangeCsvWriter.cell("a;b"));
    assertEquals("\"a\"\"b\"", ChangeCsvWriter.cell("a\"b"));
    assertEquals("\"a\nb\"", ChangeCsvWriter.cell("a\nb"));
  }

  @Test
  void rowHasTheTextsOfTheLanguageAndTheTimeOfIstanbul() {
    Change closed = change("Bakım", "Can Yılmaz");
    closed.setStatus(ChangeStatus.CLOSED);
    closed.setOutcome(Outcome.FAILED_ROLLED_BACK);
    closed.setPlannedAt(Instant.parse("2026-12-01T06:30:00Z"));

    assertEquals(
        TURKISH_HEADER
            + "CHG-7;Sistem değişikliği;Bakım;Kapandı;Yüksek;Can Yılmaz;2026-12-01 00:30;"
            + "2026-12-01 09:30;Başarısız (geri alındı)\r\n",
        writer.write(List.of(closed), Locale.of("tr")));
    assertEquals(
        "CHG-7;System change;Bakım;Closed;High;Can Yılmaz;2026-12-01 00:30;"
            + "2026-12-01 09:30;Failed (rolled back)",
        writer.write(List.of(closed), Locale.ENGLISH).split("\r\n")[1]);
  }

  @Test
  void everyTextOfAPersonIsEscaped() {
    String row = writer.write(List.of(change("=cmd|x", "@Can")), Locale.of("tr")).split("\r\n")[1];

    assertEquals("CHG-7;Sistem değişikliği;'=cmd|x;Taslak;Yüksek;'@Can;2026-12-01 00:30;;", row);
  }

  @Test
  void fileWithoutRecordsHasTheHeader() {
    assertEquals(TURKISH_HEADER, writer.write(List.of(), Locale.of("tr")));
  }

  private static Change change(String title, String requester) {
    User user = new User();
    user.setFullName(requester);
    Change change = new Change();
    ReflectionTestUtils.setField(change, "id", 7L);
    change.setType(ChangeType.SYSTEM_CHANGE);
    change.setTitle(title);
    change.setStatus(ChangeStatus.DRAFT);
    change.setRiskLevel(RiskLevel.HIGH);
    change.setRequester(user);
    change.setCreatedAt(Instant.parse("2026-11-30T21:30:00Z"));
    return change;
  }

  private static ResourceBundleMessageSource messages() {
    ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
    messages.setBasename("messages");
    messages.setDefaultEncoding("UTF-8");
    return messages;
  }
}
