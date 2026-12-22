// The app's public pages: privacy policy, terms of use, support and account deletion, in English
// and Turkish (other languages get English). The App Store and Google Play link to these; Google
// Play's Data safety form asks for the account deletion page.

export const LEGAL_PAGES = ["/privacy", "/terms", "/support", "/delete-account"] as const;
export type LegalPage = (typeof LEGAL_PAGES)[number];

type Language = "en" | "tr";
const UPDATED = "2026-12-18";
const ISSUES = "https://github.com/caglar-yildiz/Script-prep/issues";
const EULA = "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/";

/** Picks the page language from ?lang= first, then the browser's languages. */
export function pageLanguage(url: URL, acceptLanguage: string | null): Language {
  const asked = (url.searchParams.get("lang") ?? acceptLanguage ?? "").toLowerCase().trim();
  return asked.startsWith("tr") ? "tr" : "en";
}

function escape(text: string): string {
  return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
}

function contactLine(language: Language, email: string): string {
  if (!email) {
    return language === "tr"
      ? `Bize <a href="${ISSUES}">${ISSUES.replace("https://", "")}</a> adresinden ya da uygulamanın App Store veya Google Play sayfasındaki geliştirici iletişim bilgilerinden ulaşabilirsin.`
      : `You can reach us at <a href="${ISSUES}">${ISSUES.replace("https://", "")}</a> or through the developer contact details on the app’s App Store or Google Play page.`;
  }
  const link = `<a href="mailto:${escape(email)}">${escape(email)}</a>`;
  return language === "tr" ? `Bize ${link} adresinden yazabilirsin.` : `Write to us at ${link}.`;
}

const TEXT: Record<LegalPage, Record<Language, { title: string; body: (email: string) => string }>> = {
  "/privacy": {
    en: {
      title: "Privacy Policy",
      body: (email) => `
<p>Memo Everything helps you learn lines. This policy explains what the app does with your information. In short: your texts stay on your phone unless you use a feature that needs to send them, we never sell data, and there are no ads or tracking across apps.</p>
<h2>What stays on your phone</h2>
<p>The texts and scripts you add, your practice results, your recordings and self-tapes, director’s notes and prepared voices, and your settings are stored only on your device. We cannot see them. Deleting the app deletes them. Self-tapes you save go to your Photos library. On Android, if backup is on for your Google account, Android includes your texts and settings in that backup (stored by Google); you can also export your texts to a file yourself.</p>
<h2>The on-device AI voice</h2>
<p>If you download the AI voice, its model files come from Hugging Face (huggingface.co); like any download, that server sees your IP address. The AI voice then runs entirely on your phone and your texts are not sent anywhere.</p>
<h2>Studio voices (Premium)</h2>
<p>When you choose to prepare studio voices for a script, the script’s text (its title, character names and lines) is sent through our server to Google’s Gemini AI (Gemini API and Vertex AI by Google Cloud). The AI writes director’s notes for each line and produces the spoken audio, which is then saved on your phone. The app asks before sending a script.</p>
<ul>
<li>Our server (run on Cloudflare) passes the text to Google and returns the answer. It does not store the text of your scripts.</li>
<li>To enforce monthly allowances, our server keeps, per anonymous user id: how many lines were prepared each month and a one-way fingerprint (hash) of each script prepared, which cannot be turned back into the text. Monthly records are deleted after 13 months. The fingerprints of scripts you unlocked, your Premium end date and the store’s purchase identifiers for extra scripts are kept so those scripts stay unlocked.</li>
<li>Google processes the text as our service provider under its paid API terms, which do not allow Google to use it to train its models.</li>
</ul>
<h2>Scanned pages and page photos</h2>
<p>When you import a scanned PDF (pages without a text layer) or photos of script pages, your phone reads the text itself (Apple’s Vision or Google’s ML Kit); the images never leave your phone. The text read is then sent through our server, a few pages at a time, to an AI service: Google’s Gemini or Anthropic’s Claude. It tells the play from covers, prefaces and notes, repairs what the recognition misread and, at the end, checks which names in the text are characters. Our server does not store the text; it keeps only how many pages each anonymous user id had tidied that month, to enforce a monthly limit, and deletes those counts after 13 months. Google and Anthropic process the text as our service providers under their paid API terms, which do not allow them to use it to train their models. Without an internet connection, or past the monthly limit, the phone’s own reading is kept and nothing is sent. Photos taken for an import are deleted once they are read.</p>
<h2>Your anonymous id</h2>
<p>Studio voices and ensemble rehearsal use Firebase Authentication (Google) to give your app an anonymous id, so allowances and groups belong to you. It is not linked to your name, email or phone unless you link an Apple or Google account, or an email and password, for ensemble rehearsal.</p>
<h2>Ensemble rehearsal</h2>
<p>If you create or join a group, the following is stored in Google Cloud Firestore and visible to the members of that group: the name you type, the shared text, the roles you take and the lines you record for the group. If you link an Apple or Google account, its email address (which may be an Apple private relay address) is stored with your account so you can sign in on other devices. If you sign in with an email and password instead, Firebase Authentication stores that email address and a protected (hashed) form of the password, and sends you emails to verify the address and, when you ask, to reset the password. We never see your password.</p>
<h2>Usage statistics and crash reports (Android)</h2>
<p>The Android app uses Google Analytics for Firebase and Firebase Crashlytics (Google) so we can see which steps new users reach and fix crashes. It sends: which app steps happened (for example that the app tour was finished or skipped, that a first text was saved, that a rehearsal started or finished, with the text type and practice mode), a random app instance id, the app version, the device model, the Android version, language and approximate country, and, after a crash, the crash details. It never sends your texts, titles, character names, lines or recordings. The advertising ID is not collected and the data is not used for ads. Google keeps this data under its own retention settings (Analytics data for up to 14 months).</p>
<h2>Purchases</h2>
<p>Subscriptions and extra scripts are sold by Apple (App Store) or Google (Google Play). We never see your payment details. The app sends us the store’s purchase identifier so our server can confirm the purchase with Apple or Google.</p>
<h2>Microphone, speech recognition, camera and photos</h2>
<p>The microphone is used when you record lines or use hands-free cues. Hands-free cues use your phone’s speech recognition, which Apple or Google may process on the device or on their servers under their own terms. The camera is used for self-tapes and photographing script pages. Recordings and self-tapes stay on your phone unless you share a recording with your group; page photos are read as described under “Scanned pages and page photos”.</p>
<h2>What we don’t do</h2>
<p>No advertising, no tracking across apps or websites, no use of the advertising ID, and no selling or sharing of personal data with data brokers.</p>
<h2>Deleting your data</h2>
<ul>
<li>In the app: Settings → Delete account removes your ensemble identity, the groups you created (with their recordings) and your recordings in groups you joined.</li>
<li>Deleting the app removes everything stored on your phone.</li>
<li>To have the studio voices allowance records for your id deleted sooner, contact us.</li>
</ul>
<h2>Children</h2>
<p>Memo Everything is not directed at children under 13 and we do not knowingly collect their personal data.</p>
<h2>Your rights</h2>
<p>Depending on where you live (for example under the GDPR or Turkey’s KVKK), you may ask to access, correct or delete your personal data, or object to its processing. ${contactLine("en", email)}</p>
<h2>Changes</h2>
<p>If this policy changes, the new version is posted here with a new date.</p>`,
    },
    tr: {
      title: "Gizlilik Politikası",
      body: (email) => `
<p>Memo Everything replik ezberlemene yardım eder. Bu politika, uygulamanın bilgilerinle ne yaptığını anlatır. Kısaca: metinlerin, göndermeyi gerektiren bir özelliği kullanmadıkça telefonunda kalır; veri satmayız; reklam ve uygulamalar arası takip yoktur.</p>
<h2>Telefonunda kalanlar</h2>
<p>Eklediğin metinler ve senaryolar, çalışma sonuçların, kayıtların ve self-tape videoların, yönetmen notları ve hazırlanan sesler ile ayarların yalnızca cihazında saklanır. Biz bunları göremeyiz. Uygulamayı silmek bunları da siler. Kaydettiğin self-tape’ler Fotoğraflar arşivine gider. Android’de Google hesabın için yedekleme açıksa Android, metinlerini ve ayarlarını bu yedeğe ekler (Google tarafından saklanır); metinlerini kendin de bir dosyaya aktarabilirsin.</p>
<h2>Cihaz üstü yapay zekâ sesi</h2>
<p>Yapay zekâ sesini indirirsen model dosyaları Hugging Face’ten (huggingface.co) gelir; her indirmede olduğu gibi o sunucu IP adresini görür. Sonrasında yapay zekâ sesi tamamen telefonunda çalışır ve metinlerin hiçbir yere gönderilmez.</p>
<h2>Stüdyo sesleri (Premium)</h2>
<p>Bir senaryo için stüdyo seslerini hazırlamayı seçtiğinde, senaryonun metni (başlığı, karakter adları ve replikleri) sunucumuz üzerinden Google’ın Gemini yapay zekâsına (Gemini API ve Google Cloud Vertex AI) gönderilir. Yapay zekâ her replik için yönetmen notu yazar ve sesi üretir; ses telefonuna kaydedilir. Uygulama bir senaryoyu göndermeden önce sana sorar.</p>
<ul>
<li>Sunucumuz (Cloudflare üzerinde çalışır) metni Google’a iletir ve cevabı geri getirir. Senaryolarının metnini saklamaz.</li>
<li>Aylık hakları uygulayabilmek için sunucumuz anonim kullanıcı kimliğine bağlı olarak şunları tutar: her ay kaç replik hazırlandığı ve hazırlanan her senaryonun metne geri çevrilemeyen tek yönlü parmak izi (hash). Aylık kayıtlar 13 ay sonra silinir. Açtığın senaryoların parmak izleri, Premium bitiş tarihin ve ek senaryo satın alımlarının mağaza kimlikleri, o senaryolar açık kalsın diye saklanır.</li>
<li>Google metni hizmet sağlayıcımız olarak, ücretli API koşulları altında işler; bu koşullar Google’ın metni modellerini eğitmek için kullanmasına izin vermez.</li>
</ul>
<h2>Taranmış sayfalar ve sayfa fotoğrafları</h2>
<p>Taranmış bir PDF (metin katmanı olmayan sayfalar) ya da senaryo sayfası fotoğrafları aktardığında metni önce telefonun kendisi okur (Apple’ın Vision’ı ya da Google’ın ML Kit’i); görüntüler telefonundan çıkmaz. Okunan metin ardından birkaç sayfa bir arada sunucumuz üzerinden bir yapay zekâ hizmetine gönderilir: Google’ın Gemini’si ya da Anthropic’in Claude’u. Yapay zekâ oyunu kapak, önsöz ve notlardan ayırır, metin tanımanın yanlış okuduklarını düzeltir ve sonunda metindeki adlardan hangilerinin karakter olduğunu kontrol eder. Sunucumuz metni saklamaz; aylık sınırı uygulayabilmek için yalnızca anonim kullanıcı kimliği başına o ay kaç sayfa düzenlendiğini tutar ve bu sayıları 13 ay sonra siler. Google ve Anthropic metni hizmet sağlayıcılarımız olarak, ücretli API koşulları altında işler; bu koşullar onların metni modellerini eğitmek için kullanmasına izin vermez. İnternet yoksa ya da aylık sınır dolduysa telefonun kendi okuması kullanılır ve hiçbir şey gönderilmez. Aktarma için çekilen fotoğraflar okunduktan sonra silinir.</p>
<h2>Anonim kimliğin</h2>
<p>Stüdyo sesleri ve ekip provası, haklarının ve grupların sana ait olması için Firebase Authentication (Google) ile uygulamana anonim bir kimlik verir. Ekip provası için bir Apple ya da Google hesabı veya bir e-posta ve şifre bağlamadıkça bu kimlik adınla, e-postanla ya da telefonunla ilişkilendirilmez.</p>
<h2>Ekip provası</h2>
<p>Bir grup kurar ya da bir gruba katılırsan, şunlar Google Cloud Firestore’da saklanır ve o grubun üyeleri tarafından görülebilir: yazdığın ad, paylaşılan metin, aldığın roller ve grup için kaydettiğin replikler. Bir Apple ya da Google hesabı bağlarsan, diğer cihazlarında giriş yapabilmen için o hesabın e-posta adresi (Apple’ın gizli yönlendirme adresi olabilir) hesabınla saklanır. Bunun yerine e-posta ve şifreyle giriş yaparsan Firebase Authentication bu e-posta adresini ve şifrenin korumalı (karma) halini saklar; adresi doğrulaman ve istersen şifreni sıfırlaman için sana e-posta gönderir. Şifreni hiçbir zaman görmeyiz.</p>
<h2>Kullanım istatistikleri ve çökme raporları (Android)</h2>
<p>Android uygulaması, yeni kullanıcıların hangi adımlara ulaştığını görmek ve çökmeleri düzeltmek için Google Analytics for Firebase ve Firebase Crashlytics (Google) kullanır. Gönderilenler: uygulamada hangi adımların gerçekleştiği (örneğin tanıtım turunun bitirildiği ya da atlandığı, ilk metnin kaydedildiği, bir provanın başladığı ya da bittiği; metin türü ve çalışma moduyla), rastgele bir uygulama kimliği, uygulama sürümü, cihaz modeli, Android sürümü, dil ve yaklaşık ülke, ve bir çökmeden sonra çökmenin ayrıntıları. Metinlerin, başlıkların, karakter adların, repliklerin ya da kayıtların asla gönderilmez. Reklam kimliği toplanmaz ve bu veriler reklam için kullanılmaz. Google bu verileri kendi saklama ayarlarına göre tutar (Analytics verileri en fazla 14 ay).</p>
<h2>Satın alımlar</h2>
<p>Abonelikler ve ek senaryolar Apple (App Store) veya Google (Google Play) tarafından satılır. Ödeme bilgilerini hiçbir zaman görmeyiz. Uygulama, sunucumuzun satın alımı Apple ya da Google ile doğrulayabilmesi için mağazanın satın alma kimliğini bize gönderir.</p>
<h2>Mikrofon, konuşma tanıma, kamera ve fotoğraflar</h2>
<p>Mikrofon, replik kaydederken ve eller serbest ipuçlarında kullanılır. Eller serbest ipuçları telefonunun konuşma tanıma özelliğini kullanır; Apple veya Google bunu kendi koşulları altında cihazda ya da sunucularında işleyebilir. Kamera self-tape ve senaryo sayfası fotoğrafı için kullanılır. Kayıtlar ve self-tape’ler, bir kaydı grubunla paylaşmadıkça telefonunda kalır; sayfa fotoğrafları “Taranmış sayfalar ve sayfa fotoğrafları” bölümünde anlatıldığı gibi okunur.</p>
<h2>Yapmadıklarımız</h2>
<p>Reklam yok, uygulamalar ya da siteler arası takip yok, reklam kimliği kullanılmaz; kişisel veriler veri simsarlarına satılmaz ya da paylaşılmaz.</p>
<h2>Verilerini silmek</h2>
<ul>
<li>Uygulamada: Ayarlar → Hesabı sil; ekip kimliğini, kurduğun grupları (kayıtlarıyla birlikte) ve katıldığın gruplardaki kayıtlarını siler.</li>
<li>Uygulamayı silmek telefonundaki her şeyi siler.</li>
<li>Kimliğine ait stüdyo sesi hak kayıtlarının daha önce silinmesini istersen bize ulaş.</li>
</ul>
<h2>Çocuklar</h2>
<p>Memo Everything 13 yaş altındaki çocuklara yönelik değildir ve onların kişisel verilerini bilerek toplamayız.</p>
<h2>Hakların</h2>
<p>KVKK ve GDPR gibi düzenlemeler kapsamında kişisel verilerine erişmeyi, düzeltilmesini ya da silinmesini isteyebilir, işlenmesine itiraz edebilirsin. ${contactLine("tr", email)}</p>
<h2>Değişiklikler</h2>
<p>Bu politika değişirse yeni sürüm yeni tarihle bu sayfada yayımlanır.</p>`,
    },
  },
  "/terms": {
    en: {
      title: "Terms of Use",
      body: (email) => `
<p>By using Memo Everything you agree to these terms. On iPhone and iPad, Apple’s <a href="${EULA}">Standard End User License Agreement</a> also applies.</p>
<h2>The app</h2>
<p>Memo Everything is a tool for learning and rehearsing lines. The free version can be used without an account. Some features need Premium.</p>
<h2>Premium subscriptions</h2>
<ul>
<li>Premium is sold as a monthly or yearly subscription through the App Store or Google Play, at the price shown in the app before you buy.</li>
<li>Payment is charged to your store account. The subscription renews automatically unless you cancel at least 24 hours before the end of the current period. You can manage and cancel it in your App Store or Google Play account settings.</li>
<li>Any free trial ends when you buy a subscription, if one is offered.</li>
</ul>
<h2>Studio voices and extra scripts</h2>
<ul>
<li>Premium includes studio voices for a set number of scripts each calendar month, shown in the app. A script, once opened for studio voices, stays available.</li>
<li>Extra scripts are one-time purchases. Each one adds one script beyond the monthly allowance; it is used when you prepare a script that needs it and is not refundable once used, except where the law or the store’s policy says otherwise.</li>
<li>To keep the service fair and affordable, there are also limits on the number of lines prepared per month.</li>
<li>Director’s notes and voices are produced by AI. They can be imperfect, mispronounce words or misread a line; you can ask again for a line in the app.</li>
</ul>
<h2>Your content</h2>
<p>You keep all rights to the texts you add. Only add texts you have the right to use for your own rehearsal. Texts you share in a group are visible to its members; don’t share anything you are not allowed to share.</p>
<h2>Acceptable use</h2>
<p>Don’t use the app to break the law, to infringe other people’s rights, or to interfere with the service (for example by automated mass requests).</p>
<h2>Availability and liability</h2>
<p>We work to keep the app and studio voices available, but the services may change or be interrupted. The app is provided “as is”. To the extent the law allows, we are not liable for indirect damages or for losses caused by AI output, outages or lost data on your device. Nothing in these terms limits rights you have under consumer protection law.</p>
<h2>Changes and law</h2>
<p>We may update these terms; the new version is posted here with a new date. These terms are governed by the laws of the Republic of Türkiye, without prejudice to the mandatory consumer protection rules of your country of residence.</p>
<h2>Contact</h2>
<p>${contactLine("en", email)}</p>`,
    },
    tr: {
      title: "Kullanım Koşulları",
      body: (email) => `
<p>Memo Everything’i kullanarak bu koşulları kabul etmiş olursun. iPhone ve iPad’de Apple’ın <a href="${EULA}">Standart Son Kullanıcı Lisans Sözleşmesi</a> de geçerlidir.</p>
<h2>Uygulama</h2>
<p>Memo Everything replik ezberleme ve prova aracıdır. Ücretsiz sürüm hesap gerektirmez. Bazı özellikler Premium gerektirir.</p>
<h2>Premium abonelikler</h2>
<ul>
<li>Premium, App Store veya Google Play üzerinden, satın almadan önce uygulamada gösterilen fiyattan aylık ya da yıllık abonelik olarak satılır.</li>
<li>Ödeme mağaza hesabından alınır. Abonelik, mevcut dönem bitmeden en az 24 saat önce iptal edilmezse otomatik olarak yenilenir. Aboneliği App Store veya Google Play hesap ayarlarından yönetebilir ve iptal edebilirsin.</li>
<li>Ücretsiz deneme sunuluyorsa, abonelik satın aldığında deneme sona erer.</li>
</ul>
<h2>Stüdyo sesleri ve ek senaryolar</h2>
<ul>
<li>Premium, her takvim ayı uygulamada gösterilen sayıda senaryo için stüdyo seslerini içerir. Stüdyo seslerine açılan bir senaryo açık kalır.</li>
<li>Ek senaryolar tek seferlik satın alımlardır. Her biri aylık hakkın üzerine bir senaryo ekler; ihtiyaç duyan bir senaryoyu hazırladığında kullanılır ve kanun veya mağaza politikası aksini söylemedikçe kullanıldıktan sonra iade edilmez.</li>
<li>Hizmetin adil ve uygun fiyatlı kalması için aylık hazırlanan replik sayısında da sınırlar vardır.</li>
<li>Yönetmen notları ve sesler yapay zekâ tarafından üretilir. Kusurlu olabilir, bir kelimeyi yanlış telaffuz edebilir ya da bir repliği yanlış yorumlayabilir; uygulamada bir repliği yeniden isteyebilirsin.</li>
</ul>
<h2>İçeriğin</h2>
<p>Eklediğin metinlerin tüm hakları sende kalır. Yalnızca kendi provan için kullanma hakkına sahip olduğun metinleri ekle. Bir grupta paylaştığın metinler üyeleri tarafından görülebilir; paylaşma iznin olmayan bir şeyi paylaşma.</p>
<h2>Kabul edilebilir kullanım</h2>
<p>Uygulamayı yasaları çiğnemek, başkalarının haklarını ihlal etmek ya da hizmeti aksatmak (örneğin otomatik toplu isteklerle) için kullanma.</p>
<h2>Erişilebilirlik ve sorumluluk</h2>
<p>Uygulamayı ve stüdyo seslerini erişilebilir tutmaya çalışırız, ancak hizmetler değişebilir ya da kesintiye uğrayabilir. Uygulama “olduğu gibi” sunulur. Kanunun izin verdiği ölçüde dolaylı zararlardan ya da yapay zekâ çıktısı, kesintiler veya cihazındaki veri kaybından doğan kayıplardan sorumlu değiliz. Bu koşullardaki hiçbir hüküm tüketici mevzuatından doğan haklarını sınırlamaz.</p>
<h2>Değişiklikler ve hukuk</h2>
<p>Bu koşulları güncelleyebiliriz; yeni sürüm yeni tarihle burada yayımlanır. Bu koşullar, ikamet ettiğin ülkenin emredici tüketici koruma kuralları saklı kalmak üzere Türkiye Cumhuriyeti hukukuna tabidir.</p>
<h2>İletişim</h2>
<p>${contactLine("tr", email)}</p>`,
    },
  },
  "/support": {
    en: {
      title: "Support",
      body: (email) => `
<p>Need help with Memo Everything? ${contactLine("en", email)} Please tell us your phone model and what happened.</p>
<h2>Common questions</h2>
<ul>
<li><b>Restore Premium on a new phone:</b> open Premium and tap Restore purchases, signed in to the same Apple ID or Google account.</li>
<li><b>Cancel a subscription:</b> iPhone: Settings → your name → Subscriptions. Android: Google Play → Payments &amp; subscriptions.</li>
<li><b>Delete your account:</b> Settings → Delete account in the app. <a href="/delete-account?lang=en">More about deleting your account</a>.</li>
</ul>
<p><a href="/privacy?lang=en">Privacy Policy</a> · <a href="/terms?lang=en">Terms of Use</a></p>`,
    },
    tr: {
      title: "Destek",
      body: (email) => `
<p>Memo Everything ile ilgili yardıma mı ihtiyacın var? ${contactLine("tr", email)} Lütfen telefon modelini ve ne olduğunu yaz.</p>
<h2>Sık sorulanlar</h2>
<ul>
<li><b>Premium’u yeni telefona taşımak:</b> aynı Apple Kimliği veya Google hesabıyla Premium’u açıp Satın alımları geri yükle’ye dokun.</li>
<li><b>Aboneliği iptal etmek:</b> iPhone: Ayarlar → adın → Abonelikler. Android: Google Play → Ödemeler ve abonelikler.</li>
<li><b>Hesabını silmek:</b> uygulamada Ayarlar → Hesabı sil. <a href="/delete-account?lang=tr">Hesap silme hakkında ayrıntılar</a>.</li>
</ul>
<p><a href="/privacy?lang=tr">Gizlilik Politikası</a> · <a href="/terms?lang=tr">Kullanım Koşulları</a></p>`,
    },
  },
  "/delete-account": {
    en: {
      title: "Delete your account",
      body: (email) => `
<p>This page explains how to delete your Memo Everything account and the data that goes with it. Memo Everything is made by Çağlar Yıldız. You only have an account if you used ensemble rehearsal; everything else stays on your phone.</p>
<h2>In the app</h2>
<ol>
<li>Open Memo Everything and go to Settings.</li>
<li>Under “Ensemble rehearsal account”, tap <b>Delete account</b> and confirm.</li>
<li>If your account is linked to Google or Apple, confirm with that account when asked; if you sign in with an email, enter its password.</li>
</ol>
<h2>Without the app</h2>
<p>If you no longer have the app, ask us to delete your account. ${contactLine("en", email)} Write from the e-mail address you sign in with (or of the Google or Apple account linked to it), or tell us the name you used and the invite code of a group you were in. We delete the account within 30 days and let you know.</p>
<h2>What is deleted</h2>
<ul>
<li>Your ensemble identity: the name you typed and, if linked, your Google, Apple or sign-in e-mail address.</li>
<li>The groups you created, with their texts and everyone’s recordings in them.</li>
<li>Your membership and your recordings in groups you joined.</li>
</ul>
<h2>What is kept</h2>
<ul>
<li>Texts, voices and settings on your phone stay until you delete the app.</li>
<li>For studio voices, our server keeps monthly usage counts and one-way script fingerprints under an anonymous id for up to 13 months, and the purchase records that keep paid scripts unlocked. Contact us to have them deleted sooner.</li>
<li>Deleting the account does not cancel a subscription: cancel it in Google Play → Payments &amp; subscriptions, or on iPhone in Settings → your name → Subscriptions.</li>
</ul>
<p><a href="/privacy?lang=en">Privacy Policy</a> · <a href="/support?lang=en">Support</a></p>`,
    },
    tr: {
      title: "Hesabını sil",
      body: (email) => `
<p>Bu sayfa Memo Everything hesabını ve ona bağlı verileri nasıl sileceğini anlatır. Memo Everything’i Çağlar Yıldız geliştirir. Hesabın yalnızca ekip provasını kullandıysan vardır; geri kalan her şey telefonunda kalır.</p>
<h2>Uygulamadan</h2>
<ol>
<li>Memo Everything’i aç ve Ayarlar’a git.</li>
<li>“Ekip provası hesabı” altında <b>Hesabı sil</b>’e dokun ve onayla.</li>
<li>Hesabın Google’a ya da Apple’a bağlıysa, istendiğinde o hesapla onayla; e-postayla giriş yapıyorsan şifreni gir.</li>
</ol>
<h2>Uygulama olmadan</h2>
<p>Uygulama artık sende değilse hesabını silmemizi iste. ${contactLine("tr", email)} Giriş yaptığın e-posta adresinden (ya da hesaba bağlı Google veya Apple hesabının adresinden) yaz ya da kullandığın adı ve içinde bulunduğun bir grubun davet kodunu bildir. Hesabı 30 gün içinde siler ve sana haber veririz.</p>
<h2>Silinenler</h2>
<ul>
<li>Ekip kimliğin: yazdığın ad ve bağlıysa Google, Apple ya da giriş e-posta adresin.</li>
<li>Kurduğun gruplar, metinleri ve içindeki herkesin kayıtlarıyla birlikte.</li>
<li>Katıldığın gruplardaki üyeliğin ve kayıtların.</li>
</ul>
<h2>Saklananlar</h2>
<ul>
<li>Telefonundaki metinler, sesler ve ayarlar uygulamayı silene kadar kalır.</li>
<li>Stüdyo sesleri için sunucumuz anonim bir kimlik altında aylık kullanım sayılarını ve geri çevrilemeyen metin parmak izlerini en fazla 13 ay, ücretli metinlerin açık kalması için gereken satın alma kayıtlarını ise saklar. Daha erken silinmelerini istersen bize yaz.</li>
<li>Hesabı silmek aboneliği iptal etmez: Google Play → Ödemeler ve abonelikler’den ya da iPhone’da Ayarlar → adın → Abonelikler’den iptal et.</li>
</ul>
<p><a href="/privacy?lang=tr">Gizlilik Politikası</a> · <a href="/support?lang=tr">Destek</a></p>`,
    },
  },
};

/** The page as a small self-contained HTML document. */
export function legalPage(page: LegalPage, language: Language, email: string): Response {
  const text = TEXT[page][language];
  const updated = language === "tr" ? "Son güncelleme" : "Last updated";
  const other = language === "tr" ? `<a href="${page}?lang=en">English</a>` : `<a href="${page}?lang=tr">Türkçe</a>`;
  const html = `<!DOCTYPE html>
<html lang="${language}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${text.title} · Memo Everything</title>
<style>
  :root { color-scheme: light dark; }
  body { font: 16px/1.6 -apple-system, system-ui, "Segoe UI", Roboto, sans-serif; max-width: 720px; margin: 0 auto; padding: 32px 20px 64px; }
  h1 { font-size: 28px; margin-bottom: 4px; }
  h2 { font-size: 19px; margin-top: 28px; }
  .meta { opacity: 0.7; font-size: 14px; }
  a { color: #b86bff; }
</style>
</head>
<body>
<p class="meta">Memo Everything · ${other}</p>
<h1>${text.title}</h1>
<p class="meta">${updated}: ${UPDATED}</p>
${text.body(email)}
</body>
</html>`;
  return new Response(html, {
    headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "public, max-age=3600" },
  });
}
