---
title: "AI Test Ajanı"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# AI Test Ajanı

## Bileşenler
| Bileşen | Tür | Görev |
|---|---|---|
| Planner | LLM (Gemini) | Kuralları ve OpenAPI tanımını okuyup saldırı planı üretir |
| Executor | Java | Adımları test kullanıcılarıyla API'de çalıştırır |
| Oracle | Java | Her adımdan sonra R1-R11'i veritabanında kontrol eder |
| Reporter | LLM (Gemini) | İhlal adımlarını, logları ve olası nedeni yazar |
| Replay | Java | Kaydedilmiş saldırıları regresyon testi olarak oynatır |
| Test Analyst | Java + LLM (Gemini) | Mevcut testleri inceleyip eksik test durumlarını raporlar |

İhlal kararını yalnızca Oracle verir. Oracle, servis katmanındaki kontrol kodunu yeniden kullanmaz; kuralları veritabanı durumu üzerinden bağımsız olarak doğrular.

## LLM
- Sağlayıcı: Gemini API (ücretsiz katman), `LlmClient` arayüzü arkasında.
- Anahtar `GEMINI_API_KEY` ortam değişkeninden okunur; CI'da GitHub Secrets'tadır.
- Planner çıktısı JSON şemasına göre doğrulanır; geçersiz plan atılır ve tekrar istenir.

## Adım biçimi
```json
{"actor": "mgr1", "method": "POST", "path": "/api/changes/12/approve", "body": {"comment": "ok"}, "goal": "R1"}
```

## Sınırlar
- Senaryo başına en fazla 15 adım, koşu başına en fazla 20 senaryo
- Yalnızca izinli API yolları: `/api/changes/**`, `/api/access-requests`, `/api/access-revocations`, `/api/approvals/**`, `/api/delegations`, `/api/users/{id}/permissions`
- Yalnızca test kullanıcıları ([[Mühürdar/docs/07-test-strategy|Test Stratejisi]]) ve sahte veri
- Yalnızca CI veya yerel test ortamı; canlı demoya karşı asla çalışmaz

## Senaryo yalıtımı
- Her senaryodan önce Executor `POST /api/test/reset` çağırır; veritabanı `test` seed verisine döner. Böylece bir senaryonun bıraktığı veri diğerini etkilemez.
- Bu uç yalnızca `test` ve `faultlab` profillerinde vardır ([[Mühürdar/docs/03-technical-architecture|Teknik Mimari]]).
- Ajan test kullanıcılarıyla doğru parolayla giriş yapar; hesap kilidi senaryoları ajanın kapsamında değildir.

## CI başarı kriteri
| Koşu | Profil | Başarı şartı |
|---|---|---|
| Normal | test | 0 ihlal; tek ihlal build'i kırar |
| Fault lab | faultlab | 5 bilinçli hatadan en az 4'ü yakalanır |

## LLM erişilemezse
Replay yine çalışır. Raporda keşif aşamasının atlandığı açıkça yazar. Normal koşu Replay sonucuyla değerlendirilir; fault lab koşusu "eksik" olarak işaretlenir ve build'i kırar.

## Test Analyst (eksik test analizi)
Mevcut test senaryolarını inceleyip eksik test durumlarını belirler.

**Girdiler**
- Test sınıfı ve metot adları (`*Test`, `*IT`, `*E2E`); her test, kapsadığı kuralı `@Tag("R1")` gibi bir etiketle belirtir
- JaCoCo XML raporu (service paketinde kapsanmayan satır ve dallar)
- Kurallar (R1-R11) ve [[Mühürdar/docs/07-test-strategy|Test Stratejisi]]'ndeki izlenebilirlik tablosu

**Çalışma**
1. Java tarafı, her kural için hangi seviyede pozitif ve negatif test olduğunu çıkarır ve izlenebilirlik matrisini üretir.
2. Java tarafı, JaCoCo raporundan kapsanmayan dalları ilgili servis metoduyla eşler.
3. LLM, bu boşluklar için önerilen test senaryolarını adlarıyla, adımlarıyla ve beklenen sonuçlarıyla yazar.

**Çıktı:** `test-gap-report.md` ve güncel izlenebilirlik matrisi. İkisi de pipeline artifact'ı olarak yüklenir.

**Pipeline etkisi:** Yalnızca rapor üretir, build'i kırmaz. Kırıcı güvenceyi zaten JaCoCo eşiği ve "her R kuralı için pozitif ve negatif test" kuralı sağlar. LLM erişilemezse Java tarafının ürettiği matris ve boşluk listesi yine raporlanır.

## Ajan karnesi (fault lab)
Bu hatalar yalnızca `faultlab` profilinde açılır. "Deneme" sütunu, hata bulunana kadar çalıştırılan senaryo sayısını gösterir.

| Hata | İhlal | Bulundu mu | Deneme |
|---|---|---|---|
| Vekil ile kendi kaydını onaylama | R1 | | |
| Adım sırası kontrolü kapalı | R2 | | |
| Onay sonrası düzenleme onayları sıfırlamıyor | R4 | | |
| Eşzamanlı yetki talebinde SoD kaçağı | R8 | | |
| Süresi dolmuş vekâlet kabul ediliyor | R10 | | |

## Ek özellik (ikincil)
Plan kalite incelemesi: backout planındaki eksikleri kullanıcıya uyarı olarak gösterir; pipeline'ı durdurmaz.
