# Amaç hız (R8 iyileştirmeleri); adlar değiştirilmez, yansıma kullanan kütüphaneler olduğu gibi kalır.
-dontobfuscate
-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature,SourceFile,LineNumberTable
# SMB: sınıfları ada göre yükler, şifreleme sağlayıcısı BouncyCastle
-keep class jcifs.** { *; }
-keep class org.bouncycastle.** { *; }
-dontwarn jcifs.**
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn javax.servlet.**
-dontwarn javax.naming.**
-dontwarn javax.security.**
-dontwarn org.ietf.jgss.**
-dontwarn sun.security.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
# FFmpeg ses çözücü (JNI)
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class androidx.media3.decoder.** { *; }
# Kayıtlı veri modelleri
-keep class com.mhmmtbg.nastv.data.** { *; }
