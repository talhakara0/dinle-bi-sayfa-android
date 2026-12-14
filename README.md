# Dinle Bi’ Sayfa

Kendi PDF kitaplarını Android cihazında Türkçe dinle. Kitaplık boş başlar. Hesap, API anahtarı, sunucu veya ayrıca model indirme gerekmez.

**[Android APK indir](https://github.com/talhakara0/dinle-bi-sayfa-android/releases/latest/download/Dinle-Bi-Sayfa-0.2.0.apk)** · Android 8.0 ve üzeri · Güncel Android System WebView önerilir.

## İlk kitap

1. PDF ekle ile bir veya birden çok belge seç. Dosyalar uygulamasından paylaşabilir veya Birlikte aç menüsünü kullanabilirsin.
2. Kitap adını, yazarı ve koleksiyonu düzenle. Kapağı galeriden seçebilir, PDF kapağını kullanabilir veya başlıktan oluşturabilirsin. Bunları daha sonra oynatıcıda kapağa dokunarak değiştirebilirsin.
3. Dinle'ye dokun. İlk sesin hazırlanması cihaz hızına göre zaman alır. Metin görünümünde bir cümleye dokunarak o konumdan başla.
4. Bölümleri görmek için yukarı kaydır. İndirme düğmesi ilgili bölümün sesini cihazda önceden üretir. Durdurma simgesi sadece o bölümü oynatır.

Kitaplıkta favoriler, devam edenler, bitenler, okunacaklar ve kendi koleksiyonların bulunur. Oynatıcı 15 saniye atlama, hız, uyku zamanlayıcısı, ayraç, yazılı ve sesli notları destekler. Telefonun medya oturumu kilit ekranı ve uyumlu kulaklık kontrollerine bağlanır. Ana sayfadaki ay veya güneş düğmesi temayı değiştirir.

## Ses ve kapak

İlk sayfada az metin varsa uygulama gömülü bir kapak görseli arar. Uygun bir görsel bulamazsa ilk sayfayı işler. Otomatik seçim her PDF için doğru olmayabilir. Özel kapağını kitap bilgilerinden değiştirebilirsin.

Seslendirme bazı Türkçe kısaltmaları açar, seçili büyük harfli kelimelere hafif vurgu yapar ve noktalama işaretlerine göre duraklar. Yeni içe aktarımlarda uzun metinleri mümkün olduğunda cümle veya yan cümle sonunda böler. Bazı büyük harfli baskı künyelerini başlangıçta atlar. PDF dosyası değişmez. 0.1.0 ile hazırlanmış sesler dinlendikçe yeniden üretilir. Eski bölümleri önceden hazırlamak için indirme düğmesini tekrar kullan.

## Veriler ve sınırlar

- Uygulamanın internet izni yoktur. Android dosya seçicisinde seçtiğin bulut sağlayıcısı bir dosyayı indirmek için bağlantı kullanabilir.
- PDF, kapaklar, notlar, oluşturulan ses ve ilerleme bu telefonda uygulama alanında tutulur. Uygulamayı kaldırmak veya verilerini temizlemek bu kopyaları ve notları siler. Mikrofon yalnızca sesli not için istenir.
- Metin katmanı gerekir. Görüntü olarak taranmış belgeleri önce OCR işleminden geçir. Parolalı, çok sütunlu veya özel fontlu PDF'lerde okuma sırası ve karakterler sorunlu olabilir.
- Bölüm algılama önce PDF yer imlerine, sonra başlıklara bakar. Bulamazsa sekiz sayfalık gruplar kullanır. Bölüm başlangıcını elle belirleyebilirsin.
- Süreler ses üretildikçe düzeltilen tahminlerdir. Sayılar ve kısaltmalar okunurken kelime işaretlemesi kayabilir. Yüksek hızlarda tamponlama olabilir. 48 kHz tek kanallı ses saatte yaklaşık 346 MB yer kullanır. Otomatik temizleme yoktur.
- Ses EMA Lightning ile yapay olarak üretilir. Model ve bağımlılık bildirimleri licenses klasöründedir.

## Derleme

JDK 17 ve Android SDK 35 ile ANDROID_HOME değişkenini ayarla veya local.properties içinde sdk.dir belirt.

```sh
./gradlew lintDebug assembleDebug
./gradlew installDebug
```

Windows'ta gradlew.bat kullan. İlk derleme Gradle ve Maven bağımlılıklarını indirir. ONNX dosyaları depodadır. Kendi imzanı kullanan bir APK ile yayımlanan APK birbirinin üzerine kurulamaz. Denemeleri ayrı cihaz veya emülatörde yap.

## Kaynak düzeni

- Books.java PDFBox ile metni, Android PdfRenderer ile ilk sayfayı alır.
- Voice.java EMA Lightning grafikleri için sözcük zamanlamasını ve sesi üretir.
- Reader.java medya oturumunu, oynatma sırasını ve ön hazırlığı yönetir.
- MainActivity.java yerel arayüz, dosya seçimi ve sesli notları bağlar.
- app/src/main/assets içindeki HTML, CSS ve JavaScript yalnızca uygulama içindeki kaynakları kullanır.

## Cihaz notu

UNIWA W888 / Android 11 üzerinde zorla durdurmanın hemen ardından Android System WebView ilk denemede başlamayabiliyor. Bu durumda uygulama küçük bir yerel kitaplık açar. Ana ekrana dönüp uygulamayı simgesinden yeniden açtığında tam görünüm tekrar denenir. Normal arka plan oynatması için uygulamayı zorla durdurma.
