---
title: "Seed Verisi"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-22
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Seed Verisi

Tüm veri kurgusaldır. Kurgusal şirket: **Atlas Teknoloji A.Ş.** Gerçek kişi, şirket veya sistemle benzerlik amaçlanmamıştır.

## Yükleme
- Seed, profile göre çalışan bir Java `SeedService` ile yüklenir; SQL dosyası değildir, çünkü tarihler `Clock`'a göre göreli hesaplanır (ör. "5 gün sonra dolacak").
- `test`: Temel set (kullanıcılar, sistemler, yetkiler, SoD, başlangıç yetkileri, vekâletler). Kayıt yoktur. `POST /api/test/reset` bu sete döndürür.
- `dev` ve `demo`: Temel set + aşağıdaki örnek kayıtlar.
- `prod` tek başına seed yüklemez. Canlı demo `prod,demo` profilleriyle çalışır.
- Gece sıfırlama: GitHub Actions, uygulama JAR'ını `--muhurdar.seed.reset=true` argümanıyla Neon veritabanına karşı tek seferlik çalıştırır. Uygulama tüm tabloları boşaltır, demo setini yükler ve kapanır.

## Parolalar
- `dev` ve `test`: Tüm kullanıcıların parolası `application-dev.yml` / `application-test.yml` içindeki `muhurdar.seed.password` değeridir (test değeri: `Muhurdar123`).
- `demo`: Tüm demo hesaplarının parolası `DEMO_PASSWORD` ortam değişkeninden gelir; koda ve repoya yazılmaz. Demo kullanıcılarında `is_demo = true`.

## Kullanıcılar ve hiyerarşi
| Kullanıcı | Ad Soyad | Rol | Yöneticisi | Dil |
|---|---|---|---|---|
| dir1 | Selin Aydın | MANAGER | — (en üst) | tr |
| mgr1 | Burak Demir | MANAGER | dir1 | tr |
| mgr2 | Elif Kaya | MANAGER | dir1 | en |
| emp1 | Can Yılmaz | EMPLOYEE | mgr1 | tr |
| emp2 | Zeynep Arslan | EMPLOYEE | mgr2 | tr |
| owner1 | Murat Çelik | SYSTEM_OWNER | mgr1 | tr |
| owner2 | Ayşe Şahin | SYSTEM_OWNER | mgr2 | tr |
| sec1 | Kerem Öztürk | SECURITY | mgr2 | tr |
| sec2 | Deniz Koç | SECURITY | mgr2 | en |
| auditor1 | Ece Polat | AUDITOR | dir1 | tr |
| admin1 | Onur Kurt | ADMIN | dir1 | tr |

Kurgu senaryoları:
- `mgr1` kayıt açarsa yönetici adımı `dir1`'e çıkar (üst yöneticiye çıkma).
- `owner1` ERP'de değişiklik açarsa sistem sahibi adımı `owner2`'ye düşer (R9).

## Hedef sistemler ve yetkiler
| Sistem | Sahip | Risk | Yetkiler (kod, risk) |
|---|---|---|---|
| Muhasebe (ERP) | owner1 | HIGH | ERP.INVOICE_CREATE (MEDIUM), ERP.PAYMENT_APPROVE (HIGH), ERP.VENDOR_MANAGE (HIGH), ERP.REPORT_VIEW (LOW) |
| İnsan Kaynakları (İK) | owner2 | MEDIUM | HR.EMPLOYEE_VIEW (LOW), HR.PAYROLL_EDIT (HIGH), HR.PAYROLL_APPROVE (HIGH) |
| Müşteri Yönetimi (CRM) | owner1 | LOW | CRM.CUSTOMER_VIEW (LOW), CRM.CUSTOMER_EDIT (LOW), CRM.EXPORT (MEDIUM) |
| Veri Ambarı | owner2 | MEDIUM | DWH.QUERY (LOW), DWH.EXPORT (MEDIUM), DWH.ADMIN (HIGH) |
| Üretim Sunucuları | owner2 | HIGH | PROD.READ_LOGS (MEDIUM), PROD.DEPLOY (HIGH), PROD.ROOT (HIGH), PROD.AUDIT_ADMIN (HIGH) |

## SoD çiftleri
| Yetki A | Yetki B | Açıklama |
|---|---|---|
| ERP.INVOICE_CREATE | ERP.PAYMENT_APPROVE | Faturayı oluşturan ödemesini onaylayamaz |
| ERP.VENDOR_MANAGE | ERP.PAYMENT_APPROVE | Tedarikçi tanımlayan ödeme onaylayamaz |
| HR.PAYROLL_EDIT | HR.PAYROLL_APPROVE | Bordroyu düzenleyen onaylayamaz |
| PROD.DEPLOY | PROD.AUDIT_ADMIN | Üretime deploy eden denetim loglarını yönetemez |

## Başlangıç yetkileri ve vekâletler (temel set)
| Ne | Ayrıntı | Amaç |
|---|---|---|
| emp1: ERP.INVOICE_CREATE | 60 gün geçerli | ERP.PAYMENT_APPROVE talebinde SoD çakışması (R8) |
| emp2: CRM.CUSTOMER_VIEW | 5 gün sonra doluyor | Dashboard "yakında dolacak" kartı ve REVOKE |
| emp1: DWH.QUERY | Dün doldu | Süresi dolmuş yetki (R10) |
| mgr1 → mgr2 vekâleti (MANAGER) | Bugünden 7 gün | Vekil olarak onay |
| sec1 → sec2 vekâleti (SECURITY) | Dün bitti | Süresi dolmuş vekâlet (R10) |

## Örnek kayıtlar (yalnızca dev ve demo, yaklaşık 25)
| Grup | Adet | İçerik |
|---|---|---|
| DRAFT | 3 | Biri backout planı eksik (R5 uyarısını göstermek için), biri yetki talebi |
| PENDING_APPROVAL | 5 | Farklı adımlarda bekleyenler; biri vekâletle onaylanmış adım içerir; biri risk yükseltilmiş ve SECURITY adımı eklenmiş |
| APPROVED | 3 | Biri planlanan tarihi geçmiş ("tarih geçti" uyarısı) |
| IN_PROGRESS | 2 | Uygulanmakta olan sistem değişiklikleri |
| IMPLEMENTED | 2 | Biri SUCCESS, biri PARTIAL; kapanmayı bekliyor |
| CLOSED | 6 | SUCCESS, FAILED_ROLLED_BACK; otomatik tanımlanıp kapanmış yetki talebi; SoD nedeniyle FAILED_ROLLED_BACK kapanmış yetki talebi; bir ACCESS_REVOKE |
| CANCELLED | 2 | Biri PENDING durumundan, biri APPROVED durumundan iptal |
| Revizyonlu | 2 | Reddedilip revizyon 2 ile yeniden gönderilmiş (yukarıdaki gruplara dahil) |

Kayıtların tarihleri son 60 güne yayılır; böylece raporlar ve dashboard dolu görünür. Her kayıt için uygun denetim olayları ve bildirimler de üretilir.
