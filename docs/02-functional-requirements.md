---
title: "İşlevsel Gereksinimler"
tags:
  - proje/muhurdar
  - tur/dokuman
created: 2026-12-05
updated: 2026-12-14
---

⬆️ [[Mühürdar]]

# İşlevsel Gereksinimler

## Kayıt türleri
| Tür | Açıklama | Onay |
|---|---|---|
| SYSTEM_CHANGE | Bir hedef sistemde yapılacak değişiklik | Sıralı onay zinciri |
| ACCESS_REQUEST | Bir kullanıcıya süreli yetki verilmesi | Sıralı onay zinciri |
| ACCESS_REVOKE | Verilmiş bir yetkinin süresi dolmadan geri alınması | Onay gerekmez; anında uygulanır ve kapanır |

## Durum akışı
```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> PENDING_APPROVAL: onaya gönder
    PENDING_APPROVAL --> PENDING_APPROVAL: risk yükseltildi (güvenlik adımı eklenir)
    PENDING_APPROVAL --> DRAFT: red (revizyon +1)
    PENDING_APPROVAL --> DRAFT: HIGH riske yükseltildi, süre 30 günü aşıyor (revizyon +1)
    PENDING_APPROVAL --> APPROVED: tüm adımlar onaylı
    APPROVED --> DRAFT: içerik değişti (revizyon +1, onaylar geçersiz)
    APPROVED --> IN_PROGRESS: uygulamaya başla (SYSTEM_CHANGE)
    APPROVED --> IMPLEMENTED: yetki otomatik tanımlandı (ACCESS_REQUEST)
    IN_PROGRESS --> IMPLEMENTED: outcome ve sonuç notu girildi
    IMPLEMENTED --> CLOSED: kapat (ACCESS_REQUEST otomatik)
    DRAFT --> CANCELLED: iptal
    PENDING_APPROVAL --> CANCELLED: iptal
    APPROVED --> CANCELLED: iptal
```

- PENDING_APPROVAL durumundaki kayıt düzenlenemez. Talep sahibi değişiklik isterse kaydı iptal eder veya red sonrası düzeltir.
- İptalde açık onay adımları geçersiz olur ve denetim kaydı yazılır. İptali yalnızca talep sahibi yapar.
- ACCESS_REQUEST son onayı aldığında sistem SoD kontrolünü tekrar yapar. Çakışma yoksa yetkiyi tanımlar, kaydı IMPLEMENTED (SUCCESS) yapar ve kapatır. Çakışma çıkarsa yetki verilmez; kayıt FAILED_ROLLED_BACK sonucu ve otomatik açıklamayla kapanır.
- ACCESS_REVOKE oluşturulduğu anda yetkiyi geri alır, IMPLEMENTED (SUCCESS) olur ve kapanır.

## Onay zincirleri
| Tür | Zincir |
|---|---|
| SYSTEM_CHANGE | Talep sahibinin yöneticisi → hedef sistemin sahibi → (HIGH ise) SECURITY |
| ACCESS_REQUEST | Hedef kullanıcının yöneticisi → yetkinin ait olduğu sistemin sahibi → (HIGH ise) SECURITY |

Aynı kişi birden fazla adıma düşerse yerine aynı rolden başka bir yetkili atanır. Atanabilecek kimse yoksa gönderim engellenir.

## Onaylayıcı belirleme
- **Yönetici adımı:** İlgili kişinin (talep sahibi veya hedef kullanıcı) yöneticisi seçilir. Yönetici yoksa, pasifse veya R1/R9'a takılıyorsa (ör. talep sahibinin kendisi ya da zincirde zaten var) hiyerarşide bir üstteki aktif MANAGER'a çıkılır. En üste kadar uygun kişi yoksa gönderim `APPROVER_NOT_FOUND` hatasıyla engellenir.
- **Sistem sahibi adımı:** Sistemin sahibi seçilir. Sahip pasifse veya R1/R9'a takılıyorsa en az iş yükü olan (bekleyen adım sayısı en az) başka bir aktif SYSTEM_OWNER seçilir; eşitlikte kullanıcı adına göre alfabetik ilk kişi.
- **Güvenlik adımı:** En az iş yükü olan aktif SECURITY kullanıcısı seçilir; aynı eşitlik kuralı geçerlidir.
- **Onay sürerken onaylayıcı pasife alınırsa:** Bekleyen adımı aynı kurallarla otomatik olarak yeni kişiye atanır. Verilmiş onaylar korunur. `STEP_REASSIGNED` denetim kaydı yazılır ve yeni onaylayıcıya bildirim gider. Uygun kişi yoksa adım bekler ve ADMIN'e bildirim gider.
- **Vekâlet:** Vekâlet aktifken hem asıl onaylayıcı hem vekil karar verebilir. Önce karar veren geçerlidir; ikinci karar optimistic locking ile `CONCURRENT_MODIFICATION` alır. Zaman çizelgesinde "vekil olarak" bilgisi görünür.

## Planlanan tarih
- Oluşturma ve düzenlemede geçmiş tarih seçilemez (`PLANNED_AT_IN_PAST`).
- Uygulamaya planlanan tarihten önce de başlanabilir.
- Planlanan tarihi geçmiş APPROVED kayıtta "planlanan tarih geçti" uyarısı gösterilir; işlem engellenmez.

## Risk
- Seviyeler: LOW, MEDIUM, HIGH.
- Risk seviyesini talep sahibi seçer. Seçtiği değer risk tabanının altına inemez. Risk tabanı, yetkinin (`permissions.risk_level`) veya hedef sistemin risk seviyesidir. Onaylayıcı riski yükseltirse yükseltilen değer o kaydın yeni tabanı olur; sonraki revizyonlarda altına inilemez.
- Onaylayıcı, sırası geldiğinde riski yalnızca yükseltebilir. Mevcut onaylar korunur. Risk HIGH olursa zincirin sonuna SECURITY adımı eklenir.
  - İstisna: süresi 30 günü aşan bir yetki talebinin riski HIGH'a yükseltilirse süre sınırı (R11) aşılır. Bu durumda onaylar korunmaz: kayıt revizyon +1 ile DRAFT'a döner, açık adımlar `VOID` olur, talep sahibi süreyi en fazla 30 güne indirir ve zincir baştan başlar. Onaylayıcıya yükseltmeden önce uyarı gösterilir; kayıt taslağa dönünce talep sahibine bildirim gider.

## Gereksinimler
| No | Gereksinim | Öncelik |
|---|---|---|
| FR-01 | Kullanıcı giriş ve çıkış yapar | Zorunlu |
| FR-02 | Çalışan değişiklik veya yetki talebi taslağı oluşturur ve düzenler | Zorunlu |
| FR-03 | Sistem onay zincirini türe ve riske göre oluşturur | Zorunlu |
| FR-04 | Onaylayıcı onaylar veya gerekçeyle reddeder | Zorunlu |
| FR-05 | Reddedilen kayıt düzeltilip yeni revizyonla zincire baştan girer | Zorunlu |
| FR-06 | Talep sahibi uygulama sonucunu (outcome ve not) girip kaydı kapatır | Zorunlu |
| FR-07 | Yetki talebi onaylanınca yetki süreli ve otomatik olarak tanımlanır | Zorunlu |
| FR-08 | MANAGER, SYSTEM_OWNER ve SECURITY rolündeki onaylayıcı, kendi yerine aynı rolden birini en fazla 30 günlük vekil atar | Zorunlu |
| FR-09 | Her işlem denetim kaydına yazılır | Zorunlu |
| FR-10 | Talep sahibi kaydı DRAFT, PENDING_APPROVAL veya APPROVED durumunda iptal eder | Zorunlu |
| FR-11 | Talep sahibi risk seçer (risk tabanının altına inemez); onaylayıcı riski yükseltebilir | Zorunlu |
| FR-12 | Hedef kullanıcı, yöneticisi, sistem sahibi veya SECURITY bir yetkiyi REVOKE talebiyle erken geri alır | Zorunlu |
| FR-13 | Süresi dolan yetki ve vekâletler kullanılamaz; zamanlanmış iş bunları pasife çeker | Zorunlu |
| FR-14 | Kullanıcı arayüz dilini TR ve EN arasında değiştirir; seçim kullanıcı profilinde saklanır | Zorunlu |
| FR-15 | Bekleyen onaylar ve red için uygulama içi bildirim | İkincil |
| FR-16 | Raporlar ve CSV dışa aktarım | İkincil |
| FR-17 | Canlı demoda giriş sayfası demo hesaplarını listeler; demo verisi her gece sıfırlanır | İkincil |
| FR-18 | Kullanıcı temayı Açık, Koyu veya Sistem olarak seçer (üst bar, kullanıcı menüsü, giriş ekranı); seçim kullanıcı profilinde saklanır | Zorunlu |

## Değişmez kurallar (invariant)
| No | Kural |
|---|---|
| R1 | Kimse kendi kaydını onaylayamaz; vekil üzerinden de onaylayamaz. Yetki talebinde hedef kullanıcı da onaylayamaz. |
| R2 | Onay sırası atlanamaz |
| R3 | Tüm onaylar tamamlanmadan uygulamaya geçilemez |
| R4 | Onaydan sonra içerik değişirse eski onaylar geçersizdir |
| R5 | Backout planı ve kontrol listesi eksik sistem değişikliği onaya gidemez |
| R6 | Outcome ve sonuç notu girilmeden kayıt kapatılamaz |
| R7 | Her durum ve yetki değişikliğinin denetim kaydı vardır |
| R8 | Çakışan iki yetki aynı kullanıcıda bulunamaz |
| R9 | Bir zincirdeki tüm onaylayıcılar birbirinden ve talep sahibinden farklı kişidir. HIGH riskli kayıt en az 3 farklı kişinin onayını gerektirir. Kontrol, zincir kurulurken ve her karar anında gerçek karar veren (`acted_by_id`) üzerinden yapılır. |
| R10 | Süresi dolmuş yetki veya vekâlet kullanılamaz |
| R11 | Yetki en fazla 90 gün, HIGH riskte en fazla 30 gün verilir; süresiz yetki yoktur |

Bu kurallar [[Mühürdar/docs/07-test-strategy|Test Stratejisi]] ve [[Mühürdar/docs/09-ai-test-agent|AI Test Ajanı]] için ortak referanstır.
