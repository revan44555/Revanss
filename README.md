# Revanss Studio 1.9

**Android oyunlarını telefonunuzda Türkçeleştirin.** Kurulu bir oyun seçin, çevirileri inceleyin ve ayrı bir imzalı APK kaydedin. Tarama, paketleme ve imzalama cihazda çalışır. Yapay zekâ isteğe bağlıdır.

[Başlangıç kılavuzu](studio/README.md) · [APK oluşturma](studio/OYUN.md) · [Test sonuçları](studio/TESTLER.md) · [Yol haritası](ROADMAP.md)

<p>
  <img src="docs/screenshots/studio.png" alt="Studio 1.7 siyah temalı ana ekran" width="280">
  <img src="docs/screenshots/oyunlar.png" alt="Kurulu oyun seçicisinde iki APK içeren örnek oyun" width="280">
</p>

## Hangi APK’yı kurmalıyım?

[GitHub Actions](https://github.com/revan44555/Revanss/actions/workflows/revanss-android-verification.yml) sayfasında en yeni başarılı `main` çalışmasını açın. **Artifacts → Revanss-Studio** arşivini indirip içindeki **Revanss-Studio.apk** dosyasını kurun. Çıktılar 7 gün saklanır.

Uygulama kimliği `tr.revanss`. Deneme imzası derlemeler arasında değişebilir. Projelerinizi silmeden önce çevirilerinizi dışa aktarın.

## Studio 1.9

Kurulu oyunlarda **Orijinal APK parçalarını kaydet** seçeneği ana APK ve kurulu modülleri tek ZIP dosyasına yazar. Bu arşiv yedektir ve Türkçe çeviri içermez.

Studio uyumlu özellik modüllerini ve bunların yapılandırmalarını tek APK’ya ekler. Ek Android bileşenleri, ayrı sınıf yükleyicileri, çakışan sınıflar veya eksik bağımlılıklar varsa birleştirme durur.

## Studio 1.8

- **Ayarlar → OpenRouter** adresi ve `openrouter/free` modelini doldurur. Modeli değiştirebilirsiniz. Sağlayıcı değişince yeni API anahtarı gerekir.
- **Araçlar → İşlem günlüğü** son işlemleri cihazda tutar. Günlüğü kopyalayabilir veya silebilirsiniz.
- Kurulu oyunun parçaları birleştirilemezse bazı hatalarda yalnızca ana APK çeviri için açılır. Eksik parçalarla imzalı çıktı üretilmez.

## İlk Türkçe APK’nız

1. **Kurulu oyunu seç** ile oyun adını veya paket kimliğini arayın. Studio, Android’in bildirdiği kurulu APK parçalarını birlikte okur. Tek APK veya eksiksiz APKS, XAPK ve ZIP arşivleri için **Dosyadan aç** seçeneğini kullanın.
2. **Çeviri** ekranında metinleri düzenleyin, TMX veya XLIFF yükleyin ya da çevrimiçi çeviriye izin verin. Yeni kurulumlarda varsayılan model NVIDIA üzerinden Qwen 4’tür. İkinci kontrol yalnızca şüpheli satırlarda çalışır.
3. **Taslakları denetle ve onayla** ile uygun satırları topluca onaylayın. Otomatik kontroller biçim hatalarını yakalar. Anlamı, karakterlerin üslubunu ve hikâye ipuçlarını ayrıca gözden geçirin.
4. **Paket** ekranından imzalı APK’yı veya çeviri dosyalarını içeren ZIP’i kaydedin.

> **Kayıtlarınızı koruyun.** Cihaz anahtarıyla imzalanan APK, farklı imzalı orijinal oyunun üzerine kurulamaz. Mevcut oyunu silmeden ayrı bir test cihazı kullanın. Yalnızca düzenleme izniniz olan oyunlarla çalışın.

## Destek kapsamı

| İçerik | Studio 1.9 davranışı |
| --- | --- |
| Android kaynakları | Desteklenen düz dizelere Türkçe dil kaynağı ekler. |
| React Native JSON ve Hermes 98 | Tanınan diyalogları geri yazar. Değişiklikler tüm dillerde görünebilir. |
| Bölünmüş APK | Aynı sürüm ve sertifikaya sahip ana APK ile uyumlu yapılandırma parçalarını birleştirir. En fazla 32 APK ve toplam 512 MiB desteklenir. |
| Harici oyun verileri | Eksik parçalar indirilmez. OBB ve Unity veya Unreal’a özgü arşivlere yazma desteklenmez. |

Kurulu uygulama listesi cihazda kalır. Çevrimiçi çeviride kullanıcı onayıyla seçilen metinler ve ilgili bağlam sağlayıcıya gönderilir. [Veri paylaşımı ve kalite kontrolleri](studio/translation.md)

## Kaynaktan derleme

Android 8.0 ve üzeri · Paket kimliği `tr.revanss` · Sürüm kodu 10

Linux üzerinde JDK 21, Android SDK Platform 35 ve Build Tools 35.0.0 kurun. `ANDROID_HOME` değişkenini SDK dizinine ayarlayın. [Tüm gereksinimler](studio/README.md)

```bash
cd studio
./test.sh
```

Betik Studio’yu derler ve yerel testleri çalıştırır. Deneme anahtarıyla imzalanan çıktı `studio/build/revanss.apk` konumundadır. Yalnızca uygulamayı derlemek için `./build.sh` çalıştırın. Ayrı bir test emülatöründe kurulum ve cihaz içi imzalamayı sınamak için `./test.sh` sonrasında `bash tests/device.sh` çalıştırın.

## Depo düzeni

[Uygulama kaynakları](studio/src/tr/revanss/) · [Testler](studio/tests/) · [Testlerde kullanılan örnek oyun](studio/demo/)
