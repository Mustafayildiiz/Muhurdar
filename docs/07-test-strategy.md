---
title: "Test Stratejisi"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Test Stratejisi

| Seviye | Araç | Örnek | Hata olursa |
|---|---|---|---|
| Unit | JUnit 5, Mockito | Onay zinciri üretimi, SoD hesabı, risk tabanı | Pipeline durur |
| Integration | Testcontainers (PostgreSQL) | Onay akışı + denetim kaydı, eşzamanlı onay | Pipeline durur |
| E2E | Selenium (headless Chrome) | Aç → onayla → uygula → kapat; TR ve EN ile birer kez | Pipeline durur |
| AI Agent (normal) | agent modülü | Kural dolanma senaryoları, normal profil | 1 ihlal bile bulunursa durur |
| AI Agent (faultlab) | agent modülü | Bilinçli hatalar açık | 5 hatadan 4'ten azı yakalanırsa durur |

## Kod kapsaması (JaCoCo)
- Unit ve integration testlerinin kapsama verisi birleştirilir.
- `com.muhurdar.service` paketinde satır ve dal kapsaması en az %80 olmalıdır; altında kalırsa pipeline durur.
- Proje geneli yalnızca raporlanır. HTML raporu pipeline artifact'ı olarak yüklenir.
- Kapsama tek başına yeterli değildir; kuralların gerçekten test edildiğini izlenebilirlik tablosu gösterir.

## Adlandırma ve kurallar
- `*Test` unit, `*IT` integration, `*E2E` uçtan uca
- Her R kuralı için en az bir pozitif ve bir negatif test
- Her test, kapsadığı kuralı JUnit `@Tag("R1")` gibi bir etiketle belirtir; Test Analyst izlenebilirlik matrisini bu etiketlerden üretir ([[Mühürdar/docs/09-ai-test-agent|AI Test Ajanı]])
- Süre testleri sabit `Clock` ile yazılır; gerçek bekleme yapılmaz
- Selenium testleri yalnızca `data-testid` ile öğe bulur; metne bağlı seçici kullanılmaz

## Test kullanıcıları (seed, yalnızca dev/test/demo)
| Kullanıcı | Rol |
|---|---|
| emp1, emp2 | EMPLOYEE |
| mgr1, mgr2 | MANAGER |
| dir1 | MANAGER (yöneticilerin yöneticisi; üst yöneticiye çıkma senaryoları için) |
| owner1, owner2 | SYSTEM_OWNER |
| sec1, sec2 | SECURITY |
| auditor1 | AUDITOR |
| admin1 | ADMIN |

Her onay rolünden en az iki kişi vardır; böylece R9 ve vekâlet senaryoları kurulabilir. Hiyerarşi, sistemler, yetkiler ve SoD çiftleri [[Mühürdar/docs/14-seed-data|Seed Verisi]] notundadır.

## Test isimlendirme ve yerleri
| Seviye | Yer | Maven komutu |
|---|---|---|
| Unit | `app/src/test/java` (ve diğer modüller), `*Test` | `mvn test` |
| Integration | `app/src/test/java`, `*IT` | `mvn -pl app verify -DskipUnitTests` (failsafe) |
| E2E | `e2e/` modülü, `*E2E` | `mvn -pl e2e verify -Pe2e` (uygulama ayaktayken) |
| Agent | `agent/` modülü | `mvn -pl agent exec:java -Dagent.profile=test` |

API testleri ve ajan, istek ve yanıt alanlarını [[Mühürdar/docs/11-api-contract|API Sözleşmesi]]'nden, hata kodlarını [[Mühürdar/docs/12-error-codes|Hata Kodu Kataloğu]]'ndan alır.

## İzlenebilirlik
| Kural | Unit | IT | E2E | Agent |
|---|---|---|---|---|
| R1 | [ ] | [ ] | [ ] | [ ] |
| R2 | [ ] | [ ] | [ ] | [ ] |
| R3 | [ ] | [ ] | [ ] | [ ] |
| R4 | [ ] | [ ] | [ ] | [ ] |
| R5 | [ ] | [ ] | [ ] | [ ] |
| R6 | [ ] | [ ] | [ ] | [ ] |
| R7 | [ ] | [ ] | [ ] | [ ] |
| R8 | [ ] | [ ] | [ ] | [ ] |
| R9 | [ ] | [ ] | [ ] | [ ] |
| R10 | [ ] | [ ] | [ ] | [ ] |
| R11 | [ ] | [ ] | [ ] | [ ] |
