---
title: "API Sözleşmesi"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-22
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# API Sözleşmesi

REST API, web arayüzüyle aynı servisleri kullanır. Testler ve AI ajan bu sözleşmeye bağlıdır. Çalışan uygulamada springdoc, `/v3/api-docs` ve `/swagger-ui.html` adreslerinde bu sözleşmenin makine okunur halini sunar; ikisi çelişirse bu belge geçerlidir ve kod düzeltilir.

## Genel kurallar
- Temel yol: `/api`. Gövde ve yanıt `application/json`, alan adları camelCase.
- Kimlik doğrulama: HTTP Basic, durumsuz. CSRF yalnızca web formlarında açıktır; `/api/**` için kapalıdır.
- Tarih-saat: ISO-8601, saat dilimi ofsetiyle (`2026-12-22T14:30:00+03:00`). Sadece tarih alanları `2026-12-22`.
- Sayfalı listeler: `?page=0&size=20&sort=createdAt,desc`. `size` en fazla 100.
- Sayfa yanıtı:
  ```json
  {"content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0}
  ```
- Hata yanıtı ProblemDetail (RFC 9457):
  ```json
  {"type": "about:blank", "title": "Self approval forbidden", "status": 403,
   "detail": "You cannot approve your own record.", "instance": "/api/changes/12/approve",
   "code": "SELF_APPROVAL_FORBIDDEN", "errors": []}
  ```
  `errors` yalnızca `VALIDATION_FAILED` için doludur: `[{"field": "title", "code": "NOT_BLANK"}]`. `detail` istek diline (`Accept-Language`, yoksa kullanıcının profil dili) göre çevrilir. Kodlar: [[Mühürdar/docs/12-error-codes|Hata Kodu Kataloğu]].
- Eşzamanlılık: Durum değiştiren isteklerde gövdede `version` gönderilir. Kayıt bu arada değiştiyse `409 CONCURRENT_MODIFICATION` döner.
- Yetki: Her uçta rol kontrolüne ek olarak kayıt bazlı kontrol yapılır ([[Mühürdar/docs/06-authentication-authorization|Kimlik Doğrulama ve Yetkilendirme]]). Görme yetkisi olmayan kayıt için `404 NOT_FOUND` döner (kaydın varlığı sızdırılmaz).

## Ortak tipler
**UserRef:** `{id, username, fullName}`

**ApprovalStep:**
```json
{"id": 41, "revision": 2, "stepOrder": 1, "requiredRole": "MANAGER",
 "approver": {"id": 3, "username": "mgr1", "fullName": "..."},
 "actedBy": {"id": 9, "username": "mgr2", "fullName": "..."}, "actedAsDelegate": true,
 "decision": "APPROVED", "comment": "Uygun", "decidedAt": "2026-12-22T10:00:00+03:00",
 "addedByRiskRaise": false}
```
`decision`: PENDING, APPROVED, REJECTED, VOID.

**ChangeSummary:**
```json
{"id": 12, "displayNo": "CHG-12", "type": "SYSTEM_CHANGE", "title": "...", "status": "PENDING_APPROVAL",
 "riskLevel": "MEDIUM", "requester": {UserRef}, "createdAt": "...", "updatedAt": "..."}
```

**ChangeDetail** = ChangeSummary alanları ve:
```json
{"description": "...", "riskFloor": "MEDIUM", "revision": 2, "plannedAt": "...",
 "outcome": null, "resultNote": null, "cancelledAt": null, "version": 5,
 "plannedAtPassed": false,
 "systemChange": {"targetSystem": {"id": 1, "name": "Muhasebe (ERP)"}, "steps": "...",
                  "backoutPlan": "...", "checklist": ["...", "..."]},
 "accessRequest": {"targetUser": {UserRef}, "permission": {"id": 4, "code": "ERP.INVOICE_CREATE", "riskLevel": "MEDIUM"},
                   "validUntil": "2027-01-20", "reason": "...", "userPermissionId": null},
 "approvalSteps": [ApprovalStep],
 "allowedActions": ["EDIT", "SUBMIT", "CANCEL"],
 "planWarnings": ["..."]}
```
- `systemChange` yalnızca SYSTEM_CHANGE, `accessRequest` yalnızca ACCESS_REQUEST ve ACCESS_REVOKE kayıtlarında doludur; diğerinde `null`.
- `allowedActions`: çağıran kullanıcının bu kayıtta o an yapabileceği işlemler. Değerler: EDIT, SUBMIT, CANCEL, APPROVE, REJECT, RAISE_RISK, START, RECORD_RESULT, CLOSE, REVOKE_PERMISSION. Arayüz düğmeleri yalnızca buna göre gösterilir; sunucu yine her işlemde kontrol eder.
- `planWarnings`: backout planı kalite incelemesinin uyarıları (engelleyici değil).

## Kayıtlar
| Uç | Rol / koşul | Gövde | Başarı |
|---|---|---|---|
| `GET /api/changes` | Giriş yapmış; yalnızca görebildiği kayıtlar | Sorgu: `status`, `type`, `riskLevel`, `from`, `to` (oluşturma tarihi), `q` (kayıt no veya başlık), `mine=true` (yalnızca kendi açtıkları) | 200 Page<ChangeSummary> |
| `GET /api/changes/{id}` | Görme yetkisi | | 200 ChangeDetail |
| `POST /api/changes` | Kayıt açabilen rol | SystemChangeRequest | 201 ChangeDetail, `Location` başlığı |
| `POST /api/access-requests` | Kayıt açabilen rol | AccessRequestRequest | 201 ChangeDetail |
| `PUT /api/changes/{id}` | Talep sahibi; durum DRAFT veya APPROVED | Türüne göre istek + `version` | 200 ChangeDetail (APPROVED ise revizyon +1, DRAFT) |
| `POST /api/changes/{id}/submit` | Talep sahibi; DRAFT | `{version}` | 200 ChangeDetail |
| `POST /api/changes/{id}/cancel` | Talep sahibi; DRAFT, PENDING_APPROVAL, APPROVED | `{version, reason?}` | 200 ChangeDetail |
| `POST /api/changes/{id}/start` | Talep sahibi; SYSTEM_CHANGE, APPROVED | `{version}` | 200 ChangeDetail |
| `POST /api/changes/{id}/result` | Talep sahibi; IN_PROGRESS | `{version, outcome, resultNote}` | 200 ChangeDetail (IMPLEMENTED) |
| `POST /api/changes/{id}/close` | Talep sahibi; IMPLEMENTED | `{version}` | 200 ChangeDetail (CLOSED) |
| `GET /api/changes/{id}/revisions` | Görme yetkisi | | 200 `[{revision, submittedAt, snapshot}]` |
| `GET /api/changes/{id}/revisions/diff?from=1&to=2` | Görme yetkisi | | 200 `[{field, before, after}]` |

**SystemChangeRequest:** `{title, description, targetSystemId, steps, backoutPlan, checklist: [string], plannedAt, riskLevel}`. Taslakta `steps`, `backoutPlan` ve `checklist` boş olabilir; onaya gönderimde zorunludur (R5).

**AccessRequestRequest:** `{title, targetUserId, permissionId, validUntil, riskLevel, reason}`. `validUntil` bugünden en fazla 90 gün (HIGH riskte 30 gün) sonrası olabilir (R11).

## Onay
| Uç | Rol / koşul | Gövde | Başarı |
|---|---|---|---|
| `GET /api/approvals/pending` | Onaylayıcı rolü | Sorgu: `page`, `size` | 200 Page<`{change: ChangeSummary, step: ApprovalStep, asDelegateFor: UserRef?}`> |
| `POST /api/changes/{id}/approve` | Sırası gelen onaylayıcı veya geçerli vekili | `{version, comment?}` | 200 ChangeDetail |
| `POST /api/changes/{id}/reject` | Aynı | `{version, comment}` (zorunlu) | 200 ChangeDetail (DRAFT, revizyon +1) |
| `POST /api/changes/{id}/raise-risk` | Aynı | `{version, riskLevel, comment?}` | 200 ChangeDetail |

## Yetki geri alma
| Uç | Rol / koşul | Gövde | Başarı |
|---|---|---|---|
| `POST /api/access-revocations` | Hedef kullanıcı, yöneticisi, sistem sahibi veya SECURITY (kapsam: [[Mühürdar/docs/modules/access-request\|Yetki Talebi]]) | `{userPermissionId, reason}` | 201 ChangeDetail (ACCESS_REVOKE, CLOSED) |
| `GET /api/users/{id}/permissions` | Kendisi, yöneticisi, SECURITY, AUDITOR, ADMIN | Sorgu: `active=true` | 200 `[{id, permission, validUntil, grantedByChangeId, revokedAt, expiresSoon}]` |

`expiresSoon`: süresi 7 gün içinde dolacaksa `true`.

## Vekâlet
| Uç | Rol / koşul | Gövde | Başarı |
|---|---|---|---|
| `GET /api/delegations` | MANAGER, SYSTEM_OWNER, SECURITY | Sorgu: `scope=given\|received`, `status=active\|upcoming\|expired` | 200 `[{id, fromUser, toUser, role, startsAt, endsAt, status}]` |
| `POST /api/delegations` | Aynı | `{toUserId, role, startsAt, endsAt}` | 201 |
| `DELETE /api/delegations/{id}` | Vekâleti veren | | 204 (vekâlet o an biter, `DELEGATION_ENDED`) |

## Kullanıcı, rol, sistem
| Uç | Rol | Gövde | Başarı |
|---|---|---|---|
| `GET /api/users` | ADMIN (SECURITY ve AUDITOR salt okunur) | Sorgu: `q`, `role`, `active` | 200 Page<`{id, username, fullName, manager: UserRef, roles, active, isDemo}`> |
| `GET /api/users/lookup?q=` | Giriş yapmış | | 200 `[UserRef]` (en fazla 10; form seçicileri için) |
| `POST /api/users` | ADMIN | `{username, fullName, password, managerId, roles, locale}` | 201 |
| `PATCH /api/users/{id}` | ADMIN | `{fullName?, managerId?, active?, password?}` | 200 |
| `POST /api/users/{id}/roles` | ADMIN | `{roles: [..]}` (tam liste) | 200 |
| `GET /api/users/me` | Giriş yapmış | | 200 `{id, username, fullName, roles, locale, theme, isDemo}` |
| `PATCH /api/users/me/locale` | Giriş yapmış | `{locale: "tr"\|"en"}` | 204 |
| `PATCH /api/users/me/theme` | Giriş yapmış | `{theme: "LIGHT"\|"DARK"\|"SYSTEM"}` | 204 |
| `GET /api/systems` | Giriş yapmış | | 200 `[{id, name, owner: UserRef, riskLevel, permissions: [{id, code, riskLevel}]}]` |
| `POST /api/systems` | ADMIN | `{name, ownerId, riskLevel}` | 201 |
| `PATCH /api/systems/{id}` | ADMIN | `{name?, ownerId?, riskLevel?}` | 200 |
| `POST /api/systems/{id}/permissions` | ADMIN | `{code, riskLevel}` | 201 |
| `GET /api/sod-rules` | ADMIN, SECURITY, AUDITOR | | 200 `[{id, permissionA, permissionB, description}]` |
| `POST /api/sod-rules` | ADMIN | `{permissionAId, permissionBId, description}` | 201 |
| `DELETE /api/sod-rules/{id}` | ADMIN | | 204 |

Demo hesaplarında `PATCH /api/users/{id}`, rol ve parola değişiklikleri `403 DEMO_ACCOUNT_LOCKED` döner.

## Bildirim, dashboard, rapor, denetim
| Uç | Rol | Sorgu / gövde | Başarı |
|---|---|---|---|
| `GET /api/notifications` | Giriş yapmış | `unread=true`, `page`, `size` | 200 Page<`{id, changeId, displayNo, message, createdAt, readAt}`> + `X-Unread-Count` başlığı |
| `POST /api/notifications/{id}/read` | Bildirim sahibi | | 204 |
| `GET /api/dashboard` | Giriş yapmış | | 200 Rol bazlı özet ([[Mühürdar/docs/modules/dashboard\|Dashboard]]) |
| `GET /api/reports/summary` | SECURITY, AUDITOR | `from`, `to` | 200 `{avgApprovalHours, rejectionRate, outcomeCounts: {SUCCESS, PARTIAL, FAILED_ROLLED_BACK}, byStatus: {...}}` |
| `GET /api/reports/changes.csv` | SECURITY, AUDITOR | `from`, `to` | 200 `text/csv; charset=UTF-8` (BOM'lu, `;` ayraçlı) |
| `GET /api/audit` | SECURITY, AUDITOR | `entityType`, `entityId`, `actorId`, `action`, `from`, `to`, `page`, `size` | 200 Page<`{id, actor: UserRef, action, entityType, entityId, oldValue, newValue, createdAt}`> |

## Yalnızca test profilleri
| Uç | Profil | Açıklama |
|---|---|---|
| `POST /api/test/reset` | `test`, `faultlab` | Veritabanını test seed verisine döndürür; 204. Diğer profillerde uç yoktur (404). |

## Sistem
- `GET /actuator/health`: kimlik doğrulama gerektirmez; deploy sonrası kontrol için.
- `/v3/api-docs`, `/swagger-ui.html`: `dev` ve `test` profillerinde açık; `prod`'da kapalı.
