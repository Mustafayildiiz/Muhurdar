---
title: "Prompt 0: Figma Arayüz Tasarımı"
tags:
  - proje/muhurdar
  - tur/prompt
created: 2026-12-13
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# Prompt 0: Figma Arayüz Tasarımı

Bu prompt, Figma erişimi olan bir ajana verilir. Tasarım, ekranların kodlandığı [[Mühürdar/docs/prompts/04-user-management|Prompt 4]] ve [[Mühürdar/docs/prompts/05-approval-flow|Prompt 5]]'ten önce bitmelidir; Prompt 1-3 ile paralel yürütülebilir. Tasarım bitince Figma linki [[Mühürdar/docs/05-ui-ux-guidelines|UI/UX Kuralları]] notuna eklenir.

## Prompt
```text
Mühürdar projesi için Figma'da eksiksiz, geliştirmeye hazır bir arayüz tasarımı yapacaksın.

## Önce oku
- C:\Projeler\MUSTAFA\Projeler\Mühürdar\docs\01-project-overview.md
- C:\Projeler\MUSTAFA\Projeler\Mühürdar\docs\02-functional-requirements.md
- C:\Projeler\MUSTAFA\Projeler\Mühürdar\docs\05-ui-ux-guidelines.md
- C:\Projeler\MUSTAFA\Projeler\Mühürdar\docs\06-authentication-authorization.md
- C:\Projeler\MUSTAFA\Projeler\Mühürdar\docs\modules\ klasöründeki tüm modüller

Belgelerle çelişen veya eksik bir nokta görürsen varsayım yapma, sor.

## Ürün
Mühürdar, sistem değişikliklerinin ve yetki taleplerinin açıldığı, sıralı onaydan geçtiği, uygulandığı ve denetim kaydıyla kapandığı kurumsal bir web uygulamasıdır. Kullanıcılar: çalışan, yönetici, sistem sahibi, güvenlik, denetçi, admin. Ton: güvenilir, sade, ciddi; yoğun veriyi rahat okutan bir iş uygulaması.

## Teknik kısıtlar (tasarım koda birebir dönüşmeli)
- Uygulama Thymeleaf + Bootstrap 5 ile yazılacak. 12 kolonlu grid, Bootstrap bileşen kalıpları (navbar, card, table, form, modal, badge, toast, pagination, nav-tabs, offcanvas) ve Bootstrap'a uyarlanabilir token'lar kullan. Bootstrap'ta karşılığı olmayan özel bileşen icat etme; gerekiyorsa gerekçesini yaz.
- Açık ve koyu tema (seçici: Açık / Koyu / Sistem). Masaüstü 1440 px birincil; 1024 ve 768 px için ana ekranların uyarlamasını göster. Mobil (375) yalnızca giriş, dashboard ve onay kutusu için.
- Arayüz Türkçe ve İngilizce. Türkçe birincil. İngilizce metin genelde daha kısa, Türkçe daha uzundur: her bileşen uzun Türkçe metinle bozulmamalı.
- Tarih biçimi TR: 13.12.2026 14:30, EN: Dec 13, 2026 2:30 PM.
- Erişilebilirlik: WCAG 2.2 AA kontrast. Durum hiçbir yerde yalnızca renkle anlatılmaz (renk + ikon + metin). Görünür odak halkası. Tüm form alanlarında etiket.
- Gerçek bir şirketin markasını, ekranını veya form metnini taklit etme. Tüm veri sahte.

## Marka
"Mühürdar" adı mühür ve onay fikrinden gelir. Mühür/damga motifinden türeyen sade, özgün bir logo ve logo işareti (favicon boyutunda da okunur) tasarla. Ana renk güven veren koyu petrol yeşili olsun, griler nötr kalsın. Durum renkleriyle çakışmasın.

## Figma dosya yapısı
Sayfalar:
1. Kapak: proje adı, sürüm, tarih, sayfa dizini
2. Tasarım Sistemi: Figma Variables (renk, boşluk, köşe yarıçapı, gölge), tipografi stilleri, ikon seti, grid
3. Bileşenler: variant'lı ve auto layout'lu bileşen kütüphanesi
4. Ekranlar – TR
5. Ekranlar – EN (aşağıdaki seçili ekranlar)
6. Ekranlar – Koyu (seçili ekranların koyu temada hali)
7. Prototip Akışları
8. Geliştirici Notları: her ekran için URL yolu, gerekli rol, ana data-testid adları

Katman adlandırma İngilizce ve anlamlı olsun (ör. btn-approve, badge-status). Etkileşimli her öğenin katman adı, kodda kullanılacak data-testid değeriyle aynı olsun.

## Tasarım sistemi
- Renk değişkenleri: marka, nötr skala, başarı/uyarı/hata/bilgi.
- Durum renkleri (belgedeki gibi): DRAFT gri, PENDING_APPROVAL sarı, APPROVED mavi, IN_PROGRESS mor, IMPLEMENTED turkuaz, CLOSED yeşil, CANCELLED koyu gri.
- Outcome renkleri: SUCCESS yeşil, PARTIAL turuncu, FAILED_ROLLED_BACK kırmızı.
- Risk renkleri: LOW, MEDIUM, HIGH; HIGH belirgin ama alarm gibi değil.
- Tipografi: Türkçe karakterleri (ğ, ş, ı, İ, ç, ö, ü) iyi destekleyen ücretsiz bir font. Başlık, gövde, küçük metin, tablo, monospace (kayıt no, JSON) stilleri.
- 4/8 tabanlı boşluk ölçeği.

## Bileşenler (her biri variant ve durumlarıyla: default, hover, focus, disabled, error, loading)
- Butonlar: primary, secondary, outline, danger, link, ikonlu, sadece ikon
- Rozetler: durum, risk (taban değeri göstergesiyle), outcome, kayıt türü (SYSTEM_CHANGE, ACCESS_REQUEST, ACCESS_REVOKE), rol
- Form: input, textarea, select, aranabilir kullanıcı seçici, tarih-saat seçici, süre seçici (max uyarısıyla), checkbox listesi (kontrol listesi için), radio, yardımcı metin, hata metni
- Tablo: sıralanabilir başlık, satır aksiyonları, boş durum, yükleniyor iskeleti, sayfalama (20'şer)
- Filtre çubuğu ve filtre çipleri
- Sol menü (role göre öğeler, aktif durum, daraltılmış hali) ve üst bar (arama, bildirim zili ve sayacı, dil seçici TR/EN, tema seçici, kullanıcı menüsü)
- Onay zaman çizelgesi: adım sırası, gereken rol, onaylayıcı, "vekil olarak onayladı" bilgisi, karar, yorum, tarih, VOID adımlar, revizyon ayıracı, sonradan eklenen güvenlik adımı işareti
- Revizyon geçmişi listesi ve iki revizyon arası fark görünümü
- Modallar: onay, gerekçeli red (gerekçe zorunlu), risk yükseltme, iptal onayı, sonuç girişi (outcome + zorunlu not), vekil atama, yetki geri alma (REVOKE)
- Alert ve toast: başarı, uyarı, hata, bilgi. API hata kodunu (ör. SELF_APPROVAL_FORBIDDEN) kullanıcı dostu mesajla gösteren hata kalıbı
- AI uyarı kartı: backout planı kalite incelemesinin uyarıları (bilgilendirici, engelleyici değil)
- KPI kartı, basit çubuk/çizgi grafik kartı
- Boş durum, 403, 404, 500 kalıpları
- Bildirim açılır listesi öğesi (okundu/okunmadı)
- Demo hesap kartı (giriş sayfası için: rol, kullanıcı adı, tek tıkla doldur)

## Ekranlar (Ekranlar – TR sayfası; her ekranın ilgili durumları ayrı frame olsun)
1. Giriş (/login): normal, hatalı giriş, demo profili (rol bazlı demo hesap listesi + "veriler her gece sıfırlanır" notu)
2. Dashboard (/): EMPLOYEE, MANAGER (onay bekleyenler + vekil olduklarım) ve AUDITOR varyantları. Bekleyen onaylarım, açık kayıtlarım, durum sayıları, yakında süresi dolacak yetkilerim (geri alma aksiyonuyla)
3. Kayıtlarım (/changes): filtreler (durum, tür, risk, tarih), tablo, boş durum
4. Yeni sistem değişikliği (/changes/new): bölümlü form (genel bilgi, hedef sistem, uygulama adımları, backout planı, kontrol listesi, planlanan tarih, risk). Risk alanında taban değerin altı seçilemez ve nedeni açıklanır. Backout planı/kontrol listesi eksikken "onaya gönder" hatası (R5). AI plan kalite uyarıları.
5. Yeni yetki talebi (/access-requests/new): hedef kullanıcı, yetki (sistem ve risk bilgisiyle), süre (90 gün / HIGH için 30 gün sınırı), gerekçe. SoD çakışma uyarısı. Oluşacak onay zincirinin önizlemesi.
6. Kayıt detayı (/changes/{id}): başlık alanı (no, başlık, tür, durum, risk, outcome rozetleri), bilgi sekmesi, onay zaman çizelgesi, revizyon geçmişi, denetim sekmesi (yetkiliye). Durum başına ayrı frame: DRAFT, PENDING_APPROVAL (talep sahibi gözüyle ve sırası gelen onaylayıcı gözüyle), APPROVED, IN_PROGRESS, IMPLEMENTED (SUCCESS ve FAILED_ROLLED_BACK), CLOSED, CANCELLED. Her durumda yalnızca izinli aksiyonlar görünsün. Ayrıca: risk yükseltilip güvenlik adımı eklenmiş kayıt; reddedilip revizyon 2'ye geçmiş kayıt; otomatik tanımlanıp kapanmış yetki talebi; ACCESS_REVOKE kaydı.
7. Onay kutum (/approvals): sırası gelenler, vekâleten gelenler ayrı işaretli; satırdan hızlı onay/red; boş durum
8. Vekâletlerim (/delegations): aktif, gelecek, süresi dolmuş; yeni vekil modalı (aynı rol, en fazla 30 gün)
9. Bildirimler (/notifications) ve üst bardaki açılır liste
10. Raporlar (/reports, SECURITY/AUDITOR): onay süresi, red oranı, outcome dağılımı, tarih filtresi, CSV indir
11. Denetim kayıtları (/audit): filtreler (kayıt, kullanıcı, tarih, işlem), tablo, satır detayında eski/yeni değer JSON farkı (offcanvas)
12. Yönetim:
    - Kullanıcılar (/admin/users): liste, ekle/düzenle (yönetici seçimi, roller, aktif/pasif), döngülü hiyerarşi hatası, demo hesabı kilitli görünümü
    - Roller (/admin/roles)
    - Hedef sistemler ve yetkiler (/admin/systems): sistem sahibi ve risk seviyesi, sisteme bağlı yetkiler
    - SoD kuralları (/admin/sod-rules): çakışan yetki çiftleri
13. Hata sayfaları: 403, 404, 500
14. Duyarlı görünümler: 1024 ve 768 px'te dashboard, kayıt detayı, onay kutum; 375 px'te giriş, dashboard, onay kutum

## Ekranlar – EN sayfası
Giriş, dashboard (MANAGER), kayıt detayı (PENDING_APPROVAL), yeni yetki talebi ve red modalı İngilizce olarak. Metin taşması olmadığını göster.

## Prototip akışları
1. Çalışan sistem değişikliği açar → eksik backout hatası → düzeltir → onaya gönderir
2. Yönetici onaylar → sistem sahibi riski HIGH'a yükseltir → güvenlik adımı eklenir → güvenlik onaylar → çalışan uygular → sonuç girer → kapatır
3. Onaylayıcı gerekçeyle reddeder → talep sahibi düzeltir → revizyon 2 zincire baştan girer
4. Yetki talebi → onaylar → otomatik tanımlanır ve kapanır → hedef kullanıcı dashboard'dan yetkiyi geri alır
5. Dil seçici ile TR → EN geçişi
6. Tema değiştirme (üst bar ve kullanıcı menüsü)

## Teslim
- Bileşenler tasarım sistemi değişkenlerine bağlı, ekranlar bileşen örneklerinden oluşsun (koparılmış kopya olmasın).
- Bitince şunları raporla: Figma dosya linki, ekran ve bileşen listesi, belgelerden sapma veya eklemeler (varsa) ve belgeye işlenmesi gereken kararlar.

Bitti sayılma ölçütü: Yukarıdaki her ekran ve durum frame olarak var, altı prototip akışı tıklanarak izlenebiliyor, TR ve EN ekranlarında taşma yok, kontrast AA'yı geçiyor.
```
