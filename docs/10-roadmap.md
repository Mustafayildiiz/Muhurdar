---
title: "Yol Haritası"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Yol Haritası

- [x] **Faz 0:** GitHub reposu ve proje kaydı
- [x] **Tasarım:** Figma'da tasarım sistemi, bileşenler, TR/EN ekranlar ve prototip akışları (Faz 1 ile paralel, Faz 2'den önce): [Figma](https://www.figma.com/design/ME2arDzKycf03Ct0fjQl3j)
- [ ] **Faz 1:** İskelet (Java 25, Spring Boot 4), temel CI, veritabanı ve seed, denetim altyapısı, giriş ve roller, TR/EN i18n ve arayüz iskeleti
- [ ] **Faz 2:** Yönetim ekranları; onay motoru; değişiklik, yetki talebi ve REVOKE; risk tabanı, iptal ve outcome; vekâlet, bildirim ve dashboard
- [ ] **Faz 3:** Denetim kayıtları ekranı, R1-R11 kural test paketi, JaCoCo eşiği
- [ ] **Faz 4:** Selenium E2E, tam pipeline, Render + Neon deploy, demo verisi ve gece sıfırlaması
- [ ] **Faz 5:** Ajan: önce sabit senaryolar ve Replay, sonra Gemini planner
- [ ] **Faz 6:** Fault lab ve ajan karnesi, Test Analyst, raporlar, plan kalite incelemesi

## Çalışma biçimi
Geliştirme, belgelerden üretilen GitHub issue'larıyla yürür ([[Mühürdar/docs/15-development-workflow|Geliştirme Akışı]]). Tüm işler [[Mühürdar/docs/16-issues|Issue Listesi]]'nde, GitHub'dakiyle aynı metinle durur. Aşağıdaki promptlar fazların ilk özetidir; issue'larla farklıysa issue'lar ve numaralı belgeler geçerlidir.

## Agent promptları (sırayla)
0. [[Mühürdar/docs/prompts/00-figma-design|Figma Arayüz Tasarımı]]: Prompt 1-3 ile paralel yürütülür, Prompt 4'ten önce bitmelidir
1. [[Mühürdar/docs/prompts/01-project-setup|Proje Kurulumu]]
2. [[Mühürdar/docs/prompts/02-database|Veritabanı]]
3. [[Mühürdar/docs/prompts/03-authentication|Kimlik Doğrulama]]
4. [[Mühürdar/docs/prompts/04-user-management|Kullanıcı Yönetimi]]
5. [[Mühürdar/docs/prompts/05-approval-flow|Onay Akışı]]
6. [[Mühürdar/docs/prompts/06-tests|Testler]]
7. [[Mühürdar/docs/prompts/07-ci-cd|CI/CD]]
8. [[Mühürdar/docs/prompts/08-ai-agent|AI Agent]]
