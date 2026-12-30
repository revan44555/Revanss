# Yol haritası

Son güncelleme: 30.12.2026

İşaretler: `[x]` yapıldı, `[ ]` yapılmadı. Süreler planlama tahminidir.

## Güncelleme adımı (her yenilemede)

Her değişiklikte, commit'ten önce:

1. Biten maddeyi `[x]` yap ve yanına tarih yaz.
2. Yeni çıkan işi ilgili aşamaya `[ ]` olarak ekle.
3. "Son güncelleme" tarihini değiştir.
4. "Güncelleme günlüğü"ne tek satır ekle.
5. `ROADMAP.md` dosyasını değişiklikle aynı commit'te gönder.

## 0. Araştırma ve hazırlık

- [x] Teknik, politika ve maliyet araştırması (30.12.2026)
- [x] Depoya rapor, README ve .gitignore eklenmesi (30.12.2026)
- [x] Yol haritası oluşturulması (30.12.2026)
- [ ] Dağıtım kararı: yalnız kişisel kullanım mı, Google Play mi

## 1. Yakalama ve overlay prototipi (3–5 gün)

- [ ] Android proje iskeleti (Kotlin, minSdk 29, targetSdk 36)
- [ ] Ekran yakalama onayı ve `mediaProjection` foreground service
- [ ] `ImageReader` ile tek kare alma
- [ ] Android 14+ cihazda tam ekran ve tek uygulama modu denemesi

## 2. OCR ve yerleşim (1 hafta)

- [ ] Düğmeyle ML Kit OCR
- [ ] Metin kutularını overlay'de doğru konumda gösterme
- [ ] 5 oyundan 200 görüntülük test seti
- [ ] ML Kit ve PaddleOCR hata oranı karşılaştırması

## 3. Çeviri (3–5 gün)

- [ ] ML Kit çeviri, dil seçimi ve model indirme
- [ ] Google çeviri atfı
- [ ] Türkçe kalite değerlendirmesi
- [ ] İsteğe bağlı bulut sağlayıcı ve ML Kit'e geri dönüş

## 4. Otomatik mod (1 hafta)

- [ ] Ekran değişim tespiti
- [ ] Önbellek
- [ ] Oyun başına sözlük

## 5. Sağlamlaştırma ve test (2 hafta)

- [ ] Döndürme, bölünmüş ekran, kilitlenme ve durdurma
- [ ] Siyah ekran (`FLAG_SECURE`) uyarısı
- [ ] Gerçek cihaz testleri (Android 10–17)
- [ ] Pil, CPU ve FPS ölçümü

## 6. Yayın (Play seçilirse)

- [ ] Gizlilik politikası ve Veri Güvenliği formu
- [ ] Foreground service beyanı ve videosu
- [ ] 12 test kullanıcısıyla 14 günlük kapalı test (yeni kişisel hesaplar)

## Güncelleme günlüğü

- 30.12.2026: Araştırma raporu, README, .gitignore ve yol haritası eklendi.
