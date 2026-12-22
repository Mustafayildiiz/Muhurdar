---
title: "Geliştirme Akışı"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-22
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Geliştirme Akışı

İşler GitHub issue'ları olarak tanımlanır ve bu bilgisayarda çalışan Claude Code ajanlarına verilir. Ajanların uyduğu kurallar repodaki `AGENTS.md` dosyasındadır (kaynak: [[Mühürdar/docs/agents|AGENTS.md]]).

## Belgeler
- Kaynak Obsidian kasasıdır: `C:\Projeler\MUSTAFA\Projeler\Mühürdar\docs\`.
- Repodaki `docs/` klasörü bu klasörün kopyasıdır. Ajanlar ve issue'lar repo içi yolları kullanır (ör. `docs/02-functional-requirements.md`).
- Belgeler Obsidian'da değiştirilir, sonra `scripts/sync-docs.ps1` ile repoya kopyalanır ve ayrı bir `docs:` commit'iyle gönderilir. Betik `docs/` klasörünü olduğu gibi kopyalar ve `docs/agents.md` içindeki "Dosya içeriği" kod bloğunu repo kökündeki `AGENTS.md`'ye yazar; repoda `docs/` ve `AGENTS.md` elle düzenlenmez.
- Ajan bir belgeyle kod arasında çelişki bulursa belgeyi kendisi değiştirmez; PR açıklamasında ve issue yorumunda bildirir.
- İzlenebilirlik tablosu gibi kodla güncellenen bölümler de Obsidian'da güncellenir ve senkronlanır.

## Issue'lar
- **Boy:** Orta. Her issue tek PR ile kapanır, kendi testleriyle biter ve tek bir anlamlı işi kapsar (ör. "onay zinciri üretimi ve onaylayıcı belirleme"). Yaklaşık 1-2 günlük iş; tek dosyalık düzeltmeler veya tüm modülü kapsayan dev işler issue yapılmaz.
- **Başlık:** `[Faz N] Kısa iş adı`.
- **Gövde şablonu:**
  - Amaç (bir paragraf)
  - Okunacak belgeler (repo içi yollar)
  - Kapsam (yapılacaklar listesi)
  - Kapsam dışı
  - Kabul kriterleri (işaretlenebilir liste; ilgili R kuralları ve hata kodları adlarıyla)
  - Bağımlılıklar (`Bağımlı: #12`)
- **Etiketler:** `faz-0` … `faz-6`, tür (`feature`, `test`, `infra`, `docs`, `bug`), alan (`backend`, `frontend`, `agent`, `ci`).
- **Milestone:** Her faz bir milestone'dur.
- Bağımlılığı kapanmamış issue başlatılmaz.

## Git
- Temel CI (build, unit, integration) ilk issue'da kurulur; o PR'dan sonra her PR için zorunludur.
- `main` korumalıdır: doğrudan push yok; PR, CI tamamen yeşil olmadan ve sahibi onaylamadan birleştirilemez.
- Dal adı: `<tür>/<issue-no>-<kisa-ad>`, ör. `feat/12-approval-chain`, `fix/31-delegation-expiry`, `test/40-e2e-flows`, `ci/45-deploy`.
- Commit mesajları Conventional Commits: `feat:`, `fix:`, `test:`, `refactor:`, `docs:`, `ci:`, `chore:`. Konu satırı İngilizce, emir kipi, 72 karakteri geçmez.
- PR başlığı commit kuralıyla aynıdır; açıklama `Closes #<no>` içerir, yapılanları, test sonucunu ve belgeyle çelişkileri listeler.
- Birleştirme: squash merge. Birleşen dal silinir.
- Commit yazarı her zaman depo sahibinin kendi git kimliğidir. Hiçbir commit, PR veya dosyada Claude ya da başka bir yapay zekâ aracı yazar, ortak yazar veya katkıcı olarak geçmez (`Co-Authored-By` satırı yok).

## Tamamlandı tanımı (her PR için)
- Issue'daki kabul kriterlerinin hepsi sağlanıyor.
- Yeni ve değişen davranışın unit ve/veya integration testi var; ilgili R kuralı testleri `@Tag("R*")` taşıyor.
- `mvn verify` yerelde yeşil; Spotless ve Checkstyle temiz.
- Yeni arayüz metinleri `messages_tr` ve `messages_en` dosyalarında; etkileşimli öğelerde `data-testid` var.
- Yeni hata kodu veya denetim olayı eklendiyse katalog notunun güncellenmesi PR açıklamasında belirtildi.
- Flyway migration'ları yeni dosya olarak eklendi; mevcut migration değiştirilmedi.

## Yerel komutlar
| İş | Komut |
|---|---|
| Uygulama + veritabanı | `docker compose up --build` (uygulama: http://localhost:8080, `dev` profili) |
| Durdur ve veriyi sil | `docker compose down -v` |
| Biçimi düzelt | `mvn spotless:apply` |
| Unit testler | `mvn test` |
| Tüm testler ve kalite kontrolü | `mvn verify` |
| Yalnızca integration testleri | `mvn -pl app verify -DskipUnitTests` |
| E2E | `mvn -pl e2e verify -Pe2e` (uygulama Compose ile açıkken) |
| Ajan | `mvn -pl agent exec:java -Dagent.profile=test` |
| Belgeleri repoya kopyala | `pwsh scripts/sync-docs.ps1` |
