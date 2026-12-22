# Memo Everything — iPhone uygulaması

Android uygulamasının SwiftUI ile yazılmış iOS sürümü. Ekranlar, prova akışı, ayarlar ve 7 dildeki metinler Android ile aynıdır; metin ayrıştırıcı, tarama temizliği, Word/Fountain/FDX dönüştürücüleri ve yedek dosyası biçimi satır satır aynı kurallarla çalışır. Bir telefondaki yedek dosyası diğerine aktarılabilir; ekip provası grupları iki platformda ortaktır.

## Derleme

Gerekenler: macOS, Xcode 16 veya üzeri, [XcodeGen](https://github.com/yonaskolb/XcodeGen).

```sh
cd ios
brew install xcodegen
xcodegen generate
open MemoEverything.xcodeproj
```

Xcode projesi depoya eklenmez; `project.yml` dosyasından üretilir. İlk açılışta Swift paketleri indirilir (sherpa-onnx, Firebase, Google Sign-In). Gerçek cihazda çalıştırmak için Xcode'da **Signing & Capabilities** altında kendi ekibini seç.

### Ücretsiz (Personal Team) hesapla çalıştırma

Ücretsiz Apple hesabı **Sign in with Apple** yetkisini desteklemez ve `com.memoeverything.app` paket kimliği asıl geliştirici hesabına kayıtlıdır; Xcode bu durumda "Cannot create a iOS App Development provisioning profile" der. İki yol var:

- **Önerilen:** App Store Connect → Users and Access'ten seni asıl ekibe (Developer rolüyle) eklesinler; Xcode'da o ekibi seç. Her şey (Apple ile giriş, ekip provası) mağazadaki gibi çalışır.
- **Yalnızca deneme için:** Xcode'da **Signing & Capabilities** altında "Sign in with Apple" kutusunu kaldır (×) ve paket kimliğini kendine özel bir değere çevir (örneğin `com.adin.memoeverything`). Xcode projesi ve yetki dosyası depoya girmez; bu değişiklik yalnızca senin makinende kalır, `xcodegen generate` sonrasında yeniden yapılır. Bu derlemede Apple ile giriş çalışmaz; Google ile giriş ve ekip provası için `GoogleService-Info.plist` yine gerekir.

Metin kurallarının testleri (Android'deki JUnit testlerinin aynısı):

```sh
cd ios/MemoCore
swift test
```

**iOS app** iş akışı (`.github/workflows/ios.yml`) her `ios/` değişikliğinde testleri çalıştırır, uygulamayı simülatör ve iPhone için derler ve imzasız `Memo-Everything-unsigned.ipa` dosyasını yükler.

## Yapı (MVVM)

Ekranlar SwiftUI view'larıdır; her özelliğin durumu ve davranışı kendi ViewModel'indedir. View'lar yalnızca kök `AppViewModel`'i gözler; alt ViewModel'lerdeki her değişiklik köke iletilir.

| Klasör | İçerik |
| --- | --- |
| `MemoCore/` | Platformdan bağımsız kurallar (Swift paketi, testleri `swift test`): `ScriptScene` (Android `Scene`), `OcrText`, `TextColumns`, `ScriptFormats`, `LanguageGuess`, `ScriptLibrary`, `VoiceCast`, `EnsembleRules`. |
| `MemoEverything/App` | Giriş noktası `MemoEverythingApp`, UIKit olayları için `AppDelegate` (Firebase, ses oturumu, arka plan indirmesi), çeviriler (`Strings`). |
| `MemoEverything/Models` | Ekranlar, dialoglar ve ses motoru gibi uygulama tipleri. |
| `MemoEverything/ViewModels` | `AppViewModel` (ekran geçişleri, dialog ve mesajlar, yaşam döngüsü) ve altındaki özellik ViewModel'leri: `ScriptSession` (açık metin), `HomeViewModel`, `EditorViewModel`, `ImportViewModel`, `LinesViewModel`, `RehearsalViewModel`, `VoiceCastViewModel`, `StudioViewModel`, `SettingsViewModel`, `PremiumViewModel`. Her biri `AppFeature` ile diğerlerine kök üzerinden ulaşır. |
| `MemoEverything/Controllers` | Sistem ve sunucu işleri: `DeviceVoiceController` (AVSpeechSynthesizer), `HandsFreeController` (Speech), `NeuralVoiceController` (sherpa-onnx), `StudioVoicesController`, `BillingController` (StoreKit 2), `EnsembleController` (Firebase), `FeedbackController`, `ImportBackgroundController`, `Importers` (PDFKit + Vision). |
| `MemoEverything/Views` | SwiftUI ekranları; renkler, ölçüler ve ikonlar Android ile aynı. |
| `MemoEverything/Resources` | `scripts/convert_resources.py` ile Android `res/` klasöründen üretilen çeviriler ve vektör ikonlar. |

Android metinleri değişince çevirileri yeniden üret:

```sh
python3 ios/scripts/convert_resources.py
```

Google Play, Android yedeklemesi ve Filmler klasörü gibi platforma özgü ifadeler `scripts/ios_strings.json` içinde iOS karşılıklarıyla 7 dilde tutulur.

## Android'den farkları

| Android | iOS |
| --- | --- |
| Google Play Billing, `memo_premium` (monthly/yearly) | StoreKit 2, App Store Connect'te bir abonelik grubunda `memo_premium_monthly` ve `memo_premium_yearly` |
| ML Kit metin tanıma | Apple Vision (cihazda, çevrimdışı) |
| PdfBox | PDFKit |
| Android TextToSpeech | AVSpeechSynthesizer; ses seçimi **Ayarlar → Prova sesi** |
| SpeechRecognizer | Speech çerçevesi; destekleniyorsa cihaz içi tanıma |
| Sistem indirme yöneticisi | Arka plan `URLSession` (uygulama kapalıyken de iner) |
| Filmler › Memo Everything | Fotoğraflar › Memo Everything albümü |
| Android otomatik yedekleme | iCloud/bilgisayar yedeği; yapay zekâ ses modeli yedeğe girmez |

Premium test anahtarı (**Ayarlar → Premium → Test modu**) yalnızca Debug derlemelerinde görünür.

## Ekip provası (Firebase)

Android ile aynı Firebase projesini ve `firestore.rules` kurallarını kullanır.

1. Firebase konsolunda projeye `com.memoeverything.app` paket kimliğiyle bir **iOS uygulaması** ekle.
2. İndirilen `GoogleService-Info.plist` dosyasını `ios/` klasörüne koy (`ios/GoogleService-Info.plist`).
3. Google ile giriş için dosyadaki `REVERSED_CLIENT_ID` değerini `project.yml` içindeki `GOOGLE_REVERSED_CLIENT_ID` ayarına yaz.
4. `xcodegen generate` ile projeyi yeniden üret.

Dosya yoksa uygulama derlenir ve ekip provası kartı gizlenir. Davet linkleri (`memoeverything://join/KOD` ve `https://caglar-yildiz.github.io/Script-prep/join/?c=KOD`) iPhone'da da uygulamayı açar.

## App Store

- Paket kimliği: `com.memoeverything.app`, en düşük iOS 16.
- Arşiv: Xcode'da **Product → Archive**, sonra **Distribute App**.
- İzin açıklamaları (mikrofon, konuşma tanıma, kamera, Fotoğraflar) 7 dilde `*.lproj/InfoPlist.strings` dosyalarında.
- Gizlilik politikası Android ile aynı: https://caglar-yildiz.github.io/Script-prep/
