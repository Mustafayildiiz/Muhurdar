---
title: "Modül: Yetki Talebi"
tags:
  - proje/muhurdar
  - tur/modul
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Modül: Yetki Talebi

## Amaç
Yetkileri kayıt türü olarak talep etmek, süreli tanımlamak ve gerektiğinde erken geri almak.

## Özellikler
- Hedef kullanıcı, yetki, süre, risk, gerekçe
- Risk tabanı yetkinin risk seviyesidir; talep sahibi daha düşük risk seçemez. Onaylayıcı yükselttiyse yükseltilen değer yeni tabandır.
- Onay zinciri: hedef kullanıcının yöneticisi → yetkinin sisteminin sahibi → (HIGH ise) SECURITY
- Talep anında ve tanımlama anında SoD kontrolü
- Son onaydan sonra otomatik tanımlama: IMPLEMENTED (SUCCESS) → CLOSED. Tanımlama anında SoD çakışması çıkarsa yetki verilmez, kayıt FAILED_ROLLED_BACK sonucuyla kapanır.
- Süre sınırı: en fazla 90 gün, HIGH riskte en fazla 30 gün; süresiz yetki yok
- Süresi 30 günü aşan talebin riski onay sırasında HIGH'a yükseltilirse kayıt DRAFT'a döner ([[Mühürdar/docs/02-functional-requirements|İşlevsel Gereksinimler]], Risk)
- Süre her kullanımda kontrol edilir; zamanlanmış iş süresi dolanları pasife çeker
- REVOKE: onaysız, anında uygulanır ve kapanır; denetim kaydı yazılır

## REVOKE'u kimler açabilir
| Kim | Kapsam |
|---|---|
| Hedef kullanıcı | Kendi yetkisi |
| Hedef kullanıcının yöneticisi | Bağlı çalışanlarının yetkisi |
| Sistem sahibi | Sahibi olduğu sistemin yetkileri |
| SECURITY | Tüm yetkiler |

## REVOKE giriş noktaları
- Hedef kullanıcı, yönetici, sistem sahibi ve SECURITY: IMPLEMENTED veya CLOSED durumundaki, süresi dolmamış ve geri alınmamış yetki talebinin detayındaki "Yetkiyi geri al" düğmesinden, kendi kapsamları içinde
- Hedef kullanıcı ayrıca dashboard'daki "Yakında süresi dolacak yetkilerim" kartından (süresi 7 gün içinde dolacak yetkiler)
- İki yolda da onay penceresi açılır; ayrı bir REVOKE sayfası yoktur

## Kurallar
R1, R8, R9, R10, R11. Hedef kullanıcı da kendi talebini onaylayamaz.

## API
- `POST /api/access-requests`
- `POST /api/access-revocations`
- `GET /api/users/{id}/permissions`

## Kabul kriterleri
- [ ] Çakışan yetki verilemez (talep ve tanımlama anında)
- [ ] Süresi dolan yetki işlem yaptırmaz
- [ ] 90 günden (HIGH riskte 30 günden) uzun süre reddedilir
- [ ] Son onaydan sonra yetki otomatik tanımlanır ve kayıt kapanır
- [ ] REVOKE yalnızca yetkili kişilerce açılır ve yetkiyi anında kaldırır
