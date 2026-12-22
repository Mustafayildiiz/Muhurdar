---
title: "Modül: Bildirim"
tags:
  - proje/muhurdar
  - tur/modul
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Modül: Bildirim

## Amaç
Sırası gelen onaylayıcıyı ve talep sahibini bilgilendirmek.

## Özellikler
- Uygulama içi bildirim; metin, alıcının diline göre mesaj anahtarından üretilir
- Okundu işaretleme (tek tek; v1'de "tümünü okundu işaretle" yoktur)
- Olaylar: sıra geldi, red, onay tamamlandı, iptal, yetki tanımlandı, yetki geri alındı, risk yükseltmesiyle taslağa dönüş (talep sahibine)

## Kurallar
E-posta v1 kapsamında değil.

## API
- `GET /api/notifications`
- `POST /api/notifications/{id}/read`

## Kabul kriterleri
- [ ] Red olunca talep sahibine bildirim gider
- [ ] Risk yükseltmesi kaydı DRAFT'a döndürünce talep sahibine bildirim gider
- [ ] Bildirim alıcının seçtiği dilde görünür
