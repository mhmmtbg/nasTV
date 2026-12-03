# nasTV

Ağdaki NAS'ta duran film ve dizileri Plex tarzı bir arayüzle gösteren ve oynatan Android uygulaması.

- **NAS'a doğrudan SMB (2/3) ile bağlanır**: sunucu kurulumu gerekmez. Klasörü tarar, film ve dizileri Plex adlandırmasından tanır (`Film (2021)/…`, `Dizi/Season 01/Dizi - S01E02.mkv`, `{tmdb-123}` etiketleri).
- **TMDB'den Türkçe bilgi çeker**: afiş, arka plan, özet, tür, puan, oyuncular ve bölüm adları.
- **Oynatıcı**: ExoPlayer (Media3) ve FFmpeg ses çözücüsü. MKV/MP4/AVI, HEVC, DTS, AC3 ve TrueHD oynatır. Kaldığı yerden devam eder, bölüm bitince sıradakine geçer, ses ve altyazı parçası seçilebilir.
- **Otomatik Türkçe altyazı**: dosyada ya da yanında Türkçe altyazı yoksa OpenSubtitles.com, SubDL ve Podnapisi'de arar, en uygununu indirir (OpenSubtitles'ta dosya imzasıyla birebir eşleşme). Windows-1254 kodlu altyazıları UTF-8'e çevirir. İstenirse altyazıyı NAS'a `.tr.srt` olarak da kaydeder.

## Kurulum

1. [Releases](../../releases) sayfasından son `nasTV-*.apk` dosyasını indirip telefona kurun.
2. **Ayarlar** sekmesinde:
   - NAS yolu: `smb://192.168.1.20/paylasim/plex`, kullanıcı adı ve şifre → *Bağlantıyı test et*
   - TMDB API anahtarı (ücretsiz, themoviedb.org → Ayarlar → API)
   - İsteğe bağlı: OpenSubtitles API anahtarı ve SubDL API anahtarı (Podnapisi anahtarsız çalışır)
3. **Kaydet ve tara** düğmesine basın.

## Derleme

Her `main` push'unda GitHub Actions imzalı release APK'sını üretir ve Releases'a ekler. Yerelde derlemek için:

```
./gradlew assembleRelease
```

Not: Güncellemelerin üst üste kurulabilmesi için APK her zaman `keystore/nastv.jks` ile imzalanır. Bu anahtar yalnızca kişisel kullanım içindir.

## Yol haritası

- Android TV sürümü (Leanback/D-pad arayüzü)
