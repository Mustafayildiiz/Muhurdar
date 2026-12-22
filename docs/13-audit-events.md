---
title: "Denetim Olayı Kataloğu"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-22
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Denetim Olayı Kataloğu

`audit_logs.action` yalnızca aşağıdaki değerleri alır. Kod tarafında `com.muhurdar.model.AuditAction` enum'udur ve bu tabloyla birebir aynıdır. Oracle (R7 kontrolü), integration testleri ve Denetim kayıtları ekranı bu listeye bağlıdır.

## Yazım kuralları
- Olay, iş işlemiyle **aynı transaction** içinde yazılır; işlem geri alınırsa olay da yazılmaz.
- `actor_id`: işlemi yapan kullanıcı. Sistem işlerinde (zamanlanmış iş, otomatik tanımlama) `null`'dır ve `new_value` içinde `"system": true` bulunur.
- `old_value` / `new_value`: yalnızca değişen alanları içeren JSON nesneleri. Parola hash'i ve parola hiçbir zaman yazılmaz.
- `entity_type`: CHANGE, APPROVAL_STEP, USER_PERMISSION, DELEGATION, USER, TARGET_SYSTEM, PERMISSION, SOD_RULE.

## Kayıt yaşam döngüsü (entity_type = CHANGE)
| Olay | Ne zaman | new_value içeriği |
|---|---|---|
| `CHANGE_CREATED` | Taslak oluşturuldu | type, title, riskLevel, riskFloor |
| `CHANGE_UPDATED` | Taslak veya onaylı kayıt düzenlendi | değişen alanlar, revision |
| `CHANGE_SUBMITTED` | Onaya gönderildi | revision, onay zinciri (approverId listesi) |
| `CHANGE_RETURNED_TO_DRAFT` | Red, onay sonrası düzenleme veya 30 günü aşan HIGH yükseltmesi ile taslağa dönüş | reason (REJECTED, EDITED_AFTER_APPROVAL, RISK_RAISED_DURATION), newRevision |
| `RISK_RAISED` | Onaylayıcı riski yükseltti | from, to, newRiskFloor |
| `CHANGE_APPROVED` | Son adım onaylandı | revision |
| `CHANGE_STARTED` | Uygulamaya başlandı | |
| `RESULT_RECORDED` | Outcome ve sonuç notu girildi | outcome, resultNote |
| `CHANGE_CLOSED` | Kapatıldı | |
| `CHANGE_CANCELLED` | İptal edildi | fromStatus, reason |

## Onay adımları (entity_type = APPROVAL_STEP)
| Olay | Ne zaman | new_value içeriği |
|---|---|---|
| `STEP_APPROVED` | Adım onaylandı | changeId, stepOrder, actedById, asDelegate |
| `STEP_REJECTED` | Adım reddedildi | changeId, stepOrder, actedById, comment |
| `STEP_ADDED` | Risk HIGH'a çıktı, SECURITY adımı eklendi | changeId, stepOrder, approverId |
| `STEP_REASSIGNED` | Onaylayıcı pasife alındığı için adım başkasına atandı | changeId, fromApproverId, toApproverId |
| `STEPS_VOIDED` | İptal veya revizyonda açık adımlar VOID oldu | changeId, stepIds |

## Yetkiler (entity_type = USER_PERMISSION)
| Olay | Ne zaman | new_value içeriği |
|---|---|---|
| `PERMISSION_GRANTED` | Yetki otomatik tanımlandı | userId, permissionId, validUntil, changeId |
| `PERMISSION_GRANT_FAILED` | Tanımlama anında SoD çakışması | userId, permissionId, conflictingPermissionId, changeId |
| `PERMISSION_REVOKED` | REVOKE ile geri alındı | userPermissionId, revokeChangeId |
| `PERMISSION_EXPIRED` | Zamanlanmış iş süresi dolanı pasife çekti | userPermissionId |

## Vekâlet (entity_type = DELEGATION)
| Olay | Ne zaman |
|---|---|
| `DELEGATION_CREATED` | Vekâlet oluşturuldu (fromUserId, toUserId, role, startsAt, endsAt) |
| `DELEGATION_ENDED` | Veren kişi vekâleti erken bitirdi |
| `DELEGATION_EXPIRED` | Zamanlanmış iş süresi dolanı kapattı |

## Yönetim (USER, TARGET_SYSTEM, PERMISSION, SOD_RULE)
| Olay | Ne zaman |
|---|---|
| `USER_CREATED` | Kullanıcı eklendi |
| `USER_UPDATED` | Ad, yönetici veya parola değişti (parola için yalnızca `"passwordChanged": true`) |
| `USER_DEACTIVATED` / `USER_ACTIVATED` | Kullanıcı pasife alındı / yeniden aktifleşti |
| `ROLES_CHANGED` | Rol listesi değişti (old/new rol listesi) |
| `SYSTEM_CREATED` / `SYSTEM_UPDATED` | Hedef sistem eklendi / değişti |
| `PERMISSION_DEFINED` | Sisteme yetki tanımlandı |
| `SOD_RULE_CREATED` / `SOD_RULE_DELETED` | SoD çifti eklendi / silindi |

## Kimlik (entity_type = USER)
| Olay | Ne zaman |
|---|---|
| `LOGIN_FAILED` | Hatalı giriş (kullanıcı adı varsa) |
| `ACCOUNT_LOCKED` | Hesap 15 dakikalığına kilitlendi |

Başarılı girişler ve tema/dil tercihi değişiklikleri denetim kaydına yazılmaz.
