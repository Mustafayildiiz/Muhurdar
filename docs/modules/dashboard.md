---
title: "Modül: Dashboard"
tags:
  - proje/muhurdar
  - tur/modul
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Modül: Dashboard

## Amaç
Kullanıcının bekleyen işlerini göstermek.

## Özellikler
- Onayımı bekleyenler (vekil olduklarım dahil)
- Açık kayıtlarım
- Yakında süresi dolacak yetkilerim
- Duruma göre sayılar
- Hedef kullanıcı, "Yakında süresi dolacak yetkilerim" kartındaki "Geri al" ile REVOKE açar. "Yakında": 7 gün içinde.

## AUDITOR dashboard'u
- Tüm kayıtların durum sayıları, outcome dağılımı (son 90 gün), son denetim olayları
- Raporlar ve Denetim kayıtları kısayolları
- Onay ve açık kayıt bölümü yoktur

## Kurallar
Kullanıcı yalnızca yetkili olduğu veriyi görür.

## API
- `GET /api/dashboard`

## Kabul kriterleri
- [ ] Sayılar listelerle tutarlı
