---
title: "Modül: Raporlama"
tags:
  - proje/muhurdar
  - tur/modul
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Modül: Raporlama

## Amaç
Süreç ve test sonuçlarını özetlemek.

## Özellikler
- Onay süresi, red oranı, outcome dağılımı
- CSV dışa aktarım
- Tarih aralığı filtresi; özet ve CSV aynı aralığı kullanır
- Ajan karnesi ve JaCoCo raporu pipeline artifact'ı olarak

## Kurallar
Yalnızca SECURITY ve AUDITOR.

## API
- `GET /api/reports/summary` (tarih aralığı)
- `GET /api/reports/changes.csv` (tarih aralığı)

## Kabul kriterleri
- [ ] CSV formül enjeksiyonuna karşı güvenli
