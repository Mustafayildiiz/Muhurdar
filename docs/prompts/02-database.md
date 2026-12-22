---
title: "Prompt 2: Veritabanı"
tags:
  - proje/muhurdar
  - tur/prompt
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Prompt 2: Veritabanı

## Prompt
```text
Muhurdar projesinde calisiyorsun. Repo: C:\Projeler\Mühürdar\Muhurdar
Once sunlari oku:
- docs/04-database-design.md
- docs/02-functional-requirements.md

Gorevler:
1. Flyway migration dosyalarini yaz (CHECK kisitlari dahil: risk_level >= risk_floor, vekalet en fazla 30 gun, valid_until zorunlu)
2. Entity ve repository siniflarini olustur
3. Sahte seed verisi ekle (yalnizca dev, test ve demo profili); test kullanicilari 07-test-strategy.md'deki listedir
4. Testcontainers ile migration testi yaz

Kurallar:
- Java tanimlayicilarinda Turkce karakter yok.
- Arayuz metni koda yazilmaz; tum metinler messages_tr ve messages_en dosyalarina girer.
- Yalnizca bu gorevle ilgili dosyalari degistir.
- Dokumanla celisen veya eksik bir nokta gorursen varsayim yapmadan sor.
- Sonunda testleri calistir ve sonucu raporla.

Bitti sayilma olcutu: Migration bos veritabaninda hatasiz calisiyor.
```
