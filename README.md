# nasTV

Ağdaki NAS'ta duran film ve dizileri Plex tarzı bir arayüzle gösteren ve oynatan Android uygulaması.

- **NAS'ı ağda kendisi bulur**: Wi-Fi ağını tarar, paylaşımları ve klasörleri listeler; SMB1/2/3 destekler, sunucu kurulumu gerekmez. Film ve dizileri Plex adlandırmasından tanır (`Film (2021)/…`, `Dizi/Season 01/Dizi - S01E02.mkv`, `{imdb-tt…}` etiketleri).
- **Hesap/anahtar gerektirmeyen bilgi kaynakları**: Cinemeta ve IMDb (afiş, arka plan, özet, puan, oyuncular, bölüm adları), Wikidata ve Türkçe Vikipedi (Türkçe ad ve özet).
- **Oynatıcı**: ExoPlayer (Media3) ve FFmpeg ses çözücüsü. MKV/MP4/AVI, HEVC, DTS, AC3 ve TrueHD oynatır. Kaldığı yerden devam eder, bölüm bitince sıradakine geçer, ses ve altyazı parçası seçilebilir.
- **Otomatik Türkçe altyazı**: dosyada ya da yanında Türkçe altyazı yoksa OpenSubtitles (Stremio'nun açık eklentisi, dosya imzasıyla) ve Podnapisi'de anahtarsız arar, en uygununu indirir. Windows-1254 kodlu altyazıları UTF-8'e çevirir. İstenirse altyazıyı NAS'a `.tr.srt` olarak da kaydeder.

## Kurulum

1. [Releases](../../releases) sayfasından son `nasTV-*.apk` dosyasını indirip telefona kurun.
2. Ana sayfada **Ağda NAS ara** → cihazı seç → kullanıcı adı/şifre → paylaşım → klasör (ör. `plex`) → **Bu klasörü kullan**.
3. Tarama ve bilgi indirme kendiliğinden başlar.

## Derleme

Her `main` push'unda GitHub Actions imzalı release APK'sını üretir ve Releases'a ekler. Yerelde derlemek için:

```
./gradlew assembleRelease
```

Not: Güncellemelerin üst üste kurulabilmesi için APK her zaman `keystore/nastv.jks` ile imzalanır. Bu anahtar yalnızca kişisel kullanım içindir.

## Android TV

Aynı APK Android TV / Google TV'ye kurulduğunda kumandaya uygun TV arayüzüyle açılır (ana sayfa önizlemesi, raflar, D-pad ile oynatıcı). Kütüphane, izleme durumu ve ayarlar NAS'taki `.nastv` klasöründen geldiği için telefonla TV aynı veriyi paylaşır.
