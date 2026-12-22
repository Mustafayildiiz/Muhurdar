---
title: "Modül: Onay Motoru"
tags:
  - proje/muhurdar
  - tur/modul
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Modül: Onay Motoru

## Amaç
Sistem değişikliği ve yetki talebi için ortak sıralı onay zinciri.

## Özellikler
- Zincir: yönetici → sistem sahibi → (HIGH riskte) SECURITY. Yöneticinin kim olduğu kayıt türüne göre değişir ([[Mühürdar/docs/02-functional-requirements|İşlevsel Gereksinimler]]).
- Red gerekçesi zorunlu
- Red sonrası yeni revizyon, zincir baştan
- Risk yükseltme: sırası gelen onaylayıcı riski yalnızca artırabilir. Mevcut onaylar korunur; risk HIGH olursa zincire SECURITY adımı eklenir. Yükseltilen değer kaydın yeni risk tabanı olur. İstisna: süresi 30 günü aşan yetki talebi HIGH'a yükseltilirse kayıt revizyon +1 ile DRAFT'a döner ve zincir baştan başlar ([[Mühürdar/docs/02-functional-requirements|İşlevsel Gereksinimler]], Risk).
- İptalde açık adımlar VOID olur
- Süreli vekâlet: MANAGER, SYSTEM_OWNER ve SECURITY, kendi yerine aynı rolden birini en fazla 30 gün için atar
- Aynı kişi birden fazla adıma düşerse yerine aynı rolden başka bir yetkili atanır; kimse yoksa gönderim engellenir
- R9 kontrolü iki kez yapılır: zincir kurulurken ve her karar anında `acted_by_id` üzerinden. Böylece sonradan verilen bir vekâletle aynı kişi iki adımı onaylayamaz.

## Kurallar
R1, R2, R3, R4, R9, R10

## API
- `GET /api/approvals/pending`
- `POST /api/changes/{id}/approve`
- `POST /api/changes/{id}/reject`
- `POST /api/changes/{id}/raise-risk` (süresi 30 günü aşan yetki talebinde kaydın durumunu DRAFT yapar)
- `GET /api/delegations`
- `POST /api/delegations`

## Kabul kriterleri
- [ ] Sırası gelmeyen onaylayamaz
- [ ] Vekil, kendi açtığı kaydı onaylayamaz
- [ ] Bir kişi aynı zincirde iki adımı onaylayamaz (vekâlet yoluyla da)
- [ ] Eşzamanlı iki karardan yalnızca biri geçer
- [ ] Risk HIGH'a yükseltilince SECURITY adımı eklenir, mevcut onaylar korunur (süresi 30 günü aşan yetki talebi hariç)
- [ ] Süresi 30 günü aşan yetki talebi HIGH'a yükseltilince kayıt revizyon +1 ile DRAFT olur ve eski onaylar sayılmaz
- [ ] Onaylayıcının yükselttiği risk sonraki revizyonda düşürülemez
- [ ] 30 günden uzun veya farklı rolden vekâlet reddedilir
