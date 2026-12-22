---
title: "Issue Listesi"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-22
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Issue Listesi

Projenin tüm işleri, GitHub'daki issue'larla aynı metinle burada durur ([GitHub issue'ları](https://github.com/Mustafayildiiz/Muhurdar/issues)). Belgeler ve bu liste, projeyi baştan sona yapmak için yeterlidir: issue'lar sırayla ve bağımlılıklarına uyularak yapılır. GitHub'da issue yoksa bu dosyadaki başlık, etiket, milestone ve gövdelerle aynen açılabilir. Akış, roller ve birleştirme kuralları: [[Mühürdar/docs/15-development-workflow|Geliştirme Akışı]].

## Özet

| No | Başlık | Etiketler | Bağımlı |
|---|---|---|---|
| #1 | [Faz 1] Maven iskeleti, profiller, Docker Compose ve kalite araçları | faz-1, infra, backend | — |
| #2 | [Faz 1] Ortak altyapı: Clock, hata kodları, ProblemDetail ve i18n | faz-1, backend | #1 |
| #3 | [Faz 1] Flyway şeması, entity'ler ve repository'ler | faz-1, backend | #1 |
| #4 | [Faz 1] Denetim kaydı altyapısı ve /api/audit | faz-1, backend | #3, #2 |
| #5 | [Faz 1] SeedService: temel set, profil bazlı yükleme ve sıfırlama | faz-1, backend | #3, #2 |
| #6 | [Faz 1] Spring Security: giriş, roller, parola kuralı, oturum ve hesap kilidi | faz-1, backend | #4, #5 |
| #7 | [Faz 1] Arayüz iskeleti: tasarım sistemi, layout, giriş sayfası, dil ve tema tercihi | faz-1, backend, frontend | #6 |
| #8 | [Faz 2] Kullanıcı yönetimi: servis, API ve /admin/users | faz-2, backend, frontend | #7 |
| #9 | [Faz 2] Rol, hedef sistem, yetki ve SoD kuralı yönetimi | faz-2, backend, frontend | #8 |
| #10 | [Faz 2] Sistem değişikliği taslağı: oluşturma, düzenleme, liste ve detay | faz-2, backend, frontend | #9 |
| #11 | [Faz 2] Onaya gönderme: onay zinciri üretimi ve onaylayıcı belirleme | faz-2, backend | #10 |
| #12 | [Faz 2] Onay ve red kararları, onay kutusu ekranı | faz-2, backend, frontend | #11 |
| #13 | [Faz 2] Vekâlet: oluşturma, listeleme, erken bitirme ve ekranı | faz-2, backend, frontend | #12 |
| #14 | [Faz 2] Risk yükseltme ve 30 günü aşan yetki talebi istisnası | faz-2, backend, frontend | #12 |
| #15 | [Faz 2] Kayıt yaşam döngüsü: onay sonrası düzenleme, iptal, başlatma, sonuç, kapanış, revizyon farkı | faz-2, backend, frontend | #12 |
| #16 | [Faz 2] Yetki talebi ve otomatik tanımlama | faz-2, backend, frontend | #14, #15 |
| #17 | [Faz 2] REVOKE, süre dolumu işi ve pasif onaylayıcının yeniden atanması | faz-2, backend, frontend | #16, #13 |
| #18 | [Faz 2] Uygulama içi bildirimler | faz-2, backend, frontend | #17 |
| #19 | [Faz 2] Dashboard | faz-2, backend, frontend | #18 |
| #20 | [Faz 3] Denetim kayıtları ekranı ve kayıt detayındaki Denetim sekmesi | faz-3, backend, frontend | #10 |
| #21 | [Faz 3] R1–R11 kural test paketi, izlenebilirlik ve JaCoCo kapısı | faz-3, test, backend | #17, #18 |
| #22 | [Faz 4] E2E: Selenium modülü ve ana akışlar (TR ve EN) | faz-4, test, frontend | #15, #17, #19 |
| #23 | [Faz 4] GitHub Actions ana hattı: build, unit, integration, E2E | faz-4, infra, ci | #22 |
| #24 | [Faz 4] Deploy: GHCR imajı, Render deploy hook ve health check | faz-4, infra, ci | #23 |
| #25 | [Faz 4] Demo profili: örnek kayıtlar, demo girişi ve gece sıfırlaması | faz-4, backend, ci | #24 |
| #26 | [Faz 5] Ajan modülü: senaryo biçimi, Executor ve Replay | faz-5, agent | #21 |
| #27 | [Faz 5] Oracle: bağımsız R1–R11 kontrolleri | faz-5, agent | #26 |
| #28 | [Faz 5] LlmClient, Gemini, Planner ve Reporter | faz-5, agent | #27 |
| #29 | [Faz 5] CI: agent-normal job'ı | faz-5, agent, ci | #28, #24 |
| #30 | [Faz 6] Fault lab: bilinçli hatalar, ajan karnesi ve agent-faultlab job'ı | faz-6, backend, agent, ci | #29 |
| #31 | [Faz 6] Test Analyst: eksik test raporu | faz-6, test, agent | #29 |
| #32 | [Faz 6] Raporlar: özet, grafikler ve CSV | faz-6, backend, frontend | #21 |
| #33 | [Faz 6] Plan kalite incelemesi (AI backout uyarıları) | faz-6, backend, agent | #28 |

## Paralel çalışma dalgaları
Aynı dalgadaki issue'lar birbirine bağımlı değildir ve aynı anda farklı ajanlara verilebilir; bir dalgaya başlamak için önceki dalgalardaki bağımlılıklarının birleşmiş olması gerekir. Aynı dosyalara dokunabilecek işlerde (ör. aynı ekran veya `messages_*.properties`) birleştirme çakışmalarını koordinatör çözer.

- **Dalga 1:** #1
- **Dalga 2:** #2, #3
- **Dalga 3:** #4, #5
- **Dalga 4:** #6
- **Dalga 5:** #7
- **Dalga 6:** #8
- **Dalga 7:** #9
- **Dalga 8:** #10
- **Dalga 9:** #11, #20
- **Dalga 10:** #12
- **Dalga 11:** #13, #14, #15
- **Dalga 12:** #16
- **Dalga 13:** #17
- **Dalga 14:** #18
- **Dalga 15:** #19, #21
- **Dalga 16:** #22, #26, #32
- **Dalga 17:** #23, #27
- **Dalga 18:** #24, #28
- **Dalga 19:** #25, #29, #33
- **Dalga 20:** #30, #31

## Ortak kural
Her issue için: başlamadan önce `AGENTS.md`'yi oku. Dal: `<tür>/<issue-no>-<kisa-ad>`. PR `Closes #<no>` içerir. Tamamlandı tanımı: `docs/15-development-workflow.md`. Belgeyle çelişki veya eksik görürsen varsayım yapma; issue'ya yorum yaz ve dur.

## #1 [Faz 1] Maven iskeleti, profiller, Docker Compose ve kalite araçları
Milestone: Faz 1 – İskelet ve altyapı · Etiketler: faz-1, infra, backend

#### Amaç
Java 25 / Spring Boot 4 projesinin iskeletini, yerel geliştirme ortamını ve kod kalitesi araçlarını kurmak. Sonraki tüm issue'lar bu temel üzerine kurulur.

#### Okunacak belgeler
- `AGENTS.md`
- `docs/03-technical-architecture.md`
- `docs/15-development-workflow.md`
- `docs/07-test-strategy.md`

#### Kapsam
- Çok modüllü Maven yapısı (docs/03): kök aggregator `pom.xml` (packaging pom); `app/` (Spring Boot), `llm/`, `e2e/` (yalnızca `-Pe2e` ile çalışır) ve `agent/` modülleri; llm, e2e ve agent boş iskelet
- Spring Boot 4: Web, Security, Data JPA, Validation, Thymeleaf, Actuator, Flyway, PostgreSQL sürücüsü, springdoc; MapStruct (annotation processor). Lombok yok
- `app` modülünde `com.muhurdar` altında paketler: core, model, repository, service, mapper, web, api, job, dto
- Profiller: `dev`, `test`, `demo`, `faultlab`, `prod` için `application-*.yml`
- `compose.yaml`: PostgreSQL 17 (5432) + uygulama (8080, `dev`); `Dockerfile` (çok aşamalı, JAR'dan imaj)
- Spotless (google-java-format) ve Checkstyle; `mvn verify` ihlalde kırılır
- Surefire (`*Test`) ve Failsafe (`*IT`) ayrımı; `-DskipUnitTests` ile yalnızca IT çalıştırma
- JaCoCo eklentisi (Java 25 bytecode destekleyen sürüm), unit + IT verisi birleştirilmiş rapor; eşik bu issue'da kapalı
- Temel CI: `.github/workflows/ci.yml` ile build (Spotless + Checkstyle + paketleme) → unit → integration job'ları; her push ve PR'da çalışır
- `/actuator/health` kimlik doğrulamasız; springdoc yalnızca dev ve test'te
- `.github/ISSUE_TEMPLATE/task.md` ve `.github/pull_request_template.md` (docs/15'teki şablona göre)

#### Kapsam dışı
- Güvenlik kuralları (Faz 1 güvenlik issue'su); bu issue'da geçici olarak her şey açık olabilir, ama health dışı uçlar eklenmeyecek
- E2E, agent ve deploy job'ları (sonraki fazlar)

#### Kabul kriterleri
- [ ] `docker compose up --build` ile uygulama açılıyor, `GET /actuator/health` `UP` dönüyor
- [ ] `mvn verify` yerelde yeşil; biçim bozulunca Spotless build'i kırıyor
- [ ] Örnek bir `*Test` ve bir `*IT` (Testcontainers) ayrı ayrı çalışıyor
- [ ] JaCoCo HTML raporu `app/target/site/jacoco-merged/` altında üretiliyor
- [ ] PR'da `ci.yml` çalışıyor ve yeşil; gerekli job adları PR açıklamasında listelendi (sahibi dal korumasında zorunlu yapacak)

#### Bağımlılıklar
Yok

## #2 [Faz 1] Ortak altyapı: Clock, hata kodları, ProblemDetail ve i18n
Milestone: Faz 1 – İskelet ve altyapı · Etiketler: faz-1, backend

#### Amaç
Tüm modüllerin kullanacağı zaman kaynağını, hata modelini ve çok dilli mesaj altyapısını kurmak.

#### Okunacak belgeler
- `docs/03-technical-architecture.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/01-project-overview.md`

#### Kapsam
- `Clock` bean'i (Europe/Istanbul); testlerde sabitlenebilir
- `ErrorCode` enum'u: docs/12'deki tüm kodlar, HTTP durumlarıyla birlikte; `BusinessException(ErrorCode, args...)`
- `@RestControllerAdvice`: ProblemDetail üretir (`code`, çevrilmiş `detail`, `instance`; doğrulama hatalarında `errors`); bilinmeyen hatada `INTERNAL_ERROR`, ayrıntı yalnızca logda
- Web tarafı için hata kodunu kullanıcı mesajına çeviren ortak yardımcı (flash mesaj / alert)
- `messages_tr.properties` ve `messages_en.properties`; tüm `error.<kod>` anahtarları iki dilde
- LocaleResolver: kullanıcı profili → çerez → `Accept-Language` → TR
- Sayfa yanıtı için ortak `PageResponse<T>` record'u (docs/11 biçimi)

#### Kapsam dışı
- Kullanıcı profilinden dil okuma kısmının veritabanı bağlantısı (#7 ile tamamlanır; burada arayüz bırakılır)

#### Kabul kriterleri
- [ ] Her `ErrorCode` için TR ve EN mesaj anahtarı var; bunu doğrulayan bir unit test var
- [ ] Örnek bir uçta `BusinessException` fırlatınca docs/11'deki ProblemDetail biçimi dönüyor (IT)
- [ ] `Accept-Language: en` ile `detail` İngilizce dönüyor

#### Bağımlılıklar
Bağımlı: #1

## #3 [Faz 1] Flyway şeması, entity'ler ve repository'ler
Milestone: Faz 1 – İskelet ve altyapı · Etiketler: faz-1, backend

#### Amaç
docs/04'teki veri modelinin tamamını Flyway migration'ları, JPA entity'leri ve repository'lerle kurmak.

#### Okunacak belgeler
- `docs/04-database-design.md`
- `docs/02-functional-requirements.md`
- `docs/13-audit-events.md`

#### Kapsam
- Tüm tablolar: users, roles, user_roles, target_systems, permissions, user_permissions, sod_rules, changes, system_change_details, access_request_details, approval_steps, change_revisions, delegations, notifications, audit_logs
- CHECK kısıtları: `risk_level >= risk_floor`, vekâlet ≤ 30 gün, `valid_until` zorunlu, outcome IMPLEMENTED/CLOSED'da zorunlu, `(change_id, revision)` benzersiz
- Enum'lar: ChangeType, ChangeStatus, RiskLevel, Outcome, Decision, Role, Theme, AuditAction (docs/13 ile birebir)
- `changes` ve `approval_steps` üzerinde `@Version`
- JSONB alanlar (checklist, snapshot, old/new value) için eşleme
- Repository'ler ve sık sorgular için indeksler (status, requester, approver, created_at)

#### Kapsam dışı
- Seed verisi (#5)
- İş kuralları (Faz 2)

#### Kabul kriterleri
- [ ] Migration boş PostgreSQL 17'de hatasız çalışıyor (Testcontainers IT)
- [ ] CHECK kısıtlarının her biri ihlal edildiğinde veritabanı reddediyor (IT)
- [ ] `AuditAction` enum'u docs/13'teki listeyle birebir aynı (unit test listeyi karşılaştırır)

#### Bağımlılıklar
Bağımlı: #1

## #4 [Faz 1] Denetim kaydı altyapısı ve /api/audit
Milestone: Faz 1 – İskelet ve altyapı · Etiketler: faz-1, backend

#### Amaç
Tüm iş işlemlerinin aynı transaction içinde denetim olayı yazmasını sağlayan servisi ve denetim okuma API'sini kurmak (R7).

#### Okunacak belgeler
- `docs/13-audit-events.md`
- `docs/modules/audit-log.md`
- `docs/11-api-contract.md`

#### Kapsam
- `AuditService.record(action, entityType, entityId, oldValue, newValue)`: aktif kullanıcıyı actor olarak alır; sistem işlerinde actor `null` ve `system: true`
- Yalnızca değişen alanları içeren old/new JSON üretimi için yardımcı; parola alanları asla yazılmaz
- Çağıran transaction'a katılır (`Propagation.MANDATORY`); işlem geri alınırsa olay da yazılmaz
- audit_logs için güncelleme/silme yolu yok (repository yalnızca ekler ve okur)
- `GET /api/audit`: sayfalı, filtreler (entityType, entityId, actorId, action, from, to); yalnızca SECURITY ve AUDITOR

#### Kapsam dışı
- Denetim kayıtları ekranı (Faz 3)

#### Kabul kriterleri
- [ ] İşlem exception ile geri alındığında audit kaydı oluşmuyor (IT)
- [ ] Parola değişikliği olayında hash veya parola JSON'da yok (unit)
- [ ] SECURITY dışı/AUDITOR dışı rol `/api/audit` için 403 alıyor (IT; güvenlik issue'su bitince etkinleşir, o zamana kadar servis düzeyi test)

#### Bağımlılıklar
Bağımlı: #3, Bağımlı: #2

## #5 [Faz 1] SeedService: temel set, profil bazlı yükleme ve sıfırlama
Milestone: Faz 1 – İskelet ve altyapı · Etiketler: faz-1, backend

#### Amaç
docs/14'teki kurgusal verinin temel setini profillere göre yüklemek ve test ile gece sıfırlaması için sıfırlama mekanizmasını kurmak.

#### Okunacak belgeler
- `docs/14-seed-data.md`
- `docs/07-test-strategy.md`
- `docs/03-technical-architecture.md`

#### Kapsam
- `SeedService`: kullanıcılar ve hiyerarşi, roller, 5 sistem, yetkiler, 4 SoD çifti, başlangıç yetkileri ve vekâletler; tarihler `Clock`'a göre göreli
- Parola: dev/test'te `muhurdar.seed.password`; demo'da `DEMO_PASSWORD` ortam değişkeni (yoksa demo profili açılışta hata verir); demo kullanıcılarında `is_demo = true`
- Açılışta yükleme: dev, test, demo profillerinde veritabanı boşsa
- `POST /api/test/reset`: yalnızca `test` ve `faultlab` profillerinde var olan controller (`@Profile`); tüm tabloları boşaltır ve test setini yükler; 204
- `--muhurdar.seed.reset=true` argümanı: tabloları boşaltır, profile uygun seti yükler ve uygulamayı kapatır (gece sıfırlaması için)
- Seed yazımı denetim olayı üretmez

#### Kapsam dışı
- Demo örnek kayıtları (~25 kayıt) – Faz 4 demo issue'su

#### Kabul kriterleri
- [ ] test profilinde açılışta docs/14'teki 11 kullanıcı, 5 sistem, 17 yetki ve 4 SoD çifti var (IT)
- [ ] `POST /api/test/reset` test profilinde 204 dönüyor ve veriyi başlangıca döndürüyor; prod profilinde uç yok (404) (IT)
- [ ] `--muhurdar.seed.reset=true` ile uygulama veriyi yükleyip 0 çıkış koduyla kapanıyor

#### Bağımlılıklar
Bağımlı: #3, Bağımlı: #2

## #6 [Faz 1] Spring Security: giriş, roller, parola kuralı, oturum ve hesap kilidi
Milestone: Faz 1 – İskelet ve altyapı · Etiketler: faz-1, backend

#### Amaç
Web için form login, API için durumsuz HTTP Basic ve docs/06'daki kimlik kurallarını uygulamak.

#### Okunacak belgeler
- `docs/06-authentication-authorization.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`

#### Kapsam
- Web: form login (`/login`), logout, CSRF açık, 30 dk oturum zaman aşımı; güvenlik başlıkları (CSP, X-Frame-Options)
- `/api/**`: HTTP Basic, durumsuz, CSRF kapalı; 401'de ProblemDetail `UNAUTHENTICATED`, 403'te `ACCESS_DENIED`
- BCrypt; pasif kullanıcı girişi `USER_INACTIVE`
- Parola kuralı doğrulayıcısı (≥10, harf + rakam) → `WEAK_PASSWORD` (kullanıcı yönetimi issue'su kullanacak)
- Hesap kilidi: 15 dk içinde 5 hata → 15 dk kilit (`ACCOUNT_LOCKED`, 423); web ve API aynı sayaç; başarılı girişte sıfırlama; `LOGIN_FAILED` ve `ACCOUNT_LOCKED` denetim olayları
- Demo hesaplarında kilit yok; demo profilinde giriş istekleri IP başına dakikada 20 (`TOO_MANY_REQUESTS`, 429)
- Rol bazlı URL kuralları (docs/06 matrisi); kayıt bazlı kontroller için servis katmanında kullanılacak `CurrentUser` yardımcısı
- `GET /api/users/me`

#### Kapsam dışı
- Kayıt bazlı yetki kontrolleri (ilgili Faz 2 issue'larında)
- Giriş sayfasının tasarımı (#7)

#### Kabul kriterleri
- [ ] Rol matrisindeki URL düzeyindeki her satır için izinli ve yasak rol testi var (IT)
- [ ] 5 hatalı girişten sonra doğru parola da 423 dönüyor; 15 dk sonra (sabit Clock ile) giriş açılıyor (IT)
- [ ] Demo hesabı hatalı girişle kilitlenmiyor; demo profilinde 21. istek 429 alıyor (IT)
- [ ] Pasif kullanıcı web ve API'de giriş yapamıyor (IT)

#### Bağımlılıklar
Bağımlı: #4, Bağımlı: #5

## #7 [Faz 1] Arayüz iskeleti: tasarım sistemi, layout, giriş sayfası, dil ve tema tercihi
Milestone: Faz 1 – İskelet ve altyapı · Etiketler: faz-1, backend, frontend

#### Amaç
Figma tasarımındaki tasarım sistemini ve uygulama kabuğunu (sol menü, üst bar, giriş, hata sayfaları) kodlamak; dil ve tema tercihlerini kalıcı hale getirmek.

#### Okunacak belgeler
- `docs/05-ui-ux-guidelines.md`
- `docs/modules/user-management.md`
- `docs/06-authentication-authorization.md`
- `docs/11-api-contract.md`
- Figma: docs/05'teki bağlantı (Tasarım Sistemi, Bileşenler, Giriş ve Geliştirici Notları sayfaları)

#### Kapsam
- Bootstrap 5 tema değişkenleri: açık ve koyu (`data-bs-theme`), Figma'daki renk/tipografi/boşluk token'ları; durum, risk ve outcome rozet stilleri (renk + ikon + metin)
- Thymeleaf layout: sol menü (role göre öğeler, 1024'te daralır), üst bar (kayıt araması alanı, bildirim zili yer tutucusu, dil seçici TR/EN, tema seçici Açık/Koyu/Sistem, kullanıcı menüsü)
- Giriş sayfası: normal ve hatalı giriş; tema seçici; demo profilinde demo hesap kartları (rol, kullanıcı adı, 'doldur' düğmesi `DEMO_PASSWORD` ile formu doldurur)
- `PATCH /api/users/me/locale`, `PATCH /api/users/me/theme` ve web karşılıkları; kurallar: giriş ekranındaki seçim girişte profile yazılır, yoksa profildeki değer çereze yazılır; demo hesaplarında yalnızca çerez
- 403, 404, 500 sayfaları
- Tüm etkileşimli öğelerde Figma katman adıyla aynı `data-testid`; tüm metinler mesaj dosyalarında
- 375 px'te giriş sayfası duyarlı

#### Kapsam dışı
- Diğer ekranlar (ilgili issue'larda)
- Arama ve bildirim zilinin işlevi (Faz 2)

#### Kabul kriterleri
- [ ] Giriş, layout ve hata sayfaları Figma ile uyumlu; açık ve koyu temada kontrast AA
- [ ] Dil ve tema seçimi yeniden girişte korunuyor; demo hesabında profile yazılmıyor (IT)
- [ ] Menü öğeleri rol bazlı (ADMIN ve AUDITOR menüleri docs/05'teki gibi)
- [ ] Şablonlarda sabit metin yok (mesaj anahtarı kullanımı)

#### Bağımlılıklar
Bağımlı: #6

## #8 [Faz 2] Kullanıcı yönetimi: servis, API ve /admin/users
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
ADMIN'in kullanıcıları ve yönetici hiyerarşisini yönetmesini sağlamak.

#### Okunacak belgeler
- `docs/modules/user-management.md`
- `docs/06-authentication-authorization.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`

#### Kapsam
- `GET/POST/PATCH /api/users`, `GET /api/users/lookup` (form seçicileri için, en fazla 10 sonuç)
- Yönetici döngüsü kontrolü (`MANAGER_CYCLE`), `USERNAME_TAKEN`, parola kuralı (`WEAK_PASSWORD`)
- Pasife alma / aktifleştirme; pasife alınınca uygulama olayı yayınlanır (`UserDeactivatedEvent`; bekleyen adımların yeniden atanması #17 ile dinlenir)
- Demo hesaplarında değişiklik → `DEMO_ACCOUNT_LOCKED`
- Denetim olayları: USER_CREATED, USER_UPDATED, USER_DEACTIVATED, USER_ACTIVATED
- `/admin/users` ekranı: liste (arama, rol, aktiflik filtresi), ekle/düzenle formu, döngü hatası, demo hesabı kilitli görünümü (Figma)

#### Kapsam dışı
- Rol atama (#9)

#### Kabul kriterleri
- [ ] Kullanıcıları yalnızca ADMIN yönetiyor; SECURITY ve AUDITOR listeyi salt okunur görüyor (IT)
- [ ] Döngülü hiyerarşi reddediliyor (unit + IT)
- [ ] Demo hesabında değişiklik reddediliyor (IT)
- [ ] docs/modules/user-management.md kabul kriterlerinin tamamı sağlanıyor

#### Bağımlılıklar
Bağımlı: #7

## #9 [Faz 2] Rol, hedef sistem, yetki ve SoD kuralı yönetimi
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
Rol atamayı, hedef sistem ve yetki tanımlarını ve SoD çiftlerini yönetmek.

#### Okunacak belgeler
- `docs/modules/role-management.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`
- `docs/05-ui-ux-guidelines.md`

#### Kapsam
- `POST /api/users/{id}/roles` (tam liste); ADMIN kendine onay rolü veremez (`ADMIN_SELF_APPROVER_ROLE`); `ROLES_CHANGED` olayı
- `GET/POST/PATCH /api/systems`, `POST /api/systems/{id}/permissions`; SYSTEM_CREATED, SYSTEM_UPDATED, PERMISSION_DEFINED olayları
- `GET/POST/DELETE /api/sod-rules`; SOD_RULE_CREATED, SOD_RULE_DELETED olayları
- Ekranlar: `/admin/roles` (salt okunur yetki matrisi ve rol başına kullanıcı sayısı), `/admin/systems`, `/admin/sod-rules`; kullanıcı düzenleme formunda rol seçimi

#### Kapsam dışı
- SoD kontrolünün yetki talebinde uygulanması (#16)

#### Kabul kriterleri
- [ ] Rol değişikliği denetim kaydına düşüyor (IT)
- [ ] ADMIN'in kendine onay rolü vermesi reddediliyor (IT)
- [ ] Aynı SoD çifti iki kez eklenemiyor (A-B ve B-A aynı sayılır)

#### Bağımlılıklar
Bağımlı: #8

## #10 [Faz 2] Sistem değişikliği taslağı: oluşturma, düzenleme, liste ve detay
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
SYSTEM_CHANGE kaydının taslak aşamasını ve kayıt listesi/detay görünümünü kurmak; diğer tüm kayıt işlemleri bunun üzerine eklenir.

#### Okunacak belgeler
- `docs/modules/change-management.md`
- `docs/02-functional-requirements.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/05-ui-ux-guidelines.md`
- `docs/06-authentication-authorization.md`

#### Kapsam
- `POST /api/changes`, `PUT /api/changes/{id}` (yalnızca DRAFT bu issue'da), `GET /api/changes` (filtreler + `q` + `mine`), `GET /api/changes/{id}`
- Risk tabanı: hedef sistemin riski; altı `RISK_BELOW_FLOOR`; `PLANNED_AT_IN_PAST`; `TARGET_SYSTEM_NOT_FOUND`
- Kayıt görme kuralı (docs/06 dipnot 4-5): görünmeyen kayıt 404
- ChangeSummary/ChangeDetail record'ları ve MapStruct dönüştürücüleri; `displayNo` (CHG-/ACR-/RVK-); `allowedActions` hesaplayan servis (bu issue'da yalnızca EDIT hesaplanır; diğer değerleri sonraki issue'lar ekler)
- Üst bardaki kayıt araması (`q`) çalışır hale gelir
- CHANGE_CREATED ve CHANGE_UPDATED olayları
- Ekranlar: Kayıtlarım (`/changes`, filtreler, sayfalama, boş durum), Yeni sistem değişikliği formu (bölümlü; risk tabanı açıklaması), Kayıt detayı (başlık rozetleri, bilgi sekmesi; zaman çizelgesi alanı boş durumla)

#### Kapsam dışı
- Onaya gönderme (#11)
- İptal, başlatma, sonuç (#15)

#### Kabul kriterleri
- [ ] Risk tabanının altı reddediliyor; geçmiş planlanan tarih reddediliyor (unit + IT)
- [ ] Kullanıcı yalnızca görme yetkisi olan kayıtları listede ve detayda görüyor (IT)
- [ ] Liste filtreleri ve `q` araması çalışıyor (IT)
- [ ] Ekranlar Figma ile uyumlu, TR ve EN, açık ve koyu temada

#### Bağımlılıklar
Bağımlı: #9

## #11 [Faz 2] Onaya gönderme: onay zinciri üretimi ve onaylayıcı belirleme
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend

#### Amaç
Kayıt onaya gönderildiğinde türüne ve riskine göre onay zincirini kurmak; onaylayıcı belirleme kurallarını ve revizyon kopyasını uygulamak.

#### Okunacak belgeler
- `docs/02-functional-requirements.md`
- `docs/modules/approval-engine.md`
- `docs/modules/change-management.md`
- `docs/04-database-design.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`

#### Kapsam
- `POST /api/changes/{id}/submit`; R5: `BACKOUT_PLAN_REQUIRED`, `CHECKLIST_REQUIRED`
- Zincir: SYSTEM_CHANGE için talep sahibinin yöneticisi → sistem sahibi → (HIGH) SECURITY; ACCESS_REQUEST için hedef kullanıcının yöneticisi → yetkinin sisteminin sahibi → (HIGH) SECURITY (zincir üretici her iki türü destekler)
- Onaylayıcı belirleme (docs/02 'Onaylayıcı belirleme'): üst yöneticiye çıkma, en az iş yükü + alfabetik eşitlik kuralı, R1/R9'a takılanı atlama, `APPROVER_NOT_FOUND`
- Her gönderimde `change_revisions` anlık kopyası (kayıt + tür detayı)
- CHANGE_SUBMITTED olayı (zincirdeki approverId listesiyle)
- Detay ekranında onay zaman çizelgesi bileşeni (Figma: adım sırası, rol, onaylayıcı, durum)
- `allowedActions`: SUBMIT

#### Kapsam dışı
- Karar verme (#12)

#### Kabul kriterleri
- [ ] `@Tag("R5")` pozitif/negatif testleri; `@Tag("R9")` zincir kurulumunda farklı kişi testleri (unit)
- [ ] `mgr1`'in açtığı kayıtta yönetici adımı `dir1`'e çıkıyor; `owner1`'in ERP değişikliğinde sistem sahibi adımı `owner2`'ye düşüyor (IT, docs/14 kurgusu)
- [ ] HIGH riskte 3 adım, diğerlerinde 2 adım oluşuyor
- [ ] Uygun kişi yoksa `APPROVER_NOT_FOUND` (IT)

#### Bağımlılıklar
Bağımlı: #10

## #12 [Faz 2] Onay ve red kararları, onay kutusu ekranı
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
Sırası gelen onaylayıcının veya geçerli vekilinin onay/red vermesini, kural kontrollerini ve onay kutusu ekranını kurmak.

#### Okunacak belgeler
- `docs/02-functional-requirements.md`
- `docs/modules/approval-engine.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`
- `docs/05-ui-ux-guidelines.md`

#### Kapsam
- `POST /api/changes/{id}/approve`, `POST /api/changes/{id}/reject` (gerekçe zorunlu: `REJECT_COMMENT_REQUIRED`), `GET /api/approvals/pending`
- Kurallar: R1 `SELF_APPROVAL_FORBIDDEN` (vekil yoluyla da, hedef kullanıcı dahil), R2 `NOT_YOUR_TURN` / `NOT_STEP_APPROVER`, R9 karar anında `acted_by_id` ile `DUPLICATE_APPROVER`, R10 süresi dolmuş vekâlet `DELEGATION_EXPIRED`, pasif kullanıcı `USER_INACTIVE`
- Vekâlet aktifken hem asıl kişi hem vekil karar verebilir; ikinci karar `CONCURRENT_MODIFICATION` (optimistic locking, `version`)
- Son onayda kayıt APPROVED (CHANGE_APPROVED); red → DRAFT, revizyon +1, açık adımlar VOID (STEP_REJECTED, STEPS_VOIDED, CHANGE_RETURNED_TO_DRAFT)
- Vekâlet tablosunu okuyan `DelegationResolver` (vekâlet oluşturma #13 ile gelir; burada seed'deki vekâletlerle test edilir)
- Ekranlar: Onay kutum (`/approvals`, vekâleten gelenler işaretli, satırdan hızlı onay/red), onay ve gerekçeli red modalları, zaman çizelgesinde karar/yorum/'vekil olarak' bilgisi
- `allowedActions`: APPROVE, REJECT

#### Kapsam dışı
- Risk yükseltme (#14)

#### Kabul kriterleri
- [ ] R1, R2, R9, R10 için `@Tag`'li pozitif/negatif testler (unit + IT)
- [ ] Eşzamanlı iki karardan yalnızca biri geçiyor (IT, iki thread)
- [ ] Red sonrası revizyon 2 zincire baştan giriyor; eski adımlar sayılmıyor
- [ ] docs/modules/approval-engine.md'deki karar ile ilgili kabul kriterleri sağlanıyor

#### Bağımlılıklar
Bağımlı: #11

## #13 [Faz 2] Vekâlet: oluşturma, listeleme, erken bitirme ve ekranı
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
Onaylayıcıların kendi yerlerine süreli vekil atamasını sağlamak.

#### Okunacak belgeler
- `docs/modules/approval-engine.md`
- `docs/02-functional-requirements.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`

#### Kapsam
- `GET/POST /api/delegations`, `DELETE /api/delegations/{id}`
- Kurallar: aynı rol (`DELEGATION_INVALID_ROLE`), ≤ 30 gün (`DELEGATION_TOO_LONG`), kendine değil (`DELEGATION_SELF`), aynı rol için çakışan tarih yok (`DELEGATION_OVERLAP`)
- Olaylar: DELEGATION_CREATED, DELEGATION_ENDED
- Ekran: Vekâletlerim (`/delegations`; aktif, gelecek, süresi dolmuş; verilen/alınan), yeni vekil modalı (Figma)

#### Kapsam dışı
- Süresi dolan vekâletleri kapatan zamanlanmış iş (#17)

#### Kabul kriterleri
- [ ] Tüm vekâlet kuralları için negatif test var (unit + IT)
- [ ] Erken bitirilen vekâletle karar verilemiyor (IT, R10)
- [ ] Yalnızca MANAGER, SYSTEM_OWNER ve SECURITY erişebiliyor

#### Bağımlılıklar
Bağımlı: #12

## #14 [Faz 2] Risk yükseltme ve 30 günü aşan yetki talebi istisnası
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
Sırası gelen onaylayıcının riski yükseltmesini, güvenlik adımı eklenmesini ve süre sınırı istisnasını uygulamak.

#### Okunacak belgeler
- `docs/02-functional-requirements.md`
- `docs/modules/approval-engine.md`
- `docs/modules/access-request.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`

#### Kapsam
- `POST /api/changes/{id}/raise-risk`: yalnızca sırası gelen onaylayıcı/vekil; aynı veya düşük seviye `RISK_DOWNGRADE_FORBIDDEN`
- Yükseltilen değer yeni `risk_floor`; mevcut onaylar korunur; HIGH olursa zincire SECURITY adımı eklenir (STEP_ADDED, RISK_RAISED)
- İstisna: süresi 30 günü aşan ACCESS_REQUEST HIGH'a yükseltilirse kayıt revizyon +1 ile DRAFT, açık adımlar VOID, talep sahibine bildirim olayı (CHANGE_RETURNED_TO_DRAFT reason RISK_RAISED_DURATION)
- Risk yükseltme modalı: istisna durumunda onaylayıcıya önceden uyarı (Figma)
- `allowedActions`: RAISE_RISK

#### Kapsam dışı
- Bildirim gönderiminin kendisi (#18 dinler)
- Yetki talebi oluşturma akışı (#16); istisna testi için kayıt repository fixture'ıyla hazırlanır

#### Kabul kriterleri
- [ ] Yükseltilen risk sonraki revizyonda düşürülemiyor (IT)
- [ ] HIGH'a yükseltmede SECURITY adımı ekleniyor ve en az 3 farklı kişi gerekiyor (R9, IT)
- [ ] 30 günü aşan yetki talebi (repository fixture ile oluşturulmuş) HIGH'a yükseltilince DRAFT'a dönüyor ve eski onaylar sayılmıyor (IT, R11)

#### Bağımlılıklar
Bağımlı: #12

## #15 [Faz 2] Kayıt yaşam döngüsü: onay sonrası düzenleme, iptal, başlatma, sonuç, kapanış, revizyon farkı
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
Onay sonrası süreçleri ve revizyon geçmişini tamamlamak.

#### Okunacak belgeler
- `docs/02-functional-requirements.md`
- `docs/modules/change-management.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`
- `docs/05-ui-ux-guidelines.md`

#### Kapsam
- APPROVED kayıt düzenlenince revizyon +1, DRAFT, onaylar geçersiz (R4); PENDING_APPROVAL'da düzenleme `PENDING_EDIT_FORBIDDEN`
- `cancel`: yalnızca talep sahibi (`CANCEL_FORBIDDEN`), yalnızca DRAFT/PENDING/APPROVED; açık adımlar VOID; CHANGE_CANCELLED
- `start`: yalnızca APPROVED SYSTEM_CHANGE; R3 `APPROVALS_INCOMPLETE`
- `result`: outcome + zorunlu not (R6 `OUTCOME_REQUIRED`) → IMPLEMENTED; `close` → CLOSED
- Planlanan tarihi geçmiş APPROVED kayıtta `plannedAtPassed` ve uyarı
- `GET /api/changes/{id}/revisions` ve `/revisions/diff`
- Ekranlar: kayıt detayında duruma göre aksiyon düğmeleri (`allowedActions`), iptal ve sonuç girişi modalları, revizyon geçmişi ve fark görünümü, outcome rozetleri
- Geçersiz durum geçişlerinde `INVALID_STATE_TRANSITION`

#### Kapsam dışı
- Yetki talebinin otomatik tanımlanması (#16)

#### Kabul kriterleri
- [ ] R3, R4, R6 için `@Tag`'li pozitif/negatif testler
- [ ] Durum diyagramındaki her izinli geçiş için bir test, izinsiz geçişler için `INVALID_STATE_TRANSITION` testi
- [ ] docs/modules/change-management.md kabul kriterlerinin tamamı sağlanıyor
- [ ] Kayıt detayı her durumda yalnızca izinli düğmeleri gösteriyor (Figma durum frame'leri)

#### Bağımlılıklar
Bağımlı: #12

## #16 [Faz 2] Yetki talebi ve otomatik tanımlama
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
ACCESS_REQUEST kaydını, SoD ve süre kurallarını ve son onaydan sonra yetkinin otomatik tanımlanmasını kurmak.

#### Okunacak belgeler
- `docs/modules/access-request.md`
- `docs/02-functional-requirements.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`
- `docs/14-seed-data.md`

#### Kapsam
- `POST /api/access-requests`; risk tabanı yetkinin riski; R11 `DURATION_LIMIT_EXCEEDED`; `PERMISSION_NOT_FOUND`
- Talep anında SoD kontrolü (R8 `SOD_CONFLICT`); hedef kullanıcının aktif ve süresi dolmamış yetkileri dikkate alınır
- Son onayda: SoD yeniden kontrol; çakışma yoksa `user_permissions` kaydı, IMPLEMENTED (SUCCESS) → CLOSED (PERMISSION_GRANTED); çakışma varsa yetki verilmez, FAILED_ROLLED_BACK ve otomatik not (PERMISSION_GRANT_FAILED)
- `GET /api/users/{id}/permissions` (`expiresSoon` 7 gün)
- Ekran: Yeni yetki talebi formu (hedef kullanıcı seçici, yetki ve risk bilgisi, süre sınırı uyarısı, SoD uyarısı, oluşacak zincirin önizlemesi)

#### Kapsam dışı
- REVOKE (#17)

#### Kabul kriterleri
- [ ] R8 ve R11 için `@Tag`'li pozitif/negatif testler
- [ ] emp1 için ERP.PAYMENT_APPROVE talebi SoD çakışmasıyla reddediliyor (docs/14 kurgusu, IT)
- [ ] Onay sırasında çakışma oluşursa kayıt FAILED_ROLLED_BACK ile kapanıyor (IT)
- [ ] Hedef kullanıcı kendi talebini onaylayamıyor (R1, IT)

#### Bağımlılıklar
Bağımlı: #14, Bağımlı: #15

## #17 [Faz 2] REVOKE, süre dolumu işi ve pasif onaylayıcının yeniden atanması
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
Yetkinin erken geri alınmasını, süresi dolan yetki/vekâletlerin kapatılmasını ve pasife alınan onaylayıcının adımlarının yeniden atanmasını kurmak.

#### Okunacak belgeler
- `docs/modules/access-request.md`
- `docs/02-functional-requirements.md`
- `docs/03-technical-architecture.md`
- `docs/11-api-contract.md`
- `docs/12-error-codes.md`
- `docs/13-audit-events.md`

#### Kapsam
- `POST /api/access-revocations`: kapsam kuralları (hedef kullanıcı, yöneticisi, sistem sahibi, SECURITY; ADMIN değil) → `REVOKE_FORBIDDEN`; `PERMISSION_ALREADY_REVOKED`; ACCESS_REVOKE kaydı oluşur, anında CLOSED (PERMISSION_REVOKED)
- Saatlik `@Scheduled` iş: süresi dolan yetkiler (PERMISSION_EXPIRED) ve vekâletler (DELEGATION_EXPIRED); güvence her kullanımda yapılan süre kontrolündedir (R10 `PERMISSION_EXPIRED`)
- `UserDeactivatedEvent` dinleyicisi: bekleyen adımları onaylayıcı belirleme kurallarıyla yeniden atar (STEP_REASSIGNED); uygun kişi yoksa adım bekler ve ADMIN'e bildirim olayı
- Ekran: yetki talebi detayında 'Yetkiyi geri al' düğmesi ve onay penceresi (`allowedActions`: REVOKE_PERMISSION)

#### Kapsam dışı
- Dashboard'daki 'yakında dolacak' kartı (#19)

#### Kabul kriterleri
- [ ] REVOKE kapsam kurallarının her satırı için izinli ve yasak test (IT)
- [ ] Süresi dolmuş yetki ve vekâlet kullanılamıyor (R10, sabit Clock ile IT)
- [ ] Pasife alınan onaylayıcının bekleyen adımı başkasına atanıyor, verilen onaylar korunuyor (IT)

#### Bağımlılıklar
Bağımlı: #16, Bağımlı: #13

## #18 [Faz 2] Uygulama içi bildirimler
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
İş olaylarını alıcısına, kendi dilinde uygulama içi bildirim olarak iletmek.

#### Okunacak belgeler
- `docs/modules/notification.md`
- `docs/04-database-design.md`
- `docs/11-api-contract.md`

#### Kapsam
- Olay dinleyicileri: sıra geldi, red, onay tamamlandı, iptal, yetki tanımlandı, yetki geri alındı, risk yükseltmesiyle taslağa dönüş, adım yeniden atandı, ADMIN'e atanamayan adım
- Bildirim `message_key` + `message_args` saklar; gösterimde alıcının diline çevrilir
- `GET /api/notifications` (`X-Unread-Count`), `POST /api/notifications/{id}/read` (tek tek)
- Üst bardaki zil ve sayaç, açılır liste; `/notifications` sayfası (Figma)

#### Kapsam dışı
- E-posta
- 'Tümünü okundu işaretle'

#### Kabul kriterleri
- [ ] docs/modules/notification.md kabul kriterleri sağlanıyor (IT)
- [ ] Bildirim alıcının seçtiği dilde görünüyor (TR ve EN kullanıcı ile test)
- [ ] Bildirim yalnızca sahibine görünüyor ve okundu işaretlenebiliyor

#### Bağımlılıklar
Bağımlı: #17

## #19 [Faz 2] Dashboard
Milestone: Faz 2 – Onay motoru ve kayıtlar · Etiketler: faz-2, backend, frontend

#### Amaç
Kullanıcının bekleyen işlerini rolüne göre gösteren ana sayfayı kurmak.

#### Okunacak belgeler
- `docs/modules/dashboard.md`
- `docs/11-api-contract.md`
- `docs/05-ui-ux-guidelines.md`

#### Kapsam
- `GET /api/dashboard`: rol bazlı özet (onayımı bekleyenler – vekil olduklarım dahil, açık kayıtlarım, durum sayıları, 7 gün içinde dolacak yetkilerim)
- AUDITOR varyantı: tüm kayıtların durum sayıları, son 90 gün outcome dağılımı, son denetim olayları, kısayollar
- Ekran: EMPLOYEE, MANAGER ve AUDITOR varyantları (Figma), 'Yakında süresi dolacak yetkilerim' kartında 'Geri al' (REVOKE onay penceresi)
- 375 px'te duyarlı dashboard

#### Kapsam dışı
- Raporlar sayfası (Faz 6)

#### Kabul kriterleri
- [ ] Sayılar listelerle tutarlı (IT)
- [ ] Kullanıcı yalnızca yetkili olduğu veriyi görüyor (IT)
- [ ] Kartlardaki 'Geri al' REVOKE açıyor (IT)

#### Bağımlılıklar
Bağımlı: #18

## #20 [Faz 3] Denetim kayıtları ekranı ve kayıt detayındaki Denetim sekmesi
Milestone: Faz 3 – Testler ve denetim · Etiketler: faz-3, backend, frontend

#### Amaç
SECURITY ve AUDITOR için denetim olaylarını filtrelenebilir şekilde göstermek.

#### Okunacak belgeler
- `docs/modules/audit-log.md`
- `docs/13-audit-events.md`
- `docs/05-ui-ux-guidelines.md`

#### Kapsam
- `/audit` ekranı: filtreler (kayıt, kullanıcı, tarih aralığı, işlem), sayfalı tablo, satır detayında eski/yeni değer JSON farkı (offcanvas)
- Kayıt detayında 'Denetim' sekmesi: yalnızca SECURITY ve AUDITOR
- Olay adları mesaj dosyalarında TR/EN karşılıklarıyla

#### Kapsam dışı
Yok

#### Kabul kriterleri
- [ ] Yetkisiz roller ekranı ve sekmeyi göremiyor (IT)
- [ ] Filtreler `GET /api/audit` ile tutarlı
- [ ] Figma ile uyumlu

#### Bağımlılıklar
Bağımlı: #10

## #21 [Faz 3] R1–R11 kural test paketi, izlenebilirlik ve JaCoCo kapısı
Milestone: Faz 3 – Testler ve denetim · Etiketler: faz-3, test, backend

#### Amaç
Her değişmez kural için eksiksiz pozitif/negatif test kümesini tamamlamak ve kapsama kapısını açmak.

#### Okunacak belgeler
- `docs/02-functional-requirements.md`
- `docs/07-test-strategy.md`
- `docs/13-audit-events.md`

#### Kapsam
- Mevcut testleri `@Tag("R*")` açısından gözden geçir; her R kuralı için en az bir pozitif ve bir negatif test (unit ve/veya IT)
- R7: her durum ve yetki değişikliği için doğru denetim olayının yazıldığını doğrulayan IT'ler
- Eşzamanlılık IT'leri (iki karar, iki yetki talebi)
- JaCoCo: unit + IT birleşik veri; `com.muhurdar.service` için satır ve dal ≥ %80 eşiği açılır, altında build kırılır
- İzlenebilirlik tablosunun güncel halini PR açıklamasına yaz (belgeyi sahibi günceller)

#### Kapsam dışı
- E2E (Faz 4)

#### Kabul kriterleri
- [ ] Her R kuralı için `@Tag`'li pozitif ve negatif test var (etiket sayımı PR'da raporlanır)
- [ ] `mvn verify` JaCoCo eşiğiyle yeşil
- [ ] Eşik altına düşüren bir değişiklikte build kırılıyor (yerelde gösterildi)

#### Bağımlılıklar
Bağımlı: #17, Bağımlı: #18

## #22 [Faz 4] E2E: Selenium modülü ve ana akışlar (TR ve EN)
Milestone: Faz 4 – Pipeline, E2E ve deploy · Etiketler: faz-4, test, frontend

#### Amaç
Kullanıcı gözünden ana iş akışlarını headless Selenium ile doğrulamak.

#### Okunacak belgeler
- `docs/07-test-strategy.md`
- `docs/05-ui-ux-guidelines.md`
- `docs/14-seed-data.md`
- Figma: Prototip Akışları sayfası

#### Kapsam
- `e2e/` modülü: headless Chrome, Selenium Manager, sayfa nesneleri; öğeler yalnızca `data-testid` ile bulunur
- Uygulama Compose ile `test` profilinde açılır; her test öncesi `POST /api/test/reset`
- Akışlar: (1) değişiklik aç → R5 hatası → düzelt → gönder; (2) onaylar → risk yükseltme → güvenlik onayı → uygula → sonuç → kapat; (3) red → revizyon 2; (4) yetki talebi → otomatik tanımlama → dashboard'dan geri alma; (5) dil değiştirme; (6) tema değiştirme
- Akış 1 ve 2 hem TR hem EN çalışır
- Başarısız testte ekran görüntüsü kaydı (CI artifact için)

#### Kapsam dışı
- CI entegrasyonu (#23)

#### Kabul kriterleri
- [ ] `mvn -pl e2e verify -Pe2e` Compose açıkken yerelde yeşil
- [ ] Hiçbir seçici metne bağlı değil
- [ ] Akışlar TR ve EN'de geçiyor

#### Bağımlılıklar
Bağımlı: #15, Bağımlı: #17, Bağımlı: #19

## #23 [Faz 4] GitHub Actions ana hattı: build, unit, integration, E2E
Milestone: Faz 4 – Pipeline, E2E ve deploy · Etiketler: faz-4, infra, ci

#### Amaç
Faz 1'de kurulan temel `ci.yml`'ı E2E aşaması, raporlar ve job özetleriyle genişletmek; hata olursa sonraki aşamalar çalışmaz.

#### Okunacak belgeler
- `docs/08-ci-cd-pipeline.md`
- `docs/07-test-strategy.md`
- `docs/15-development-workflow.md`

#### Kapsam
- Mevcut `ci.yml`'a e2e job'ı (Compose ile uygulama, `test` profili); build JAR'ı artifact olarak sonraki job'lara aktarılır; job'lar `needs` ile bağlı; integration job'ında JaCoCo eşiği
- Maven önbelleği
- Artifact'lar: surefire/failsafe raporları, JaCoCo HTML, E2E ekran görüntüleri
- Test özeti job özetine (step summary) yazılır
- Agent ve deploy job'ları için yer tutucu yok; sonraki issue'lar ekler
- README'ye CI rozeti

#### Kapsam dışı
- Deploy (#24)
- Agent job'ları (Faz 5-6)

#### Kabul kriterleri
- [ ] Kasıtlı kırık bir test sonraki job'ları durduruyor (deneme PR'ında gösterildi)
- [ ] PR'da tüm job'lar çalışıyor, raporlar artifact olarak indirilebiliyor
- [ ] Sahibi `main` için dal korumasını bu job'ları zorunlu yaparak açabiliyor (gerekli job adları PR'da listelendi)

#### Bağımlılıklar
Bağımlı: #22

## #24 [Faz 4] Deploy: GHCR imajı, Render deploy hook ve health check
Milestone: Faz 4 – Pipeline, E2E ve deploy · Etiketler: faz-4, infra, ci

#### Amaç
Tüm testler geçtiğinde main'deki kodu Render'a (Neon veritabanıyla) otomatik deploy etmek.

#### Okunacak belgeler
- `docs/08-ci-cd-pipeline.md`
- `docs/03-technical-architecture.md`

#### Kapsam
- Deploy job'ı: yalnızca `main`, önceki tüm job'lar yeşil; Build JAR'ından imaj, `ghcr.io/<owner>/muhurdar:<sha>` etiketi, `GITHUB_TOKEN` ile push
- Render deploy hook'u (`RENDER_DEPLOY_HOOK`) imaj adresiyle çağrılır
- Health check: `/actuator/health` yeniden denemeli, toplam zaman aşımı ≥ 3 dk
- `prod` profili: veritabanı bağlantısı ortam değişkenlerinden, springdoc kapalı
- README'ye sahibinin yapacağı tek seferlik adımlar: Render servisi (imajdan), Neon veritabanı, ortam değişkenleri, secret'lar

#### Kapsam dışı
- Demo verisi (#25)

#### Kabul kriterleri
- [ ] PR'larda deploy job'ı çalışmıyor
- [ ] main'de başarılı hat sonunda health check `UP` görüyor (sahibi hesapları kurduktan sonra)
- [ ] Hiçbir secret repoya yazılmadı

#### Bağımlılıklar
Bağımlı: #23

## #25 [Faz 4] Demo profili: örnek kayıtlar, demo girişi ve gece sıfırlaması
Milestone: Faz 4 – Pipeline, E2E ve deploy · Etiketler: faz-4, backend, ci

#### Amaç
Herkese açık canlı demoyu dolu veriyle ve güvenli şekilde sunmak.

#### Okunacak belgeler
- `docs/14-seed-data.md`
- `docs/06-authentication-authorization.md`
- `docs/08-ci-cd-pipeline.md`

#### Kapsam
- SeedService demo/dev seti: docs/14'teki ~25 örnek kayıt; tarihler son 60 güne yayılır; her kayıt için uygun onay adımları, denetim olayları ve bildirimler
- Demo hesap kilitleri (parola/rol/bilgi değişikliği kapalı) ve IP hız sınırı uçtan uca doğrulanır
- `.github/workflows/demo-reset.yml`: her gece 03:00 Europe/Istanbul (00:00 UTC); JAR'ı `--muhurdar.seed.reset=true` ile `NEON_DATABASE_URL`'e karşı çalıştırır

#### Kapsam dışı
Yok

#### Kabul kriterleri
- [ ] dev profilinde dashboard ve raporlar dolu görünüyor
- [ ] Gece sıfırlaması `workflow_dispatch` ile elle tetiklenince başarıyla tamamlanıyor
- [ ] Örnek kayıtlar tüm R kurallarına uyuyor (Oracle öncesi basit tutarlılık testi)

#### Bağımlılıklar
Bağımlı: #24

## #26 [Faz 5] Ajan modülü: senaryo biçimi, Executor ve Replay
Milestone: Faz 5 – AI test ajanı · Etiketler: faz-5, agent

#### Amaç
AI ajanın temelini kurmak: senaryoları API üzerinde test kullanıcılarıyla çalıştıran Executor ve kaydedilmiş saldırıları oynatan Replay.

#### Okunacak belgeler
- `docs/09-ai-test-agent.md`
- `docs/11-api-contract.md`
- `docs/14-seed-data.md`
- `docs/02-functional-requirements.md`

#### Kapsam
- `agent/` modülü; senaryo JSON biçimi (docs/09 adım biçimi + senaryo adı, hedef kural, beklenen sonuç)
- Executor: HTTP Basic ile test kullanıcıları, izinli API yolları listesi, senaryo başına ≤ 15 adım, koşu başına ≤ 20 senaryo; her senaryodan önce `POST /api/test/reset`; önceki adım yanıtlarından değişken (ör. oluşan kayıt id'si) aktarımı
- Replay: `agent/scenarios/` altındaki kayıtlı senaryoları oynatır; R1–R11 için en az birer elle yazılmış saldırı senaryosu
- Çıktı: JSON + Markdown koşu raporu (`target/agent-report/`)
- `mvn -pl agent exec:java -Dagent.profile=test` ile çalışır

#### Kapsam dışı
- Oracle (#27)
- LLM (#28)

#### Kabul kriterleri
- [ ] İzinli olmayan yol veya adım sınırı aşımı senaryoyu reddediyor (unit)
- [ ] R1–R11 replay senaryoları normal uygulamaya karşı çalışıp raporlanıyor
- [ ] Senaryolar birbirinden yalıtılmış (reset doğrulaması)

#### Bağımlılıklar
Bağımlı: #21

## #27 [Faz 5] Oracle: bağımsız R1–R11 kontrolleri
Milestone: Faz 5 – AI test ajanı · Etiketler: faz-5, agent

#### Amaç
Her adımdan sonra kuralların ihlal edilip edilmediğine veritabanı üzerinden bağımsız olarak karar veren Oracle'ı yazmak.

#### Okunacak belgeler
- `docs/09-ai-test-agent.md`
- `docs/02-functional-requirements.md`
- `docs/04-database-design.md`
- `docs/13-audit-events.md`

#### Kapsam
- Oracle, uygulamanın servis kodunu kullanmaz; doğrudan JDBC ile salt okunur sorgular çalıştırır
- Her kural için bir kontrol: R1 kendi kaydına karar, R2 sıra atlama, R3 onaysız başlama, R4 eski revizyon onayı, R5 eksik planla gönderim, R6 outcome'suz kapanış, R7 olaysız durum/yetki değişikliği, R8 çakışan yetkiler, R9 tekrarlanan karar veren / HIGH'da < 3 kişi, R10 süresi dolmuşla işlem, R11 süre sınırı
- İhlal modeli: kural, ilgili kayıt, adım, kanıt sorgusu sonucu
- Normal koşu kriteri: tek ihlal → çıkış kodu ≠ 0

#### Kapsam dışı
Yok

#### Kabul kriterleri
- [ ] Her kontrol için, veritabanına elle ihlal yazılarak tetiklenen unit/IT testi var
- [ ] Normal uygulamada R1–R11 replay senaryolarının hepsinde 0 ihlal
- [ ] Oracle modülünde `com.muhurdar.service` paketine bağımlılık yok (ArchUnit veya Maven bağımlılık kontrolü)

#### Bağımlılıklar
Bağımlı: #26

## #28 [Faz 5] LlmClient, Gemini, Planner ve Reporter
Milestone: Faz 5 – AI test ajanı · Etiketler: faz-5, agent

#### Amaç
Gereksinimleri ve API tanımını okuyup yeni saldırı senaryoları üreten Planner ile ihlalleri açıklayan Reporter'ı Gemini üzerinden kurmak.

#### Okunacak belgeler
- `docs/09-ai-test-agent.md`
- `docs/11-api-contract.md`
- `docs/02-functional-requirements.md`
- `docs/12-error-codes.md`

#### Kapsam
- `llm` modülünde `LlmClient` arayüzü ve Gemini uygulaması (docs/03; app ve agent kullanır); anahtar `GEMINI_API_KEY`; zaman aşımı ve yeniden deneme; ücretsiz katman hız sınırına saygı
- Planner: kurallar + OpenAPI (`/v3/api-docs`) + seed özeti → senaryo JSON'u; JSON şemasıyla doğrulama, geçersizse tekrar isteme (en fazla 2)
- Reporter: ihlal adımları, ilgili loglar ve olası neden → Markdown rapor bölümü
- LLM erişilemezse: Replay çalışır, raporda keşif aşamasının atlandığı açıkça yazar
- Testler için sahte `LlmClient` (sabit yanıtlar)

#### Kapsam dışı
- Fault lab (Faz 6)

#### Kabul kriterleri
- [ ] Sahte LLM ile planner → executor → oracle → reporter zinciri uçtan uca çalışıyor (unit/IT)
- [ ] Geçersiz LLM çıktısı reddediliyor ve yeniden isteniyor
- [ ] Anahtar yokken koşu Replay ile tamamlanıyor ve rapor bunu belirtiyor

#### Bağımlılıklar
Bağımlı: #27

## #29 [Faz 5] CI: agent-normal job'ı
Milestone: Faz 5 – AI test ajanı · Etiketler: faz-5, agent, ci

#### Amaç
Ajanı CI içinde normal profilde çalıştırmak; ihlal bulunursa deploy'u durdurmak.

#### Okunacak belgeler
- `docs/08-ci-cd-pipeline.md`
- `docs/09-ai-test-agent.md`

#### Kapsam
- E2E'den sonra, deploy'dan önce `agent-normal` job'ı: Compose ile uygulama (`test` profili), Replay + Planner, Oracle
- `GEMINI_API_KEY` secret'ı; yoksa job Replay ile devam eder
- Ajan raporu artifact ve step summary
- Deploy job'ının `needs` listesine eklenir

#### Kapsam dışı
Yok

#### Kabul kriterleri
- [ ] Kasıtlı bir kural ihlali (deneme dalında) job'ı kırıyor ve deploy çalışmıyor
- [ ] Normal main'de job yeşil, rapor indirilebiliyor

#### Bağımlılıklar
Bağımlı: #28, Bağımlı: #24

## #30 [Faz 6] Fault lab: bilinçli hatalar, ajan karnesi ve agent-faultlab job'ı
Milestone: Faz 6 – Fault lab, analiz ve raporlar · Etiketler: faz-6, backend, agent, ci

#### Amaç
Ajanın gerçekten hata bulabildiğini ölçmek için yalnızca faultlab profilinde açılan 5 bilinçli hatayı eklemek ve karneyi üretmek.

#### Okunacak belgeler
- `docs/09-ai-test-agent.md`
- `docs/08-ci-cd-pipeline.md`
- `docs/02-functional-requirements.md`

#### Kapsam
- 5 hata, yalnızca `faultlab` profilinde etkin (`@Profile` ile değiştirilen bileşenler veya profil bayrakları): vekil ile kendi kaydını onaylama (R1), adım sırası kontrolü kapalı (R2), onay sonrası düzenleme onayları sıfırlamıyor (R4), eşzamanlı yetki talebinde SoD kaçağı (R8), süresi dolmuş vekâlet kabul ediliyor (R10)
- Normal profillerde bu kod yollarının hiç etkin olmadığını doğrulayan test
- Karne: hata, ihlal, bulundu mu, deneme (bulunana kadarki senaryo sayısı); Markdown + JSON
- `agent-faultlab` CI job'ı: ≥ 4/5 yakalanmazsa veya koşu eksikse kırılır; karne artifact ve step summary; deploy `needs` listesine eklenir

#### Kapsam dışı
Yok

#### Kabul kriterleri
- [ ] Normal profilde 5 hatanın hiçbiri tetiklenemiyor (IT)
- [ ] Faultlab koşusunda karne üretiliyor ve ≥ 4/5 yakalanıyor
- [ ] Karne CI artifact'ı olarak indirilebiliyor

#### Bağımlılıklar
Bağımlı: #29

## #31 [Faz 6] Test Analyst: eksik test raporu
Milestone: Faz 6 – Fault lab, analiz ve raporlar · Etiketler: faz-6, test, agent

#### Amaç
Mevcut testleri inceleyip eksik test durumlarını raporlayan bileşeni yazmak.

#### Okunacak belgeler
- `docs/09-ai-test-agent.md`
- `docs/07-test-strategy.md`

#### Kapsam
- Girdi: test sınıf/metot adları ve `@Tag("R*")` etiketleri, JaCoCo XML raporu, R1–R11
- Java tarafı: kural × seviye izlenebilirlik matrisi; pozitif/negatif eksikleri; kapsanmayan dalların servis metotlarıyla eşlenmesi
- LLM: boşluklar için önerilen test senaryoları (ad, adımlar, beklenen sonuç)
- Çıktı: `test-gap-report.md` ve matris; LLM yoksa yalnızca Java çıktısı
- agent-normal job'ında çalışır, build'i kırmaz; artifact olarak yüklenir

#### Kapsam dışı
Yok

#### Kabul kriterleri
- [ ] Bilinçli olarak etiketi kaldırılmış bir testte rapor ilgili kuralı eksik gösteriyor
- [ ] Rapor CI artifact'ı olarak indirilebiliyor
- [ ] LLM yokken de rapor üretiliyor

#### Bağımlılıklar
Bağımlı: #29

## #32 [Faz 6] Raporlar: özet, grafikler ve CSV
Milestone: Faz 6 – Fault lab, analiz ve raporlar · Etiketler: faz-6, backend, frontend

#### Amaç
SECURITY ve AUDITOR için süreç metriklerini ve CSV dışa aktarımı sunmak.

#### Okunacak belgeler
- `docs/modules/reporting.md`
- `docs/11-api-contract.md`
- `docs/05-ui-ux-guidelines.md`

#### Kapsam
- `GET /api/reports/summary` (tarih aralığı): ortalama onay süresi, red oranı, outcome dağılımı, duruma göre sayılar
- `GET /api/reports/changes.csv` (aynı aralık): UTF-8 BOM, `;` ayraç; `=`, `+`, `-`, `@`, sekme ve CR ile başlayan hücreler formül enjeksiyonuna karşı kaçışlanır
- `/reports` ekranı: KPI kartları, çubuk/çizgi grafik, tarih filtresi, CSV indir (Figma)

#### Kapsam dışı
Yok

#### Kabul kriterleri
- [ ] CSV formül enjeksiyonuna karşı güvenli (unit)
- [ ] Özet ve CSV aynı aralığı kullanıyor (IT)
- [ ] Yalnızca SECURITY ve AUDITOR erişebiliyor (IT)

#### Bağımlılıklar
Bağımlı: #21

## #33 [Faz 6] Plan kalite incelemesi (AI backout uyarıları)
Milestone: Faz 6 – Fault lab, analiz ve raporlar · Etiketler: faz-6, backend, agent

#### Amaç
Sistem değişikliğinin backout planındaki eksikleri kullanıcıya engelleyici olmayan uyarılar olarak göstermek.

#### Okunacak belgeler
- `docs/09-ai-test-agent.md`
- `docs/11-api-contract.md`
- `docs/05-ui-ux-guidelines.md`

#### Kapsam
- Uygulamada, `llm` modülündeki `LlmClient`'ı kullanan `PlanReviewService`: adımlar ve backout planı → uyarı listesi (`planWarnings`)
- Sonuç önbelleğe alınır; içerik değişince yeniden üretilir; LLM yoksa veya hata verirse boş liste ve log
- Form ve detayda AI uyarı kartı (Figma)
- Uyarılar hiçbir işlemi engellemez

#### Kapsam dışı
Yok

#### Kabul kriterleri
- [ ] LLM kapalıyken akışlar etkilenmiyor (IT)
- [ ] Sahte LLM ile uyarılar kartta görünüyor
- [ ] Uyarılar TR/EN arayüzde doğru başlıkla gösteriliyor

#### Bağımlılıklar
Bağımlı: #28
