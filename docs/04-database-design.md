---
title: "Veritabanı Tasarımı"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Veritabanı Tasarımı

```mermaid
erDiagram
    USERS ||--o{ CHANGES : acar
    CHANGES ||--o{ APPROVAL_STEPS : icerir
    CHANGES ||--o{ CHANGE_REVISIONS : saklar
    CHANGES ||--o| SYSTEM_CHANGE_DETAILS : detay
    CHANGES ||--o| ACCESS_REQUEST_DETAILS : detay
    USERS ||--o{ USER_PERMISSIONS : sahip
    PERMISSIONS ||--o{ USER_PERMISSIONS : verilir
    USERS ||--o{ DELEGATIONS : atar
    TARGET_SYSTEMS ||--o{ PERMISSIONS : tanimlar
    PERMISSIONS ||--o{ SOD_RULES : cakisir
    USERS ||--o{ NOTIFICATIONS : alir
```

| Tablo | Önemli alanlar |
|---|---|
| users | id, username, password_hash, full_name, manager_id, active, locale (tr/en), theme (LIGHT, DARK, SYSTEM; varsayılan SYSTEM), is_demo, failed_login_count, first_failed_login_at, locked_until |
| roles / user_roles | name (EMPLOYEE, MANAGER, SYSTEM_OWNER, SECURITY, AUDITOR, ADMIN) |
| target_systems | id, name, owner_id, risk_level |
| changes | id, type (SYSTEM_CHANGE, ACCESS_REQUEST, ACCESS_REVOKE), title, description, risk_level, risk_floor, status, revision, requester_id, planned_at, outcome, result_note, cancelled_at, version |
| system_change_details | change_id, target_system_id, steps (metin), backout_plan (metin), checklist (JSONB, metin dizisi) |
| access_request_details | change_id, target_user_id, permission_id, valid_until, reason, user_permission_id (REVOKE için) |
| approval_steps | id, change_id, revision, step_order, required_role, approver_id, acted_by_id, decision (PENDING, APPROVED, REJECTED, VOID), comment, decided_at |
| change_revisions | id, change_id, revision, snapshot (JSONB), submitted_at |
| permissions | id, system_id, code, risk_level |
| user_permissions | id, user_id, permission_id, granted_by_change_id, valid_until, revoked_at, revoked_by_change_id |
| sod_rules | id, permission_a_id, permission_b_id, description |
| delegations | id, from_user_id, to_user_id, role, starts_at, ends_at |
| notifications | id, user_id, change_id, message_key, message_args, read_at |
| audit_logs | id, actor_id, action, entity_type, entity_id, old_value (JSONB), new_value (JSONB), created_at |

## Kurallar
- `audit_logs` yalnızca eklenir; güncelleme ve silme yoktur.
- Onay adımları revizyona bağlıdır; eski revizyonun onayı sayılmaz (R4). İptal ve revizyonda açık adımlar `VOID` olur.
- `risk_level >= risk_floor` CHECK kısıtıyla korunur.
- Onaylayıcı riski yükseltince `risk_floor` da yükseltilen değere çıkar; sonraki revizyonlarda altına inilemez.
- `change_revisions`: her onaya gönderimde kaydın ve tür detayının anlık kopyası yazılır. Yalnızca eklenir; `(change_id, revision)` benzersizdir. Revizyon farkı bu tablodan üretilir; erişimi kayıt görüntüleme yetkisiyle aynıdır.
- `delegations`: `ends_at - starts_at` en fazla 30 gündür; `role`, atayanın sahip olduğu onay rolüdür.
- `user_permissions.valid_until` zorunludur (süresiz yetki yok, R11).
- `outcome` değerleri: SUCCESS, FAILED_ROLLED_BACK, PARTIAL. IMPLEMENTED ve CLOSED durumunda boş olamaz.
- Bildirimler metin yerine mesaj anahtarı (`message_key`) saklar; kullanıcının diline göre çevrilir.
- `checklist` en az bir dolu madde içermelidir (R5); boş dizi "eksik" sayılır.
- Hatalı giriş sayacı: `first_failed_login_at` üzerinden 15 dakikalık pencerede 5. hatada `locked_until = şimdi + 15 dk` olur; başarılı girişte sayaç sıfırlanır. Demo hesaplarında hesap kilidi uygulanmaz ([[Mühürdar/docs/06-authentication-authorization|Kimlik Doğrulama]]).
- `audit_logs.action` değerleri [[Mühürdar/docs/13-audit-events|Denetim Olayı Kataloğu]]'ndaki listeyle sınırlıdır.
- Tüm şema değişiklikleri Flyway migration ile yapılır.
