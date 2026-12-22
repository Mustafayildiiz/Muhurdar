---
title: "Prompt 1: Proje Kurulumu"
tags:
  - proje/muhurdar
  - tur/prompt
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Prompt 1: Proje Kurulumu

## Prompt
```text
Muhurdar projesinde calisiyorsun. Repo: C:\Projeler\Mühürdar\Muhurdar
Once AGENTS.md'yi, sonra sunlari oku:
- docs/01-project-overview.md
- docs/03-technical-architecture.md
- docs/15-development-workflow.md
- docs/readme.md

Gorevler:
1. Java 25 ve Maven ile Spring Boot 4 iskeletini kur; MapStruct ekle, Lombok kullanma
2. Paket yapisini olustur (core, model, repository, service, mapper, web, api, job, dto)
3. compose.yaml (PostgreSQL 17 + uygulama, dev profili) ve dev/test/demo/faultlab/prod profillerini ekle
3a. Spotless (google-java-format) ve Checkstyle'i build'e bagla
4. Actuator health ucunu ac
5. TR/EN i18n altyapisini kur: messages_tr, messages_en, varsayilan TR, dil secici
6. ProblemDetail ureten global hata yakalayiciyi ekle
7. JaCoCo eklentisini ekle (Java 25 bytecode destekleyen surum oldugunu kontrol et)
8. "Copyright (c) 2026 Mustafa Yildiz. All rights reserved." iceren LICENSE dosyasini ve README.md'yi guncelle (LICENSE ve README ilk docs commit'inde eklendi; yalnizca eksikleri tamamla)

Kurallar:
- Java tanimlayicilarinda Turkce karakter yok.
- Arayuz metni koda yazilmaz; tum metinler messages_tr ve messages_en dosyalarina girer.
- Yalnizca bu gorevle ilgili dosyalari degistir.
- Dokumanla celisen veya eksik bir nokta gorursen varsayim yapmadan sor.
- Sonunda testleri calistir ve sonucu raporla.

Bitti sayilma olcutu: Uygulama aciliyor, health UP donuyor, dil secici TR ve EN arasinda geciyor.
```
