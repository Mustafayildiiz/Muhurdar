---
title: "Modül: Değişiklik Yönetimi"
tags:
  - proje/muhurdar
  - tur/modul
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Modül: Değişiklik Yönetimi

## Amaç
Sistem değişikliklerini açılıştan kapanışa kadar yönetmek.

## Özellikler
- Konu, açıklama, hedef sistem, uygulama adımları
- Backout planı, kontrol listesi, planlanan tarih
- Risk seçimi; seçilen risk, hedef sistemin riskinin (risk tabanı) altına inemez. Onaylayıcı yükselttiyse yükseltilen değer yeni tabandır.
- Revizyon geçmişi ve iki revizyon arasındaki fark görünümü (eklenen ve çıkarılan içerik; `change_revisions` kopyalarından)
- Onaya her gönderimde kaydın ve tür detayının kopyası `change_revisions` tablosuna yazılır (yetki talebi dahil)
- DRAFT, PENDING_APPROVAL ve APPROVED durumlarında talep sahibi tarafından iptal
- Sonuç girişi: outcome (SUCCESS, FAILED_ROLLED_BACK, PARTIAL) ve zorunlu sonuç notu
- Kapanış

## Kurallar
R3, R4, R5, R6 ([[Mühürdar/docs/02-functional-requirements|İşlevsel Gereksinimler]])

## API
- `GET /api/changes` (sayfalı; filtre: durum, tür, risk, tarih aralığı; `q`: üst bardaki kayıt no veya başlık araması; yalnızca kullanıcının görebildiği kayıtlar)
- `GET /api/changes/{id}`
- `POST /api/changes`
- `PUT /api/changes/{id}`
- `POST /api/changes/{id}/submit`
- `POST /api/changes/{id}/cancel`
- `POST /api/changes/{id}/start`
- `POST /api/changes/{id}/result`
- `POST /api/changes/{id}/close`

## Kabul kriterleri
- [ ] Backout planı veya kontrol listesi boşsa onaya gönderilemez
- [ ] Onaylı kayıt düzenlenince yeni revizyonla DRAFT olur, eski onaylar geçersizleşir
- [ ] Onaya gönderilen her revizyonun kopyası saklanır; revizyon farkı bu kopyalardan gösterilir
- [ ] PENDING_APPROVAL durumundaki kayıt düzenlenemez
- [ ] Risk, risk tabanının altına indirilemez
- [ ] İptal yalnızca DRAFT, PENDING_APPROVAL ve APPROVED durumlarında ve yalnızca talep sahibi tarafından yapılır
- [ ] Outcome ve not girilmeden kayıt kapanmaz
