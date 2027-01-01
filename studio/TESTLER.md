# Revanss Studio 1.1 doğrulaması

| Deneme | Sonuç |
| --- | --- |
| Tarama ve bozuk girdi | ScannerTest geçti. Dizin geçişi, sıkıştırma sınırı, iptal, bozuk tablolar ve gerçek APK test edildi. |
| Çeviri | TerminologyTest, ExportTest ve WorkflowTest geçti. TMX, XLIFF, biçim belirteçleri, proje kaydı ve Android XML çıktısı kontrol edildi. |
| Kaynak tablosu | LocalizeTest geçti. Genel Türkçe dili oluşturma ve aynı dili güncelleme sınandı. Özgün değerler korundu. |
| Yeniden paketleme | RepackTest geçti. ZIP yolları, CRC, iptal, başlıklar ve yerel kitaplık hizalaması kontrol edildi. |
| Tam APK | GameTest geçti. Özgün demo APK’sındaki 11 metin için hazır test çevirileri kullanıldı. Kaynak özeti farklı bir APK reddedildi. Kaynak dışındaki oyun dosyalarının CRC değerleri korundu. |
| Cihaz üzerinde | Android 9 x86_64 emülatöründe Revanss Studio ve test uygulaması kuruldu. DeviceRun testi tarama, proje kaydı, kaynak güncelleme, yeniden paketleme, Android Keystore imzası ve İngilizce ile Türkçe başlık kontrolünü geçti. |
| İmzalı sonuç | Cihazda oluşturulan APK Android SDK apksigner ile v2 ve v3 doğrulamasını, zipalign ile hizalama kontrolünü geçti. Emülatöre kuruldu. İngilizce ve Türkçe sistem ayarlarıyla oyun ekranı ayrıca görüntülendi. Türkçe ilk bölüm iki hamlede tamamlandı. Studio ana ekranı açıldı. |
| NVIDIA | Buluttan tek örnek metinle yapılan bağlantı denemesinde qwen/qwen4-35b-a3b Türkçe karşılık ve korunmuş yer tutucu döndürdü. Denenen Gemma modelleri 404 verdi. Nemotron Lightning boş içerik döndürdü ve Bolt zaman aşımına uğradı. |

Cihaz testi, kullanıcı arayüzünde elle onay vermek yerine aynı derleme işlevlerini Android test kodundan çağırdı. Gerçek telefonlar, başka oyunlar, mağaza imzaları, çevrimiçi oyun servisleri ve telefonun dış sağlayıcı bağlantısı test edilmedi. Emülatör yazılım tabanlı çalıştığı için açılışta Android sistem arayüzü geçici olarak yanıt vermedi. Testler sistem açıldıktan sonra tamamlandı.
