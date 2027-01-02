# Revanss Studio 1.6 doğrulaması

| Deneme | Sonuç |
| --- | --- |
| Tarama ve bozuk girdi | ScannerTest geçti. Dizin geçişi, sıkıştırma sınırı, iptal, bozuk tablolar ve gerçek APK test edildi. |
| Çeviri | TerminologyTest, ExportTest ve WorkflowTest geçti. TMX, XLIFF, biçim belirteçleri, proje kaydı ve Android XML çıktısı kontrol edildi. |
| Kaynak tablosu | LocalizeTest geçti. Genel Türkçe dili oluşturma ve aynı dili güncelleme sınandı. Özgün değerler korundu. |
| Yeniden paketleme | RepackTest geçti. ZIP yolları, CRC, iptal, başlıklar ve yerel kitaplık hizalaması kontrol edildi. |
| Tam APK | GameTest geçti. Özgün demo APK’sındaki 11 metin için hazır test çevirileri kullanıldı. Kaynak özeti farklı bir APK reddedildi. Kaynak dışındaki oyun dosyalarının CRC değerleri korundu. |
| Cihaz üzerinde | Android 9 x86_64 emülatöründe Revanss Studio ve test uygulaması kuruldu. DeviceRun testi tarama, proje kaydı, kaynak güncelleme, yeniden paketleme, Android Keystore imzası ve İngilizce ile Türkçe başlık kontrolünü geçti. |
| İmzalı sonuç | Cihazda oluşturulan iki APK v2 ve v3 imza ve 16 KiB hizalama kontrollerini geçti. İki paket de x86_64 emülatörüne kuruldu. Örnek oyun açıldı. |

Cihaz testi, kullanıcı arayüzünde elle onay vermek yerine aynı derleme işlevlerini Android test kodundan çağırdı. Gerçek telefonlar, başka oyunlar, mağaza imzaları, çevrimiçi oyun servisleri ve telefonun dış sağlayıcı bağlantısı test edilmedi. Emülatör yazılım tabanlı çalıştığı için açılışta Android sistem arayüzü geçici olarak yanıt vermedi. Testler sistem açıldıktan sonra tamamlandı.

## Studio 1.6

- `./test.sh` içinde Hermes 98 yazma, değiştirilen kaynak ve hatalı dize kimliği, imza doğrulama, çok dilli tarama ve toplu onay denendi. Hatalı derlemede önceki çıktı korundu.
- `tests/splits.sh` bir ana APK, dil, ekran yoğunluğu ve örnek x86 kitaplık girdisiyle çalışır. Eksik parça, farklı imza, sürüm, paket adı, yinelenen dosya, ek DEX ve OBB reddedildi. Android 9 emülatöründe aynı test arşivi yerel olarak birleştirildi ve Türkçe kaynak Android tarafından okundu. Örnek kitaplık sadece dosya yerleşimini sınar.
- Elmwood 3.1.6 tek başına zorunlu parçaları içermediği için paketleme durdu. İzinli girdiden alınan Hermes ve JSON dosyaları ayrı bir test APK’sına yerleştirildi. Testte eşleşen 15.077 Hermes ve 88 JSON çevirisi yazıldı. İmzalı çıktıdan tekrar okunan değerlerin tamamı eşleşti. 382 Hermes karşılığı kaynakla aynıydı. HBC 98 için bağımsız hermesc okuması ve 38.889 işlev gövdesinin karşılaştırması başarılı oldu.
- Otomatik onay ayrı sınandı. 16.932 Hermes ve JSON adayından 15.165 satır eşleşti. Bunlardan 530 uyarılı ve 600 kısa veya teknik görünümlü satır taslak kaldı. Eşleşmeyen 1.767 aday arasında teknik dizeler de bulunabilir. Tarayıcı iki girdiyi atladı. Bu sayılar hikâyenin tamamının çevrildiğini göstermez. Oyun açılışı ve oynanış doğrulanamadı.
- Uzun çevrimiçi çeviri seçeneği canlı sağlayıcıyla sınanmadı. Oyun verileri, anahtarlar ve derleme çıktıları depoya eklenmez.

## Studio 1.7

Android 9 emülatöründe `tests/installed.sh` ile ana paket ve Almanca dil parçası birlikte kuruldu. Seçici oyun kategorisini ve iki APK’yı gösterdi. DeviceRun, kurulu parçaları okuyup birleştirdi, Android kaynak okuyucusuyla Almanca başlığı doğruladı ve geçici çıktı temizliğini sınadı. IMPORT_OK ve BUILD_OK alındı. Android 11 ve üstündeki paket görünürlüğü fiziksel cihazda sınanmadı.
