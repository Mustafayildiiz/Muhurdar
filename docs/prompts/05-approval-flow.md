---
title: "Prompt 5: Onay Akışı"
tags:
  - proje/muhurdar
  - tur/prompt
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Prompt 5: Onay Akışı

## Prompt
```text
Muhurdar projesinde calisiyorsun. Repo: C:\Projeler\Mühürdar\Muhurdar
Once sunlari oku:
- docs/02-functional-requirements.md
- docs/modules/approval-engine.md
- docs/modules/change-management.md
- docs/modules/access-request.md
- docs/modules/audit-log.md

Gorevler:
1. Durum makinesini servis katmaninda uygula (iptal, risk yukseltme, outcome dahil)
2. Onay zinciri uretimini ve vekaleti yaz; R9'u karar aninda acted_by_id uzerinden de kontrol et
3. Yetki talebinde otomatik tanimlamayi, REVOKE'u ve sure dolumu isini yaz
4. SoD kontrolunu ve denetim kaydini ekle
5. R1-R11 icin pozitif ve negatif testler yaz

Kurallar:
- Java tanimlayicilarinda Turkce karakter yok.
- Arayuz metni koda yazilmaz; tum metinler messages_tr ve messages_en dosyalarina girer.
- Yalnizca bu gorevle ilgili dosyalari degistir.
- Dokumanla celisen veya eksik bir nokta gorursen varsayim yapmadan sor.
- Sonunda testleri calistir ve sonucu raporla.

Bitti sayilma olcutu: Tum kural testleri geciyor.
```
