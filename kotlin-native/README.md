# APK Modder Pro — Kotlin/Native Sürümü

Bu klasör, web uygulamasındaki tüm çekirdek özelliklerin **tamamen Kotlin/Native** ile yazılmış bağımsız masaüstü/CLI (komut satırı) sürümünü içerir.

> **Önemli Not:** AI Studio ortamı yalnızca web önizlemesi (Node.js/Vite) çalıştırdığı ve `kotlinc-native` / JDK / Gradle / Android SDK araçları bu sunucuda kurulu olmadığı için native ikili dosya (binary) bu ortamda derlenemez. Projeyi GitHub'a aktarıp kendi bilgisayarınızda aşağıdaki adımlarla derleyip çalıştırabilirsiniz.

## Özellikler ve Web Uygulaması Eşleşmesi

| Web Modülü | Kotlin/Native Karşılığı | Açıklama |
|---|---|---|
| `utils/zipManager.ts` | `ZipEngine.kt` + `ZlibCodec` | Gerçek ZIP/APK okuyucu, CRC-32 doğrulamalı yeniden paketleyici (`platform.zlib` ile DEFLATE/INFLATE), sıralı dosya ağacı ve path traversal koruması |
| `utils/manifestParser.ts` | `ManifestParser.kt` | Binary AndroidManifest.xml (AXML `RES_STRING_POOL_TYPE`, UTF-8 ve UTF-16LE) ve metin XML ayrıştırıcı |
| `components/HexViewer.tsx` | `HexViewer.kt` | 16 baytlık satırlarla ANSI renkli Hex/ASCII ikili görüntüleyici |
| `utils/signingEngine.ts` | `SigningEngine.kt` + `BinaryUtils.kt` | Saf Kotlin RFC 3174 SHA-1 ile 72 bayt satır katlamalı `META-INF/MANIFEST.MF` ve `CERT.SF`; yerel `zipalign` + `apksigner` / `jarsigner` ile gerçek PKCS#7 / V1 / V2 / V3 imzalama |
| `services/geminiService.ts` | `GeminiClient.kt` | Ktor ile backend proxy (`APK_MODDER_API_URL`) veya doğrudan `GEMINI_API_KEY` ortam değişkeni üzerinden Gemini Interactions API (`gemini-helium`) |
| `components/CruiseMode.tsx` | `CruiseEngine.kt` | Seyir Modu (doğal dil ile planlı dosya değiştirme, ekleme, silme + binary AXML koruması) |
| `components/Terminal.tsx` | `TerminalLogger.kt` | Renkli, zaman damgalı, araç etiketli terminal günlük sistemi |
| Apktool / Baksmali / Smali / Ghidra | `ExternalToolchain.kt` | Sistemde kurulu `apktool 2.12.x`, `baksmali.jar`, `smali.jar`, `analyzeHeadless` (Ghidra), `zipalign` ve `apksigner` araçlarını güvenli kabuk argüman kaçışı ile çalıştırır |

## Gereksinimler

- **JDK 17+**
- **Gradle 8.x+** (veya IntelliJ IDEA / Android Studio ile açabilirsiniz)
- Linux / macOS için **zlib geliştirme kütüphanesi** (`sudo apt install zlib1g-dev` veya macOS Xcode CLI araçları) ve **libcurl** (`sudo apt install libcurl4-openssl-dev`)
- İsteğe bağlı harici araçlar: `apktool` (2.12.x), `baksmali.jar`, `smali.jar`, Ghidra (`analyzeHeadless`), Android Build Tools (`zipalign`, `apksigner`), `jarsigner`

## Derleme ve Çalıştırma

```bash
cd kotlin-native

# Etkileşimli modda derle ve çalıştır
gradle runDebugExecutableNative

# Release binary oluştur
gradle linkReleaseExecutableNative
./build/bin/native/releaseExecutable/apkmodder.kexe
```

## AI Ayarları (Ortam Değişkenleri)

API anahtarınızı kaynak koda asla yazmayın. Aşağıdakilerden birini ortam değişkeni olarak tanımlayın:

```bash
# Önerilen: Bu repodaki Express backend proxy adresini kullan
export APK_MODDER_API_URL="http://localhost:3000"

# Alternatif: Doğrudan Gemini API çağrısı
export GEMINI_API_KEY="ANAHTARINIZ"
```

## Örnek Kullanım

```text
apkmodder> open ornek.apk
apkmodder> info
apkmodder> ls res/
apkmodder> hex AndroidManifest.xml 512
apkmodder> cat res/values/strings.xml
apkmodder> analyze smali/com/example/MainActivity.smali
apkmodder> cruise "Uygulama adını Pro olarak değiştir"
apkmodder> tools
apkmodder> apktool d ornek.apk decoded_app
apkmodder> apktool b decoded_app rebuilt.apk
apkmodder> baksmali classes.dex smali_out /path/to/baksmali.jar
apkmodder> smali smali_out classes_mod.dex /path/to/smali.jar
apkmodder> ghidra ./ghidra_proj MyProj libnative.so
apkmodder> build cikti_mod.apk --keystore debug.keystore --alias androiddebugkey --pass android --v2
```

## Mimari Not: Kotlin/Native vs Android APK GUI

- **Kotlin/Native**, doğrudan Linux/macOS/Windows yerel ikili dosyasına (JVM olmadan) derlenir.
- `apktool.jar`, `baksmali.jar` ve `Ghidra` JVM tabanlı araçlar olduğu için Kotlin/Native uygulaması bunları `ExternalToolchain.kt` aracılığıyla harici süreç olarak çağırır.
- Android cihaz üzerinde dokunmatik arayüzle çalışan bir `.apk` uygulaması geliştirmek isterseniz aynı çekirdek sınıfları (`Models.kt`, `ManifestParser.kt`, `BinaryUtils.kt`, `SigningEngine.kt`, `CruiseEngine.kt`) doğrudan **Kotlin/JVM + Jetpack Compose** veya **Compose Multiplatform** projesine taşıyabilirsiniz.
