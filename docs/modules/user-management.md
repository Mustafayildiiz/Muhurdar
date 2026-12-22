---
title: "Modül: Kullanıcı Yönetimi"
tags:
  - proje/muhurdar
  - tur/modul
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Modül: Kullanıcı Yönetimi

## Amaç
Kullanıcıları ve yönetici hiyerarşisini yönetmek.

## Özellikler
- Kullanıcı ekleme, pasife alma
- Yönetici atama
- Kullanıcının arayüz dili tercihi (TR / EN)
- Kullanıcının tema tercihi (Açık / Koyu / Sistem)

## Kurallar
- Tema tercihi profilde saklanır. Giriş ekranında tema seçildiyse bu seçim girişte profile yazılır ve geçerli olur; seçilmediyse profildeki değer uygulanır ve çereze yazılır.
- Demo hesaplarında (`is_demo`) dil ve tema tercihi profile yazılmaz, yalnızca çerezde tutulur.
- Yönetici döngüsü kurulamaz; deneme `MANAGER_CYCLE` hata koduyla reddedilir.
- Pasif kullanıcı giriş yapamaz ve onay veremez.
- Demo hesaplarının parolası, rolü ve bilgileri değiştirilemez.

## API
- `GET /api/users`
- `POST /api/users`
- `PATCH /api/users/{id}`
- `PATCH /api/users/me/locale`
- `PATCH /api/users/me/theme`

## Kabul kriterleri
- [ ] Kullanıcıları yalnızca ADMIN yönetir
- [ ] Döngülü hiyerarşi reddedilir
- [ ] Demo hesabında değişiklik denemesi reddedilir
- [ ] Tema seçimi profile kaydedilir; yeniden girişte aynı tema açılır
