---
title: "CI/CD Hattı"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# CI/CD Hattı

```mermaid
flowchart LR
    A[Push] --> Z[Build] --> B[Unit] --> C[Integration + JaCoCo] --> D[E2E] --> E[Agent normal + Test Analyst] --> F[Agent faultlab] --> G[Deploy] --> H[Health check]
```

## Ana workflow
- Her aşama ayrı bir GitHub Actions job'ıdır ve `needs` ile bir öncekine bağlıdır.
- Hat her push'ta ve her PR'da çalışır. PR'larda deploy ve health check atlanır; PR, hattın geri kalanı yeşil olmadan birleştirilemez (main korumalı); birleştirmeyi koordinatör oturum yapar ([[Mühürdar/docs/15-development-workflow|Geliştirme Akışı]]).
- Build job'ı önce Spotless ve Checkstyle kontrolünü yapar, sonra testleri atlayarak derler ve paketler (`mvn -DskipTests package`; JAR `app/target/` altında). Biçim, stil veya derleme hatası olursa hat burada durur. Üretilen JAR, sonraki job'lara artifact olarak aktarılır; böylece her aşama aynı paketi test eder ve deploy edilen imaj da bu JAR'dan oluşur.
- Integration job'ı JaCoCo eşiğini kontrol eder (service paketinde %80).
- Hat aşamalı kurulur: ilk issue (proje iskeleti) build, unit ve integration job'larını içeren temel `ci.yml`'ı kurar; böylece ilk PR'dan itibaren her birleştirme yeşil CI ister. E2E, agent ve deploy job'ları ilgili fazlarda bu dosyaya eklenir.
- Agent job'ları uygulamayı CI içinde Docker Compose ile ayağa kaldırır: bir kez `test`, bir kez `faultlab` profiliyle. Ajan asla canlı demoya karşı çalışmaz.
- Deploy yalnızca `main` dalında ve önceki tüm job'lar başarılıysa çalışır.
- Deploy, Build job'ının JAR'ından Docker imajını oluşturur, GitHub Container Registry'ye (`ghcr.io`) commit SHA etiketiyle gönderir ve Render deploy hook'unu bu imaj adresiyle çağırır. Render servisi imajdan çalışır ve otomatik deploy'u kapalıdır.
- Health check `/actuator/health` adresini yeniden denemeli olarak çağırır. Render'ın uyanma süresi için toplam zaman aşımı en az 3 dakikadır.
- Agent normal job'ı, ihlal taramasından sonra Test Analyst'i çalıştırır. Eksik test raporu build'i kırmaz.
- Test raporları, JaCoCo raporu, ajan karnesi ve eksik test raporu (`test-gap-report.md`) artifact olarak yüklenir. Test sonuç özeti ayrıca GitHub Actions job özetine (step summary) yazılır.

## Demo sıfırlama workflow'u
- Ayrı ve zamanlanmış (`schedule`) bir workflow her gece 03:00'te (Europe/Istanbul) demo verisini sıfırlar.
- Uygulama içi zamanlayıcıya güvenilmez, çünkü Render ücretsiz katmanda uyur.

## Ortamlar
| Ortam | Uygulama | Veritabanı | Profil |
|---|---|---|---|
| Yerel | Docker Compose (uygulama + veritabanı) | PostgreSQL 17 (Compose) | dev |
| CI | Actions runner | Testcontainers / Compose | test, faultlab |
| Canlı demo | Render | Neon | prod + demo |

## Secrets
| Ad | Kullanım |
|---|---|
| `GEMINI_API_KEY` | Ajan planner ve reporter |
| `RENDER_DEPLOY_HOOK` | Deploy tetikleme |
| `NEON_DATABASE_URL` | Gece demo sıfırlaması (uygulama bağlantısı Render ortam değişkenindedir) |

`GITHUB_TOKEN` imajı GHCR'ye göndermek için yeterlidir. Render tarafında ortam değişkenleri: `SPRING_PROFILES_ACTIVE=prod,demo`, veritabanı bağlantısı ve `DEMO_PASSWORD`.
