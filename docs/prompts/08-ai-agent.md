---
title: "Prompt 8: AI Agent"
tags:
  - proje/muhurdar
  - tur/prompt
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Prompt 8: AI Agent

## Prompt
```text
Muhurdar projesinde calisiyorsun. Repo: C:\Projeler\Mühürdar\Muhurdar
Once sunlari oku:
- docs/02-functional-requirements.md
- docs/09-ai-test-agent.md

Gorevler:
1. LlmClient arayuzunu ve Gemini uygulamasini yaz (anahtar GEMINI_API_KEY ortam degiskeninden)
2. Planner, Executor, Oracle, Reporter, Replay ve Test Analyst bilesenlerini yaz; Oracle servis kodunu yeniden kullanmasin
3. Senaryo sinirlarini ve izinli API yollarini uygula
4. Faultlab hatalarini yalnizca faultlab profilinde ekle
5. Karne raporunu uret; normal kosuda 0 ihlal, faultlab kosusunda en az 4/5 yakalama kriterini uygula
6. Test Analyst bilesenini yaz: test adlari ve @Tag("R*") etiketleri, JaCoCo XML raporu ve R1-R11'den izlenebilirlik matrisini ve eksik test listesini cikar; LLM ile onerilen test senaryolarini yazip test-gap-report.md uret. Bu bilesen build'i kirmaz

Kurallar:
- Java tanimlayicilarinda Turkce karakter yok.
- Arayuz metni koda yazilmaz; tum metinler messages_tr ve messages_en dosyalarina girer.
- Yalnizca bu gorevle ilgili dosyalari degistir.
- Dokumanla celisen veya eksik bir nokta gorursen varsayim yapmadan sor.
- Ajan asla canli demoya karsi calistirilmaz.
- Sonunda testleri calistir ve sonucu raporla.

Bitti sayilma olcutu: Acik bir hata ajan veya replay tarafindan yakalaniyor ve build kiriliyor.
```
