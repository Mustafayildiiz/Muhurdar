---
title: "Kimlik Doğrulama ve Yetkilendirme"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Kimlik Doğrulama ve Yetkilendirme

## Kimlik doğrulama
- Web: form login, oturum, CSRF açık
- `/api/**`: stateless HTTP Basic (testler ve ajan için)
- Parolalar BCrypt ile saklanır
- Pasif kullanıcı giriş yapamaz (`USER_INACTIVE`)
- Parola kuralı: en az 10 karakter, en az bir harf ve bir rakam (`WEAK_PASSWORD`)
- Oturum 30 dakika hareketsizlikte düşer
- Hesap kilidi: 15 dakika içinde 5 hatalı girişte hesap 15 dakika kilitlenir (`ACCOUNT_LOCKED`, HTTP 423). Web formu ve API (HTTP Basic) aynı sayacı kullanır. Kilit `LOGIN_FAILED` ve `ACCOUNT_LOCKED` denetim kayıtlarıyla izlenir.
- Demo hesapları: herkese açık oldukları için hesap kilidi uygulanmaz (aksi halde biri yanlış parolayla demo hesaplarını kilitleyebilir). Bunun yerine demo profilinde giriş istekleri IP başına dakikada 20 ile sınırlanır (HTTP 429, `TOO_MANY_REQUESTS`).
- Demo parolası tüm demo hesaplarında ortaktır, `DEMO_PASSWORD` ortam değişkeninden gelir ve giriş sayfasındaki demo kartlarının "doldur" düğmesiyle forma yazılır.

## Rol matrisi
| İşlem | EMPLOYEE | MANAGER | SYSTEM_OWNER | SECURITY | AUDITOR | ADMIN |
|---|---|---|---|---|---|---|
| Dashboard | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Kayıt detayı görüntüleme | ✅⁴ | ✅⁴ | ✅⁴ | ✅⁵ | ✅⁵ | ❌ |
| Kayıt açma (değişiklik, yetki talebi) | ✅ | ✅ | ✅ | ✅ | ❌ | ❌ |
| Yönetici onayı | ❌ | ✅ | ❌ | ❌ | ❌ | ❌ |
| Sistem sahibi onayı | ❌ | ❌ | ✅ | ❌ | ❌ | ❌ |
| Güvenlik onayı | ❌ | ❌ | ❌ | ✅ | ❌ | ❌ |
| Riski yükseltme (sırası gelen onaylayıcı) | ❌ | ✅ | ✅ | ✅ | ❌ | ❌ |
| Vekil atama (kendi yerine) | ❌ | ✅ | ✅ | ✅ | ❌ | ❌ |
| REVOKE açma | ✅¹ | ✅² | ✅³ | ✅ | ❌ | ❌ |
| Denetim kaydı okuma | ❌ | ❌ | ❌ | ✅ | ✅ | ❌ |
| Raporlar ve CSV | ❌ | ❌ | ❌ | ✅ | ✅ | ❌ |
| Kullanıcı listesini görme (salt okunur) | ❌ | ❌ | ❌ | ✅ | ✅ | ✅ |
| Kullanıcı ve rol yönetimi | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |
| Hedef sistem, yetki ve SoD kuralı yönetimi | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |

¹ Yalnızca kendi yetkisi. ² Yalnızca bağlı çalışanlarının yetkisi. ³ Yalnızca sahibi olduğu sistemin yetkisi.

⁴ Yalnızca ilgili olduğu kayıtlar: talep sahibi, zincirdeki onaylayıcı veya vekili, hedef kullanıcı, talep sahibinin veya hedef kullanıcının yöneticisi, ilgili sistemin sahibi. ⁵ Tüm kayıtlar; görüntüleme tek başına işlem yetkisi vermez.

Kayıt detayındaki Denetim sekmesini yalnızca SECURITY ve AUDITOR görür.

ADMIN REVOKE açamaz: ADMIN kullanıcıları yönetir, yetki vermez ve geri almaz. ADMIN kendine onay rolü veremez.

## İlkeler
- Rol tek başına yetmez. Her işlemde kayıt bazlı kontrol yapılır: kişi bu adımın onaylayıcısı mı, yoksa geçerli vekili mi?
- Vekil yalnızca atayanın rolündeki adımları onaylayabilir; vekâlet süresi dolmuşsa yetki yoktur (R10).
- Demo hesaplarında (`is_demo = true`) parola, rol ve kullanıcı bilgisi değişikliği kapalıdır.
