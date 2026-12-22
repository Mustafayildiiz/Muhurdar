---
title: "Modül: Denetim Kaydı"
tags:
  - proje/muhurdar
  - tur/modul
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Modül: Denetim Kaydı

## Amaç
"Kim, neyi, ne zaman yaptı?" sorusunu yanıtlamak.

## Özellikler
- Otomatik kayıt: durum geçişi, onay ve red, risk yükseltme, iptal, vekâlet, yetki tanımlama, REVOKE ve süre dolumu, rol değişikliği
- Eski ve yeni değer JSONB olarak saklanır
- Kayıt, kullanıcı, tarih ve işlem filtresi; sayfalı liste
- Kayıt detayında "Denetim" sekmesi (yalnızca SECURITY ve AUDITOR)

## Kurallar
R7. Kayıtlar değiştirilemez ve silinemez. Yalnızca SECURITY ve AUDITOR okur.

## API
- `GET /api/audit` (sayfalı; filtre: kayıt, kullanıcı, tarih aralığı, işlem)

## Kabul kriterleri
- [ ] Her durum geçişinde kayıt oluşur
- [ ] İşlem geri alınırsa yarım kayıt kalmaz (aynı transaction)
- [ ] Güncelleme veya silme denemesi reddedilir
