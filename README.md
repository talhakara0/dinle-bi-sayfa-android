# Dinle Bi’ Sayfa

Kendi PDF kitaplarını Android cihazında Türkçe dinle. Kitaplık boş başlar. Hesap, API anahtarı, sunucu veya ayrıca model indirme gerekmez.

**[Yayımlanmış APK’yı indir (0.3.0)](https://github.com/talhakara0/dinle-bi-sayfa-android/releases/latest/download/Dinle-Bi-Sayfa-0.3.0.apk)** · Android 8.0 ve üzeri · Güncel Android System WebView önerilir.

## İlk kitap

1. PDF ekle ile bir veya birden çok belge seç. Dosyalar uygulamasından paylaşabilir veya Birlikte aç menüsünü kullanabilirsin.
2. Kitap adını, yazarı ve koleksiyonu düzenle. Kapağı galeriden seçebilir, PDF kapağını kullanabilir veya başlıktan oluşturabilirsin. Bunları daha sonra oynatıcıda kapağa dokunarak değiştirebilirsin.
3. Dinle'ye dokun. İlk sesin hazırlanması cihaz hızına göre zaman alır. Metin görünümünde bir cümleye dokunarak o konumdan başla.
4. Bölümleri görmek için yukarı kaydır. İndirme düğmesi ilgili bölümün sesini cihazda önceden üretir. Durdurma simgesi sadece o bölümü oynatır.

Kitaplıkta favoriler, devam edenler, bitenler, okunacaklar ve kendi koleksiyonların bulunur. Oynatıcı 15 saniye atlama, hız, uyku zamanlayıcısı, ayraç, yazılı ve sesli notları destekler. Telefonun medya oturumu kilit ekranı ve uyumlu kulaklık kontrollerine bağlanır. Ana sayfadaki ay veya güneş düğmesi temayı değiştirir.

## Ses seçimi ve ön hazırlık

Oynatıcıdan **Ses** menüsünü aç. Varsayılan Piper DFKI, EMA Lightning ve Supertone Supertonic 3 sesleri F1, M1, F2 ve M2 çevrimdışı çalışır. Seçim bütün kitaplara uygulanır. Sesi değiştirdiğinde o anki metin parçası baştan başlar. Eski hazırlama sırası durur, tamamlanan kayıtlar ses başına ayrı saklanır.

- **Arka planda hazırla** açıksa oynatma başladığında bu bölümün kalanı ve bir sonraki bölüm sıraya girer. Yalnızca bu bölüm seçildiğinde sonraki bölüm eklenmez. Oynatmayı duraklatsan veya ekranı kapatsan da hazırlık sürebilir.
- **Bölümler** ekranındaki indirme simgesiyle başka bölümleri sıraya al. Alt satırda tamamlanan parça sayısı görünür. Sırayı Bölümler ekranından veya bildirimden durdurabilirsin. Üretimdeki parça tamamlanabilir. Android 13 ve üzerinde ilerlemeyi bildirimde görmek için bildirim izni ver.
- Supertonic ile kelime zamanlaması yaklaşık hesaplanır. Yavaş telefonlarda bölümü önceden hazırla. Yeni seslerin model dosyaları APK boyutunu yaklaşık 398 MB artırır. Uzun hazırlıklar pil ve depolama kullanır. İşletim sistemi hizmeti durdurabilir. Tek hazırlık oturumu en fazla yaklaşık 170 dakikadır. Yeniden başlatmak için bölümü tekrar seç, tamamlanmış parçalar atlanır.
- Supertonic 3 modeli ve sesleri [BigScience Open RAIL-M](licenses/Supertonic.txt) lisansına ve Ek A kullanım kısıtlamalarına tabidir. Lisansın tamamını Ses menüsünden okuyabilirsin.

## PDF kapağı ve seslendirme

İlk sayfada az metin varsa uygulama gömülü bir kapak görseli arar. Uygun bir görsel bulamazsa ilk sayfayı işler. Otomatik seçim her PDF için doğru olmayabilir. Özel kapağını kitap bilgilerinden değiştirebilirsin.

Seslendirme bazı Türkçe kısaltmaları açar, seçili büyük harfli kelimelere hafif vurgu yapar ve noktalama işaretlerine göre duraklar. Yeni içe aktarımlarda uzun metinleri mümkün olduğunda cümle veya yan cümle sonunda böler. Bazı büyük harfli baskı künyelerini başlangıçta atlar. PDF dosyası değişmez. 0.1.0 ile hazırlanmış sesler dinlendikçe yeniden üretilir. Eski bölümleri önceden hazırlamak için indirme düğmesini tekrar kullan.

## Veriler ve sınırlar

- Uygulamanın internet izni yoktur. Android dosya seçicisinde seçtiğin bulut sağlayıcısı bir dosyayı indirmek için bağlantı kullanabilir.
- PDF, kapaklar, notlar, oluşturulan ses ve ilerleme bu telefonda uygulama alanında tutulur. Uygulamayı kaldırmak veya verilerini temizlemek bu kopyaları ve notları siler. Mikrofon yalnızca sesli not için istenir.
- Metin katmanı gerekir. Görüntü olarak taranmış belgeleri önce OCR işleminden geçir. Parolalı, çok sütunlu veya özel fontlu PDF'lerde okuma sırası ve karakterler sorunlu olabilir.
- Bölüm algılama önce PDF yer imlerine, sonra başlıklara bakar. Bulamazsa sekiz sayfalık gruplar kullanır. Bölüm başlangıcını elle belirleyebilirsin.
- Süreler ses üretildikçe düzeltilen tahminlerdir. Sayılar ve kısaltmalar okunurken kelime işaretlemesi kayabilir. Yüksek hızlarda tamponlama olabilir. 48 kHz tek kanallı ses saatte yaklaşık 346 MB yer kullanır. Otomatik temizleme yoktur.
- Ses Piper DFKI, EMA Lightning veya Supertonic 3 ile yapay olarak üretilir. Model ve bağımlılık bildirimleri licenses klasöründedir.

## Derleme

Python 3.11, JDK 17 ve Android SDK 36 ile ANDROID_HOME değişkenini ayarla veya local.properties içinde sdk.dir belirt.

```sh
python3 -m pip install onnx==1.23.2 piper-tts==1.9.2
python3 scripts/models.py
python3 scripts/dfki.py
./gradlew lintDebug assembleDebug
./gradlew installDebug
```

Windows'ta gradlew.bat kullan. İlk derleme Gradle ve Maven bağımlılıklarını indirir. EMA dosyaları depodadır. dfki.py, Piper modelini ve Sherpa-ONNX Android kütüphanesini indirip doğrular. Debug paketi arm64-v8a cihazlar içindir. models.py Supertonic 3 dosyalarını sabit bir sürümden indirir ve SHA-256 ile doğrular. Kendi imzanı kullanan bir APK ile yayımlanan APK birbirinin üzerine kurulamaz. Denemeleri ayrı cihaz veya emülatörde yap.

## Kaynak düzeni

- Books.java PDFBox ile metni, Android PdfRenderer ile ilk sayfayı alır.
- Voice.java EMA Lightning grafikleri için sözcük zamanlamasını ve sesi üretir.
- Supertonic.java dört ses için ortak ONNX oturumlarını yönetir.
- Reader.java medya oturumunu ve ses önbelleğini, Preparation.java ise arka plan sırasını yönetir.
- MainActivity.java yerel arayüz, dosya seçimi ve sesli notları bağlar.
- app/src/main/assets içindeki HTML, CSS ve JavaScript yalnızca uygulama içindeki kaynakları kullanır.

## Cihaz notu

UNIWA W888 / Android 11 üzerinde zorla durdurmanın hemen ardından Android System WebView ilk denemede başlamayabiliyor. Bu durumda uygulama küçük bir yerel kitaplık açar. Ana ekrana dönüp uygulamayı simgesinden yeniden açtığında tam görünüm tekrar denenir. Normal arka plan oynatması için uygulamayı zorla durdurma.

## DFKI telefon denemesi

Bu yerel denemede yeni kurulumun varsayılanı Piper tr_TR-dfki-medium. Debug paket adı dev.dinlebi.dfki, bağımsız kitaplık kullanır. Ses menüsü seçimleri korunur. Kelime süreleri tahminidir. Veri kümesi CC BY-NC-SA 4.0, ayrıntılar licenses/DFKI.txt içinde. Bu deneme mağaza yayını için hazırlanmadı.

Yukarıdaki derleme ve kurulum adımlarından sonra bağlı Android cihazında varsayılan sesi denemek için şu komutu çalıştır.

```sh
adb shell am instrument -w dev.dinlebi.dfki/dev.dinlebi.DfkiTest
```

## 0.4.1 · 1,5× ve ileri sarma

DFKI ve otomatik hazırlık açıkken normal başlangıçta 45 saniyelik dinleme süresi biriktirilir. Oynatma sırasında hedef 60 saniyedir. Hız değişimi süre hedefini günceller. Hazır konuma doğrudan geçilir. Hazırlanmamış konuma sarıldığında önce o parça üretilir ve bu sırada mevcut okuma sürer. Arka arkaya seçimlerde son hedef geçerlidir. Daha önce başlamış tek bir üretim işi tamamlanabilir. Uzun dinlemede cihaz üretim hızı oynatma hızının gerisinde kalırsa bekleme hâlâ mümkündür.

W888 ölçümleri tests/W888-DFKI-0.4.1.txt içinde. Sessiz BufferTest yalnız test cihazında, DFKI seçiliyken ve uygulama kullanılmazken çalıştırılır. Kitabın ilk iki girdisinden sonraki 98 metin parçasını ayrı bir geçici klasörde kullanır. Gerçek okuma konumunu ve hızını değiştirmez. Bölüm indirme servisini ve ekranı devreye sokmaz. gapMs, yükleme isteği ile oynatıcı başlatma çağrısı arasındaki süredir, hoparlör sessizliği ölçümü değildir.

```sh
adb shell am instrument -w -e book KITAP_SHA256 dev.dinlebi.dfki/dev.dinlebi.BufferTest
```

## 0.4.2 · PDF ve ilk kullanım

PDF tek geçişte işlenir. Gösterge dosya açma, sayfa çözümleme, bölüm ve kapak hazırlığı ile kaydı kapsar. Çoklu seçimde her dosya eşit pay alır. Yüzde süre tahmini değildir. Kitap kaydı tamamlandığında görünür. İptal tamamlanan kitaplara dokunmaz.

Aşağıdaki test paketi dev.dinlebi.dfki.uxtest kimliğiyle ayrı kurulur. Üretilen örnek PDF’leri ve test ayarlarını her koşuda yeniler. Belge seçici çağrısını yakalayıp örnek belge döndürür. Fiziksel cihazda ses çıkışını sıfırlayarak DFKI oynatmasını kontrol eder. Yalnız bu test paketinde Supertonic ağırlıkları hariç tutulur. Asıl telefon paketini üretirken -PuxTest kullanma.

```sh
./gradlew :app:assembleDebug -PuxTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am instrument -w dev.dinlebi.dfki.uxtest/dev.dinlebi.UxTest
```

W888 kontrol sonuçları ve örnek ekranlar tests/ux-0.4.2/ içinde. Gerçek mikrofon, galeri izni, kulaklık, uzun süreli ekran kilidi ve sistem dosya seçicisinin içindeki gezinme bu testin kapsamı dışında.

## 0.4.3 · Kilit ekranı ve kapaklar

Android arka plandaki WebView işlemini kapattığında Reader çalmayı sürdürür. Ekrana dönüldüğünde arayüz tekrar açılır. Kapak önizlemeleri geçici dosyadır. Kaydet, yeni görseli ayrı bir dosyaya yazar ve kitap bilgileri kaydedilince eski kapağı kaldırır. Ortam oturumu hızlı ileri ve geri komutlarını da bildirir.

Ayrı test paketinde aşağıdaki iki koşuyu kullan. Galeri testi İndirilenler’de Kurk-Mantolu-Madonna-kapak.jpg dosyasını arar. Sadece üretilen kapaklarla denemek için gallery yerine cover kullan. Oynatma testi için yeni bir test kitaplığı kullan. DinleDevice günlüğünde LOCK_READY göründüğünde ekranı kapat, WAKE_READY göründüğünde aç. Android 10 ve üstünde, test arayüz işlemini 15. saniyede bilerek kapatır.

```sh
adb shell am instrument -w -e mode play dev.dinlebi.dfki.uxtest/dev.dinlebi.DeviceTest
adb shell am instrument -w -e mode gallery dev.dinlebi.dfki.uxtest/dev.dinlebi.DeviceTest
```

W888 sonuçları tests/ux-0.4.3/ içinde. 60 sayfalık örnekte 1,5× sessiz oynatma 10 dakikada 94 parça ilerledi. Yaklaşık 450 ms aralıklarla alınan örneklerde sabit konum gözlenmedi. bufferSamplesMs örnekleme aralıklarının toplamıdır ve duyulan boşluk süresini ölçmez. Kulaklık düğmesi Android medya oturumu üzerinden, bağlantı kesilmesi alıcı doğrudan çağrılarak sınandı. Fiziksel aksesuar kullanılmadı.
