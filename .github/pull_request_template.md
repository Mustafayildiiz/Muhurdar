Closes #<issue-no>

## Yapılanlar
- 

## Test sonuçları
- `mvn spotless:apply`: 
- `mvn verify`: 

## Belge çelişkileri
Yok.

## Tamamlandı kontrol listesi
- [ ] Issue'daki kabul kriterlerinin hepsi sağlanıyor.
- [ ] Yeni ve değişen davranışın unit ve/veya integration testi var; ilgili R kuralı testleri `@Tag("R*")` taşıyor.
- [ ] `mvn verify` yeşil; Spotless ve Checkstyle temiz.
- [ ] Yeni arayüz metinleri `messages_tr` ve `messages_en` dosyalarında; etkileşimli öğelerde `data-testid` var.
- [ ] Yeni hata kodu veya denetim olayı eklendiyse katalog notunun güncellenmesi belirtildi.
- [ ] Flyway migration'ları yeni dosya olarak eklendi; mevcut migration değiştirilmedi.
