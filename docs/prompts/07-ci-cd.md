---
title: "Prompt 7: CI/CD"
tags:
  - proje/muhurdar
  - tur/prompt
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Prompt 7: CI/CD

## Prompt
```text
Muhurdar projesinde calisiyorsun. Repo: C:\Projeler\Mühürdar\Muhurdar
Once sunu oku:
- docs/08-ci-cd-pipeline.md

Gorevler:
1. GitHub Actions ana workflow'unu yaz: build -> unit -> integration+JaCoCo -> e2e -> agent-normal (+Test Analyst) -> agent-faultlab -> deploy -> health check. Build job'i JAR'i bir kez uretir ve sonraki job'lara artifact olarak aktarir; test ozetini step summary'ye yaz
2. Dockerfile ve CI icin docker compose ekle
3. Test, JaCoCo, ajan karnesi ve test-gap-report.md raporlarini artifact olarak yukle
4. Deploy'u yap (yalnizca main): imaji ghcr.io'ya commit SHA etiketiyle gonder, Render deploy hook'unu bu imajla cagir; health check yeniden denemeli ve en az 3 dakika zaman asimli olsun
5. Gece 03:00 (Europe/Istanbul) demo verisini sifirlayan zamanlanmis workflow'u yaz (Neon)
6. Gereken secret adlarini README'ye yaz; secret degerlerini asla dosyaya yazma

Kurallar:
- Java tanimlayicilarinda Turkce karakter yok.
- Arayuz metni koda yazilmaz; tum metinler messages_tr ve messages_en dosyalarina girer.
- Yalnizca bu gorevle ilgili dosyalari degistir.
- Dokumanla celisen veya eksik bir nokta gorursen varsayim yapmadan sor.
- Sonunda testleri calistir ve sonucu raporla.

Bitti sayilma olcutu: Basarisiz test veya ajan ihlali deploy'u engelliyor.
```
