package com.muhurdar.e2e.support;

import java.util.Map;

/** The two languages with the texts that a user must see in them. */
public enum Language {
  TR(
      "tr",
      Map.of(
          "DRAFT", "Taslak",
          "PENDING_APPROVAL", "Onay bekliyor",
          "APPROVED", "Onaylandı",
          "IN_PROGRESS", "Uygulanıyor",
          "IMPLEMENTED", "Uygulandı",
          "CLOSED", "Kapandı",
          "SUCCESS", "Başarılı",
          "LOW", "Düşük",
          "HIGH", "Yüksek")),
  EN(
      "en",
      Map.of(
          "DRAFT", "Draft",
          "PENDING_APPROVAL", "Pending approval",
          "APPROVED", "Approved",
          "IN_PROGRESS", "In progress",
          "IMPLEMENTED", "Implemented",
          "CLOSED", "Closed",
          "SUCCESS", "Successful",
          "LOW", "Low",
          "HIGH", "High"));

  private final String code;
  private final Map<String, String> texts;

  Language(String code, Map<String, String> texts) {
    this.code = code;
    this.texts = texts;
  }

  public String code() {
    return code;
  }

  /** Text of a status, outcome or risk level. */
  public String text(String name) {
    return texts.get(name);
  }
}
