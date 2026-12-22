---
title: "Hata Kodu Kataloğu"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-22
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Hata Kodu Kataloğu

Her iş kuralı ihlali, ProblemDetail yanıtının `code` alanında aşağıdaki kodlardan biriyle döner ([[Mühürdar/docs/11-api-contract|API Sözleşmesi]]). Web arayüzü aynı kodu kullanıcı diline çevrilmiş mesajla gösterir.

## Kurallar
- Kodlar `com.muhurdar.core.exception.ErrorCode` enum'unda tutulur; bu tabloyla birebir aynıdır. Yeni kod eklemek bu notu da güncellemeyi gerektirir.
- Mesaj anahtarı: `error.` + kodun küçük harfli hali, ör. `error.self_approval_forbidden`. Her anahtar `messages_tr` ve `messages_en` dosyalarında bulunur.
- HTTP durumları: 400 biçim/doğrulama, 401 kimlik yok, 403 yetki veya kural gereği yasak, 404 yok veya görünmez, 409 durum veya eşzamanlılık çakışması, 422 iş kuralına aykırı geçerli istek, 423 kilitli hesap, 429 hız sınırı.

## Genel
| Kod | HTTP | Ne zaman |
|---|---|---|
| `VALIDATION_FAILED` | 400 | Alan doğrulaması başarısız; ayrıntı `errors` dizisinde |
| `UNAUTHENTICATED` | 401 | Kimlik bilgisi yok veya yanlış |
| `ACCESS_DENIED` | 403 | Rol veya kayıt bazlı yetki yok |
| `NOT_FOUND` | 404 | Kayıt yok ya da kullanıcı göremiyor |
| `CONCURRENT_MODIFICATION` | 409 | `version` eski; kayıt bu arada değişti |
| `INVALID_STATE_TRANSITION` | 409 | İşlem kaydın mevcut durumunda yapılamaz |
| `TOO_MANY_REQUESTS` | 429 | Demo profilinde giriş hız sınırı aşıldı |
| `INTERNAL_ERROR` | 500 | Beklenmeyen hata; ayrıntı yalnızca logda |

## Kimlik ve kullanıcı
| Kod | HTTP | Ne zaman |
|---|---|---|
| `USER_INACTIVE` | 403 | Pasif kullanıcı giriş yapmaya veya karar vermeye çalıştı |
| `ACCOUNT_LOCKED` | 423 | 15 dakikada 5 hatalı giriş sonrası kilit süresi dolmadı |
| `WEAK_PASSWORD` | 422 | Parola kuralına uymuyor |
| `USERNAME_TAKEN` | 409 | Kullanıcı adı zaten var |
| `MANAGER_CYCLE` | 422 | Yönetici ataması hiyerarşide döngü oluşturuyor |
| `ADMIN_SELF_APPROVER_ROLE` | 422 | ADMIN kendine onay rolü vermeye çalıştı |
| `DEMO_ACCOUNT_LOCKED` | 403 | Demo hesabının parola, rol veya bilgisi değiştirilmek istendi |

## Kayıt ve onay (R kuralları)
| Kod | HTTP | Kural | Ne zaman |
|---|---|---|---|
| `SELF_APPROVAL_FORBIDDEN` | 403 | R1 | Talep sahibi veya hedef kullanıcı kendi kaydına karar vermeye çalıştı (vekil yoluyla da) |
| `NOT_YOUR_TURN` | 409 | R2 | Sırası gelmemiş adıma karar verilmeye çalışıldı |
| `NOT_STEP_APPROVER` | 403 | R2 | Kişi bu adımın onaylayıcısı veya geçerli vekili değil |
| `APPROVALS_INCOMPLETE` | 409 | R3 | Tüm adımlar onaylanmadan uygulamaya geçilmek istendi |
| `BACKOUT_PLAN_REQUIRED` | 422 | R5 | Backout planı boşken onaya gönderildi |
| `CHECKLIST_REQUIRED` | 422 | R5 | Kontrol listesi boşken onaya gönderildi |
| `OUTCOME_REQUIRED` | 422 | R6 | Outcome veya sonuç notu olmadan sonuç girişi ya da kapanış |
| `SOD_CONFLICT` | 409 | R8 | İstenen yetki, kullanıcının mevcut bir yetkisiyle çakışıyor |
| `DUPLICATE_APPROVER` | 409 | R9 | Aynı kişi zincirde ikinci kez karar vermeye çalıştı |
| `APPROVER_NOT_FOUND` | 422 | R9 | Zincir için uygun onaylayıcı bulunamadı |
| `DELEGATION_EXPIRED` | 403 | R10 | Süresi dolmuş vekâletle karar verilmeye çalışıldı |
| `PERMISSION_EXPIRED` | 403 | R10 | Süresi dolmuş yetki kullanılmaya çalışıldı |
| `DURATION_LIMIT_EXCEEDED` | 422 | R11 | Yetki süresi 90 günü (HIGH'da 30 günü) aşıyor |
| `RISK_BELOW_FLOOR` | 422 | | Seçilen risk, risk tabanının altında |
| `RISK_DOWNGRADE_FORBIDDEN` | 422 | | Risk yükseltme isteğinde daha düşük veya aynı seviye gönderildi |
| `PENDING_EDIT_FORBIDDEN` | 409 | | PENDING_APPROVAL durumundaki kayıt düzenlenmek istendi |
| `CANCEL_FORBIDDEN` | 403 | | Talep sahibi dışında biri iptal etmeye çalıştı |
| `REJECT_COMMENT_REQUIRED` | 422 | | Red gerekçesi boş |
| `PLANNED_AT_IN_PAST` | 422 | | Planlanan tarih geçmişte |
| `TARGET_SYSTEM_NOT_FOUND` | 422 | | Geçersiz hedef sistem |
| `PERMISSION_NOT_FOUND` | 422 | | Geçersiz yetki |

## Vekâlet ve yetki geri alma
| Kod | HTTP | Ne zaman |
|---|---|---|
| `DELEGATION_INVALID_ROLE` | 422 | Vekil, atananın vekâlet verilen rolüne sahip değil ya da atayan bu role sahip değil |
| `DELEGATION_TOO_LONG` | 422 | Vekâlet 30 günden uzun |
| `DELEGATION_SELF` | 422 | Kişi kendini vekil atadı |
| `DELEGATION_OVERLAP` | 409 | Aynı rol için çakışan tarihli başka vekâlet var |
| `REVOKE_FORBIDDEN` | 403 | Kişi bu yetkiyi geri alma kapsamında değil (ADMIN dahil) |
| `PERMISSION_ALREADY_REVOKED` | 409 | Yetki zaten geri alınmış veya süresi dolmuş |
