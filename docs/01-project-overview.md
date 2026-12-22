---
title: "Proje Genel Bakış"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# Proje Genel Bakış

## Problem
Onay süreçleri kâğıt üzerinde doğru görünür. Asıl soru, sistemin bu kuralları gerçekten uygulayıp uygulamadığıdır.

## Çözüm
Sistem değişikliklerini ve yetki taleplerini tek bir onay motorunda yöneten bir web uygulaması. Yanında, bu kuralları kırmaya çalışan bir AI test ajanı bulunur.

## Hedefler
- Uçtan uca otomatik CI/CD hattı: testlerin hepsi geçerse canlıya deploy edilir.
- Dört test seviyesi: unit, integration, E2E ve AI agent.
- Servis katmanında en az %80 satır ve dal kapsaması (JaCoCo).
- Ajanın başarısı ölçülebilir: faultlab karnesinde 5 bilinçli hatadan en az 4'ü yakalanır ([[Mühürdar/docs/09-ai-test-agent|AI Test Ajanı]]).
- Herkese açık canlı demo: sahte demo hesapları, veriler her gece sıfırlanır.

## Kapsam dışı (v1)
- Olay ve problem yönetimi
- Mikroservis mimarisi ve ayrı bir SPA frontend
- Gerçek LDAP/AD entegrasyonu
- E-posta bildirimi
- Model eğitimi

## Fonksiyonel olmayan gereksinimler
| Konu | Karar |
|---|---|
| Dil | Arayüz Türkçe ve İngilizce (i18n). Varsayılan dil TR; dil seçici her sayfada bulunur. |
| Saat dilimi | Europe/Istanbul; zaman `Clock` bean'inden alınır |
| API hata biçimi | ProblemDetail (RFC 9457); alan hata kodu İngilizce, örneğin `SELF_APPROVAL_FORBIDDEN` |
| Sayfalama | Listeler 20'şer kayıtlık sayfalarla gelir |
| Güvenlik | BCrypt parola, CSRF, güvenlik başlıkları (CSP, X-Frame-Options), demo hesaplarında parola ve rol değişikliği kapalı. Ayrıntılar: [[Mühürdar/docs/06-authentication-authorization\|Kimlik Doğrulama ve Yetkilendirme]] |
| Parola ve oturum | Parola en az 10 karakter, en az bir harf ve bir rakam. Oturum 30 dakika hareketsizlikte düşer. 15 dakikada 5 hatalı girişte hesap 15 dakika kilitlenir (web ve API). |
| Belgeler | Kaynak Obsidian kasasıdır; repodaki `docs/` klasörü bunun kopyasıdır ve ajanlar oradan okur ([[Mühürdar/docs/15-development-workflow\|Geliştirme Akışı]]) |
| Loglama | Yapılandırılmış uygulama logu; iş olaylarının kaynağı denetim kaydıdır |
| Lisans | Tüm hakları saklı; kod izinsiz kullanılamaz |
| Gizlilik | Hiçbir şirkete ait ekran, form metni veya gerçek veri kullanılmaz; tüm veri sahtedir. Genel ITIL değişiklik yönetimi mantığı izlenir. |

## Sözlük
| Terim | Anlam |
|---|---|
| Change | Sistem değişikliği, yetki talebi veya yetki geri alma kaydı |
| Revizyon | Reddedilen veya düzenlenen kaydın yeni sürümü |
| SoD | Görevler ayrılığı (Segregation of Duties) |
| Backout planı | Değişiklik başarısız olursa izlenecek geri dönüş adımları |
| Outcome | Uygulama sonucu: SUCCESS, FAILED_ROLLED_BACK veya PARTIAL |
| REVOKE | Verilmiş bir yetkiyi süresi dolmadan geri alma talebi |
| Vekâlet | Bir onaylayıcının, aynı rolden birini belirli bir süre kendi yerine ataması |
| Risk tabanı | Kaydın inebileceği en düşük risk seviyesi; yetkinin veya hedef sistemin riskinden gelir |
| Fault lab | Ajanın yakalaması gereken bilinçli hataların açıldığı `faultlab` profili |
