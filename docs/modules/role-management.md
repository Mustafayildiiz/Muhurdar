---
title: "Modül: Rol Yönetimi"
tags:
  - proje/muhurdar
  - tur/modul
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Modül: Rol Yönetimi

## Amaç
Rolleri, hedef sistemleri, yetkileri ve SoD kurallarını yönetmek.

## Özellikler
- Rol atama
- Hedef sistem tanımı: ad, sahip, risk seviyesi
- Yetki tanımı: sistem, kod, risk seviyesi (risk tabanı buradan gelir)
- SoD çakışma çiftleri
- `/admin/roles` salt okunurdur: 6 rolün yetki matrisi, rol başına kullanıcı sayısı ve kullanıcı düzenlemeye bağlantı. Rol ataması kullanıcı düzenlemede yapılır.

## Kurallar
- ADMIN kendine onay rolü veremez.
- Bu ekranları yalnızca ADMIN kullanır.

## API
- `POST /api/users/{id}/roles`
- `GET /api/systems`
- `POST /api/systems`
- `POST /api/systems/{id}/permissions`
- `GET /api/sod-rules`
- `POST /api/sod-rules`

## Kabul kriterleri
- [ ] Rol değişikliği denetim kaydına düşer
- [ ] ADMIN'in kendine onay rolü vermesi reddedilir
