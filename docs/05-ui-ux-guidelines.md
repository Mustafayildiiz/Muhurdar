---
title: "UI/UX Kuralları"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# UI/UX Kuralları

## Tasarım kaynağı
Ekranlar, [[Mühürdar/docs/prompts/00-figma-design|Figma Arayüz Tasarımı]] promptuyla Figma'da tasarlanır. Kodlama Figma'daki bileşenlere ve `data-testid` katman adlarına uyar; tasarım ile bu belge çelişirse bu belge geçerlidir.

Figma dosyası: [Mühürdar UI](https://www.figma.com/design/ME2arDzKycf03Ct0fjQl3j). Dosyanın "Geliştirici Notları" sayfasındaki ekran, rol, `data-testid`, Bootstrap eşlemesi ve token bilgileri aşağıdaki bölümlere kopyalanmıştır; Figma erişimi olmadan da bu belge yeterlidir. Figma görsel ayrıntı (yerleşim, boşluk) için başvuru kaynağıdır.

## İlkeler
- Açık ve koyu tema, Bootstrap 5 (`data-bs-theme`), sabit sol menü ve üst bar
- Tema seçimi Açık / Koyu / Sistem; varsayılan Sistem. Seçici üst barda dil seçicinin yanında (simge düğmeleri, `aria-label` ve araç ipucu ile), kullanıcı menüsünde ve giriş ekranındadır
- Tema tercihi kullanıcı profilinde saklanır. Giriş ekranında seçim yapıldıysa girişte profile yazılır; yapılmadıysa profildeki değer uygulanır. Demo hesaplarında tercih yalnızca çerezde tutulur
- Renkler yalnızca tema değişkenlerinden gelir; bileşenlere sabit renk kodu yazılmaz
- Ana renk koyu petrol yeşili (açık temada `#10453D`, koyu temada `#7AADA1`), griler nötrdür
- Arayüz Türkçe ve İngilizce; üst barda dil seçici (TR / EN), varsayılan TR
- Hiçbir arayüz metni şablona sabit yazılmaz; tümü `messages_tr` / `messages_en` dosyalarındadır
- Tarih ve saat Europe/Istanbul saat diliminde, seçili dilin biçiminde gösterilir
- Her kayıtta durum rozeti, risk rozeti ve onay zaman çizelgesi bulunur
- Üst barda kayıt no veya başlık araması bulunur
- Durum, risk ve outcome yalnızca renkle gösterilmez: renk, ikon ve metin birlikte kullanılır
- Etkileşimli her öğede görünür odak halkası bulunur (WCAG 2.2 AA)

## Durum renkleri
| Durum | Renk |
|---|---|
| DRAFT | gri |
| PENDING_APPROVAL | sarı |
| APPROVED | mavi |
| IN_PROGRESS | mor |
| IMPLEMENTED | turkuaz |
| CLOSED | yeşil |
| CANCELLED | koyu gri |

## Sonuç (outcome) rozetleri
| Outcome | Renk |
|---|---|
| SUCCESS | yeşil |
| PARTIAL | turuncu |
| FAILED_ROLLED_BACK | kırmızı |

## Risk rozetleri
| Risk | Renk |
|---|---|
| LOW | adaçayı yeşili |
| MEDIUM | amber |
| HIGH | bordo |

## Biçimler
- Tarih ve saat: TR `13.12.2026 14:30`, EN `Dec 13, 2026 2:30 PM`
- Kayıt numarası arayüzde tür önekiyle gösterilir: `CHG-` (SYSTEM_CHANGE), `ACR-` (ACCESS_REQUEST), `RVK-` (ACCESS_REVOKE), ardından `changes.id`. Önek yalnızca gösterimdir; yeni sütun gerekmez.

## Sayfalar
| Sayfa | Yol |
|---|---|
| Giriş (demo profilinde demo hesap listesi) | /login |
| Dashboard | / |
| Kayıtlarım | /changes |
| Yeni sistem değişikliği | /changes/new |
| Yeni yetki talebi | /access-requests/new |
| Kayıt detayı | /changes/{id} |
| Onay kutum | /approvals |
| Vekâletlerim | /delegations |
| Bildirimler | /notifications |
| Raporlar | /reports |
| Denetim kayıtları | /audit |
| Kullanıcılar | /admin/users |
| Roller | /admin/roles |
| Hedef sistemler ve yetkiler | /admin/systems |
| SoD kuralları | /admin/sod-rules |

## Menü (ADMIN ve AUDITOR)
- ADMIN: Dashboard, Bildirimler, Yönetim (Kullanıcılar, Roller, Hedef sistemler, SoD kuralları)
- AUDITOR: Dashboard, Bildirimler, Raporlar, Denetim kayıtları

## Duyarlı tasarım
| Genişlik | Kural |
|---|---|
| 1440 | Birincil tasarım |
| 1024 | Sol menü daraltılmış |
| 768 | İkincil tablo sütunları gizlenir, bölümler alt alta dizilir |
| 375 | Yalnızca giriş, dashboard ve onay kutum; tablolar kart listesine döner |

## Bileşenler
Standart Bootstrap 5 bileşenleri kullanılır. İki birleşik kalıp vardır, çünkü Bootstrap'te hazır karşılıkları yoktur: onay zaman çizelgesi (`list-group` + `badge` + dikey çizgi) ve revizyon fark görünümü (iki sütun ve satır vurgusu).

## Test edilebilirlik
Selenium için etkileşimli her öğede `data-testid` bulunur. Testler metne değil `data-testid`'ye bağlıdır; böylece dil değişse de kırılmaz.

## Ekran ve data-testid kataloğu
Katman adları koddaki `data-testid` değerleridir. `{id}` kayıt veya satır kimliği, `{role}` rol adı (küçük harf), `{n}` adım sırasıdır; `*` bir değer ailesini gösterir (ör. `radio-outcome-success`). Her ekranda ortak öğeler: sol menü `nav-*` (ör. `nav-dashboard`, `nav-changes`, `nav-approvals`), üst bar `btn-menu`, `input-global-search`, `btn-lang-tr`, `btn-lang-en`, `btn-theme-light`, `btn-theme-dark`, `btn-theme-system`, `btn-notifications`, `menu-user`; kullanıcı menüsü ve giriş ekranında `radio-theme-light|dark|system`.

| Ekran | Yol | Gerekli rol | Ana data-testid |
|---|---|---|---|
| 01 Giriş (normal, hatalı, demo) | /login | Anonim | input-username, input-password, btn-login, btn-lang-tr, btn-lang-en, alert-login-error, demo-account-{role}, btn-fill, alert-demo-reset |
| 02 Dashboard | / | Tüm roller; içerik role göre | card-status-counts, tbl-pending-approvals, tbl-proxies, tbl-open-records, tbl-expiring-permissions, btn-revoke-permission-{id}, btn-new-change, btn-new-access-request, btn-open-approvals; AUDITOR: card-outcome-distribution, tbl-recent-audit, link-reports, link-audit |
| 03 Kayıtlarım | /changes | EMPLOYEE, MANAGER, SYSTEM_OWNER, SECURITY | tbl-changes, row-change-{id}, select-filter-status, select-filter-type, select-filter-risk, input-filter-from, input-filter-to, btn-apply-filters, chip-filter-*, btn-clear-filters, pagination, empty-state |
| 04 Yeni sistem değişikliği | /changes/new | EMPLOYEE, MANAGER, SYSTEM_OWNER, SECURITY | input-title, textarea-description, select-target-system, textarea-steps, textarea-backout-plan, checkbox-list-checklist, btn-add-item, input-planned-at, select-risk, card-ai-review, alert-submit-error, btn-save-draft, btn-submit, btn-cancel-form |
| 05 Yeni yetki talebi | /access-requests/new | EMPLOYEE, MANAGER, SYSTEM_OWNER, SECURITY | user-picker-target, select-permission, input-duration, select-risk, textarea-justification, alert-sod-conflict, timeline-preview, btn-save-draft, btn-submit |
| 06 Kayıt detayı ve modallar | /changes/{id} | İlgili kişiler (rol matrisi dipnot 4); SECURITY ve AUDITOR salt okunur; Denetim sekmesi yalnızca SECURITY ve AUDITOR | badge-status, badge-risk, badge-outcome, tab-info, tab-revisions, tab-audit, approval-step-{n}, btn-submit, btn-edit, btn-cancel, btn-approve, btn-reject, btn-raise-risk, btn-start, btn-result, btn-close, btn-revoke, btn-view-diff, modal-approve, modal-reject, input-reject-reason, modal-raise-risk, select-new-risk, modal-cancel, modal-result, radio-outcome-*, input-result-note, modal-revoke, btn-*-confirm, btn-modal-cancel, alert-api-error, toast-success |
| 07 Onay kutum | /approvals | MANAGER, SYSTEM_OWNER, SECURITY (ve geçerli vekiller) | tbl-approvals, tbl-approvals-delegated, row-approval-{id}, btn-approve-{id}, btn-reject-{id}, empty-state |
| 08 Vekâletlerim | /delegations | MANAGER, SYSTEM_OWNER, SECURITY | tbl-delegations-active, tbl-delegations-future, tbl-delegations-expired, btn-new-delegation, modal-delegation, user-picker-delegate, input-delegation-start, input-delegation-end, btn-delegation-confirm, btn-cancel-delegation-{id} |
| 09 Bildirimler | /notifications | Tüm roller | notification-item-{id}, dropdown-notifications, link-all-notifications, pagination, empty-state |
| 10 Raporlar | /reports | SECURITY, AUDITOR | input-report-from, input-report-to, btn-apply-filters, btn-export-csv, card-kpi-*, card-chart-outcome, card-chart-approval-time |
| 11 Denetim | /audit | SECURITY, AUDITOR | input-filter-record, select-filter-user, select-filter-action, input-filter-from, input-filter-to, tbl-audit, btn-audit-detail-{id}, offcanvas-audit-diff, btn-offcanvas-close, pagination |
| 12 Admin · Kullanıcılar | /admin/users | ADMIN (SECURITY ve AUDITOR listeyi salt okunur görür) | tbl-users, btn-new-user, btn-edit-user-{id}, input-full-name, input-username, input-password, select-manager, checkbox-role-{role}, select-locale, radio-status-active, radio-status-passive, btn-save-user, alert-api-error, alert-demo-locked |
| 12 Admin · Roller | /admin/roles | ADMIN | tbl-role-matrix, link-role-users-{role}, alert-self-role |
| 12 Admin · Sistemler | /admin/systems | ADMIN | tbl-systems, btn-new-system, btn-system-permissions-{id}, tbl-permissions, input-permission-code, input-permission-description, select-permission-risk, btn-add-permission |
| 12 Admin · SoD kuralları | /admin/sod-rules | ADMIN | tbl-sod-rules, select-sod-first, select-sod-second, btn-add-sod-rule, btn-delete-sod-rule-{id} |
| 13 Hata sayfaları | 403 / 404 / 500 | Herkes | error-state, error-code, btn-go-home |

Listede olmayan yeni bir etkileşimli öğe gerekirse aynı kalıpla ad verilir: `<öğe türü>-<anlam>` (ör. `btn-`, `input-`, `select-`, `textarea-`, `checkbox-`, `radio-`, `tbl-`, `row-`, `modal-`, `alert-`, `card-`, `link-`), küçük harf ve tire ile; PR açıklamasında belirtilir.

## Bootstrap 5 eşlemesi
| Tasarım bileşeni | Bootstrap 5 | Not |
|---|---|---|
| btn, btn-icon | `.btn`, `.btn-primary` / `secondary` / `outline` / `danger` / `link` | Odak: 2 px dış çizgi (`--md-border-focus`). Yükleniyor: `.spinner-border-sm` |
| field, checkbox, radio, checkbox-list | `.form-control`, `.form-select`, `.form-check` | Hata: `.is-invalid` + `.invalid-feedback` (ikon + metin) |
| user-picker, duration-picker, datetime-picker | `.input-group`, `.dropdown`, `.btn-group` | Süre sınırı sunucuda da doğrulanır (R11) |
| badge-status / outcome / risk | `.badge` | Her rozet renk + ikon + metin taşır. Tür ve rol göstergeleri rozet değildir: yalnızca ikon + metin |
| sidebar, topbar | `.navbar`, `.nav`, `.offcanvas` | ≥1200 açık menü, 1024 daraltılmış, ≤768 offcanvas (`btn-menu`) |
| table, pagination, filter-chip | `.table`, `.pagination`, `.badge` | 20 kayıt/sayfa; sıralama ikonu yalnızca etkin sütunda, sıralanabilir sütunlarda `aria-sort`; 768'de ikincil sütunlar `.d-none`, 375'te kart listesi |
| modal-*, offcanvas-audit-diff | `.modal`, `.offcanvas` | Red gerekçesi ve sonuç notu zorunlu |
| alert, toast, alert-api-error | `.alert`, `.toast` | API hatası: başlık + kullanıcı mesajı + hata kodu |
| approval-step, revision-divider (birleşik) | `.list-group` + `.badge` + dikey çizgi | Onay sırası, VOID ve vekil durumu gösterilir |
| diff-view (birleşik) | iki sütunlu `.table` / `pre` | − / + işareti renge ek olarak kullanılır |
| card-chart-bar / line | `.card` + Chart.js | Değer etiketleri grafikte yazılı |

## Tasarım token'ları
CSS değişkenleri `--md-` önekiyle tanımlanır ve Bootstrap değişkenlerine bağlanır; `data-bs-theme="light|dark"` ile değişir. Varsayılan tema Sistem (`prefers-color-scheme`); öznitelik ilk boyamadan önce ayarlanır (sayfa yanıp sönmez).

**Tipografi:** IBM Plex Sans; kayıt no, kod ve JSON için IBM Plex Mono.

| Stil | Boyut / satır | Ağırlık |
|---|---|---|
| display/h1 | 28 / 36 | 600 |
| heading/h2 | 22 / 30 | 600 |
| heading/h4 | 16 / 24 | 600 |
| body/default | 14 / 22 | 400 |
| body/strong | 14 / 22 | 600 |
| body/small | 12 / 18 | 400 |
| body/small-strong | 12 / 18 | 600 |
| button/default | 14 / 20 | 500 |
| table/header | 12 / 16 | 600 |
| table/cell | 13 / 20 | 400 |
| mono/small | 12 / 18 (Mono) | 400 |
| mono/strong | 13 / 20 (Mono) | 500 |

**Boşluk (`--md-space-0…8`):** 0, 4, 8, 12, 16, 24, 32, 48, 64 px. **Köşe (`--md-radius-*`):** none 0, sm 4, md 6, lg 8, xl 12, pill 999. **Gölge:** sm `0 1px 2px #17171414`, md `0 4px 12px #1717141A`, lg `0 12px 32px #17171429`. **Odak halkası:** 2 px yüzey rengi + 4 px `--md-border-focus`. **Izgara:** 12 sütun; kenar/oluk 1440: 60/24, 1024: 32/24, 768: 24/16, 375: 16/8.

| Token | Açık | Koyu |
|---|---|---|
| bg-body | #f6f6f4 | #111110 |
| bg-surface | #ffffff | #191918 |
| bg-muted | #eeeeeb | yüzeyin bir ton açığı |
| text-primary | #191917 | #ecece6 |
| text-secondary | #52524c | #bfbfb7 |
| text-muted | #64645d | #a4a49c |
| text-inverse | #ffffff | #06231f |
| border-default | #e2e2dd | #3a3a36 |
| border-strong | #86867f | #6b6b64 |
| border-focus | #2b6b5f | brand-primary |
| brand-primary | #10453d | #7aada1 |
| brand-primary-text | #1a574c | #acccc4 |
| brand-primary-subtle | #edf4f2 | #172b26 |
| brand-primary-border | #acccc4 | brand-primary-text'in koyu tonu |

**Durum, outcome, risk ve geri bildirim renkleri** (`--md-<grup>-<ad>-fg|bg|border`, açık tema):

| Ad | fg | bg | border |
|---|---|---|---|
| status-draft | #3d3d38 | #eeeeeb | #cbcbc4 |
| status-pending | #5c4600 | #f6ecc6 | #d9bd57 |
| status-approved | #2c4590 | #e5e9f8 | #a3b1e0 |
| status-in-progress | #5a3a6e | #ece5f0 | #b9a3c6 |
| status-implemented | #00687a | #d9f3f5 | #5fd0dc |
| status-closed | #216b2c | #ddf1e0 | #8aca93 |
| status-cancelled | #ffffff | #3d3d38 | #3d3d38 |
| outcome-success | #216b2c | #ddf1e0 | #8aca93 |
| outcome-partial | #80400d | #f7e3d1 | #e0a06a |
| outcome-failed | #932a1d | #f6ded9 | #de948a |
| risk-low | #515f40 | #ecf0e6 | #b3bfa0 |
| risk-medium | #674900 | #faf0d8 | #cfa04a |
| risk-high | #732640 | #f4e6e9 | #c98296 |
| feedback-success | #216b2c | #ddf1e0 | #8aca93 |
| feedback-warning | #5c4600 | #f6ecc6 | #d9bd57 |
| feedback-danger | #932a1d | #f6ded9 | #de948a |
| feedback-info | #2c4590 | #e5e9f8 | #a3b1e0 |

Koyu temada bu ailelerde açık temanın `border` değeri `fg`, `fg` değeri `border` olur; `bg` koyu bir tondur. Figma'dan okunan koyu `bg` değerleri: status-implemented #072c33, risk-medium #2e2310, outcome-failed #361916, outcome-success #122a18; `danger-solid` #e88b7f. Diğer koyu `bg` değerleri Figma "color" koleksiyonunun Dark modundadır; erişim yoksa aynı tonun %15-20 parlaklıkta koyusu kullanılır ve metin kontrastı AA olmalıdır.

**Diğer:** SVG favicon koyu sekme çubuğunda okunması için `prefers-color-scheme` ile açık tonu kullanır. 380 px altında yer kalmazsa tema düğmeleri tek düğmeye iner, seçenekler açılır listede gösterilir. Tema düğmelerinin `aria-label` ve araç ipucu metinleri: "Açık tema / Koyu tema / Sistem teması" (EN "Light theme / Dark theme / System theme").
