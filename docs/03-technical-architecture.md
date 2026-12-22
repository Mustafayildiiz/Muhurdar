---
title: "Teknik Mimari"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Teknik Mimari

## Teknolojiler
| Katman | Seçim |
|---|---|
| Dil | Java 25 (LTS) |
| Framework | Spring Boot 4, Spring Security, Spring Data JPA |
| Arayüz | Thymeleaf + Bootstrap 5 (`data-bs-theme` ile açık/koyu), Spring `MessageSource` ile TR/EN |
| Veritabanı | PostgreSQL 17, Flyway |
| Build | Maven |
| Kod yardımcıları | DTO'lar Java `record`; entity ↔ DTO dönüşümü MapStruct. Lombok kullanılmaz. |
| Kod kalitesi | Spotless (google-java-format) ve Checkstyle; ihlal build'i kırar |
| Test | JUnit 5, Mockito, Testcontainers, Selenium, JaCoCo |
| API belgesi | OpenAPI (springdoc); sözleşme: [[Mühürdar/docs/11-api-contract\|API Sözleşmesi]] |
| CI/CD | GitHub Actions, Docker |
| Barındırma | Render (uygulama, Docker) + Neon (PostgreSQL) |
| LLM | Gemini API, `LlmClient` arayüzü arkasında |

## Paket yapısı
```
Muhurdar/
├── AGENTS.md          # ajan kurallari (kaynak: docs/agents.md)
├── CLAUDE.md          # yalnizca @AGENTS.md
├── docs/              # Obsidian docs/ klasorunun kopyasi
├── scripts/           # sync-docs.ps1 vb.
├── compose.yaml       # app + postgres (yerel gelistirme)
├── Dockerfile
├── pom.xml            # kok aggregator (packaging pom); moduller: app, llm, e2e, agent
├── app/               # Spring Boot uygulamasi
│   ├── pom.xml
│   ├── src/main/java/com/muhurdar/
│   │   ├── core/      # config, security, exception, clock, i18n
│   │   ├── model/     # entity ve enum
│   │   ├── repository/
│   │   ├── service/   # is kurallari
│   │   ├── mapper/    # MapStruct donusturuculeri
│   │   ├── web/       # Thymeleaf controller
│   │   ├── api/       # REST controller
│   │   ├── job/       # zamanlanmis isler
│   │   └── dto/       # record tipleri
│   ├── src/main/resources/
│   │   ├── templates/  static/  db/migration/
│   │   └── messages_tr.properties  messages_en.properties
│   └── src/test/java/ # unit ve integration
├── llm/               # LlmClient arayuzu ve Gemini uygulamasi (app ve agent kullanir)
├── e2e/               # Selenium modulu (yalnizca -Pe2e ile calisir)
├── agent/             # AI test ajani modulu (app'e bagimli degildir)
├── LICENSE            # All rights reserved
└── .github/workflows/  .github/ISSUE_TEMPLATE/  .github/pull_request_template.md
```

## Mimari kararlar
- Controller iş kuralı içermez; tüm kurallar `service` katmanındadır.
- Web ve REST aynı servisleri kullanır.
- Zaman `Clock` bean'inden alınır (süre testleri için). Saat dilimi Europe/Istanbul.
- Java tanımlayıcılarında Türkçe karakter kullanılmaz.
- Arayüz metni koda yazılmaz; tüm metinler `messages_tr` ve `messages_en` dosyalarındadır.
- API hataları `@RestControllerAdvice` ile ProblemDetail (RFC 9457) biçiminde döner. Her hatanın İngilizce bir `code` alanı vardır; kodların tam listesi [[Mühürdar/docs/12-error-codes|Hata Kodu Kataloğu]]'ndadır.
- Denetim olaylarının adları ve içerikleri [[Mühürdar/docs/13-audit-events|Denetim Olayı Kataloğu]]'ndadır.
- LLM çağrıları `llm` modülündeki `LlmClient` arayüzü arkasındadır; ilk uygulama Gemini'dir. Anahtar ortam değişkeninden okunur. Uygulama (plan kalite incelemesi) ve ajan bu modülü kullanır; ajan `app` modülüne bağımlı değildir.
- Maven: kök `pom.xml` yalnızca modülleri toplar. Kökte `mvn verify` app, llm ve agent modüllerinin testlerini çalıştırır; E2E testleri uygulama ayakta olmadığı için yalnızca `-Pe2e` profiliyle çalışır. Uygulama JAR'ı `app/target/` altında oluşur.
- Eşzamanlı onaylar için optimistic locking (`@Version`) kullanılır.
- Süresi dolan yetki ve vekâletleri pasife çeken `@Scheduled` iş saatte bir çalışır. Render ücretsiz katmanda uyuduğu için bu iş güvenilir zamanda çalışmayabilir. Bu yüzden asıl güvence, her kullanımda yapılan süre kontrolüdür (R10).
- Profiller: `dev`, `test`, `demo`, `faultlab`, `prod`. Seed verisi yalnızca `dev`, `test` ve `demo` profillerinde yüklenir ([[Mühürdar/docs/14-seed-data|Seed Verisi]]).
- `test` ve `faultlab` profillerinde, ajanın senaryolar arasında veriyi sıfırlaması için `POST /api/test/reset` ucu açılır. Bu uç diğer profillerde hiç oluşturulmaz.

## Yerel geliştirme
Her şey Docker Compose ile çalışır:
- `docker compose up --build`: PostgreSQL 17 (5432) ve uygulama (8080, `dev` profili, seed verisiyle) birlikte ayağa kalkar.
- Testler Maven ile çalışır; integration testleri kendi Testcontainers veritabanını açar.
- Komutların tam listesi [[Mühürdar/docs/15-development-workflow|Geliştirme Akışı]] notundadır.

## Lisans
Tüm hakları saklıdır. Repoda "Copyright (c) 2026 Mustafa Yıldız. All rights reserved." satırını içeren bir `LICENSE` dosyası bulunur.
