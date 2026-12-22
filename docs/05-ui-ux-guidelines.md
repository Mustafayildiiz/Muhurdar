---
title: "UI/UX Kuralları"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# UI/UX Kuralları

## Tasarım kaynağı
Ekranlar, [[Mühürdar/docs/prompts/00-figma-design|Figma Arayüz Tasarımı]] promptuyla Figma'da tasarlanır. Kodlama Figma'daki bileşenlere ve `data-testid` katman adlarına uyar; tasarım ile bu belge çelişirse bu belge geçerlidir.

Figma dosyası: [Mühürdar UI](https://www.figma.com/design/ME2arDzKycf03Ct0fjQl3j). Ekran başına yol, gerekli rol ve ana `data-testid` listesi dosyanın "Geliştirici Notları" sayfasındadır.

## İlkeler
- Açık ve koyu tema, Bootstrap 5 (`data-bs-theme`), sabit sol menü ve üst bar
- Tema seçimi Açık / Koyu / Sistem; varsayılan Sistem. Seçici üst barda dil seçicinin yanında (simge düğmeleri, `aria-label` ve araç ipucu ile), kullanıcı menüsünde ve giriş ekranındadır
- Tema tercihi kullanıcı profilinde saklanır. Giriş ekranında seçim yapıldıysa girişte profile yazılır; yapılmadıysa profildeki değer uygulanır. Demo hesaplarında tercih yalnızca çerezde tutulur
- Renkler yalnızca tema değişkenlerinden gelir; bileşenlere sabit renk kodu yazılmaz
- Ana renk koyu petrol yeşili (açık temada `#10453D`, koyu temada `#7AADA1`), griler nötrdür
- Arayüz Türkçe ve İngilizce; üst barda dil seçici (TR / EN), varsayılan TR
- Hiçbir arayüz metni şablona sabit yazılmaz; tümü `messages_tr` / `messages_en` dosyalarındadır
- Tarih ve saat Europe/Istanbul saat diliminde, seçili dilin biçiminde gösterilir
- Her kayıtta durum rozeti, risk rozeti ve onay zaman çizelgesi bulunur
- Üst barda kayıt no veya başlık araması bulunur
- Durum, risk ve outcome yalnızca renkle gösterilmez: renk, ikon ve metin birlikte kullanılır
- Etkileşimli her öğede görünür odak halkası bulunur (WCAG 2.2 AA)

## Durum renkleri
| Durum | Renk |
|---|---|
| DRAFT | gri |
| PENDING_APPROVAL | sarı |
| APPROVED | mavi |
| IN_PROGRESS | mor |
| IMPLEMENTED | turkuaz |
| CLOSED | yeşil |
| CANCELLED | koyu gri |

## Sonuç (outcome) rozetleri
| Outcome | Renk |
|---|---|
| SUCCESS | yeşil |
| PARTIAL | turuncu |
| FAILED_ROLLED_BACK | kırmızı |

## Risk rozetleri
| Risk | Renk |
|---|---|
| LOW | adaçayı yeşili |
| MEDIUM | amber |
| HIGH | bordo |

## Biçimler
- Tarih ve saat: TR `13.12.2026 14:30`, EN `Dec 13, 2026 2:30 PM`
- Kayıt numarası arayüzde tür önekiyle gösterilir: `CHG-` (SYSTEM_CHANGE), `ACR-` (ACCESS_REQUEST), `RVK-` (ACCESS_REVOKE), ardından `changes.id`. Önek yalnızca gösterimdir; yeni sütun gerekmez.

## Sayfalar
| Sayfa | Yol |
|---|---|
| Giriş (demo profilinde demo hesap listesi) | /login |
| Dashboard | / |
| Kayıtlarım | /changes |
| Yeni sistem değişikliği | /changes/new |
| Yeni yetki talebi | /access-requests/new |
| Kayıt detayı | /changes/{id} |
| Onay kutum | /approvals |
| Vekâletlerim | /delegations |
| Bildirimler | /notifications |
| Raporlar | /reports |
| Denetim kayıtları | /audit |
| Kullanıcılar | /admin/users |
| Roller | /admin/roles |
| Hedef sistemler ve yetkiler | /admin/systems |
| SoD kuralları | /admin/sod-rules |

## Menü (ADMIN ve AUDITOR)
- ADMIN: Dashboard, Bildirimler, Yönetim (Kullanıcılar, Roller, Hedef sistemler, SoD kuralları)
- AUDITOR: Dashboard, Bildirimler, Raporlar, Denetim kayıtları

## Duyarlı tasarım
| Genişlik | Kural |
|---|---|
| 1440 | Birincil tasarım |
| 1024 | Sol menü daraltılmış |
| 768 | İkincil tablo sütunları gizlenir, bölümler alt alta dizilir |
| 375 | Yalnızca giriş, dashboard ve onay kutum; tablolar kart listesine döner |

## Bileşenler
Standart Bootstrap 5 bileşenleri kullanılır. İki birleşik kalıp vardır, çünkü Bootstrap'te hazır karşılıkları yoktur: onay zaman çizelgesi (`list-group` + `badge` + dikey çizgi) ve revizyon fark görünümü (iki sütun ve satır vurgusu).

## Test edilebilirlik
Selenium için etkileşimli her öğede `data-testid` bulunur. Testler metne değil `data-testid`'ye bağlıdır; böylece dil değişse de kırılmaz.
