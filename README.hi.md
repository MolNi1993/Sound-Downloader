<p align="center">
  <img src="docs/icon.png" width="112" alt="Sound Downloader ऐप आइकन">
</p>

<h1 align="center">Sound Downloader</h1>

<p align="center">
  <b>तैयार सूची से Freesound, BigSoundBank और OpenGameArt की सभी ध्वनियाँ डाउनलोड करता है</b><br>
  HTML सूचियाँ · तीन स्रोत · पृष्ठभूमि में डाउनलोड · ZIP और स्रोत
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: Apache-2.0" src="https://img.shields.io/badge/License-Apache--2.0-blue"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84">
  <a href="../../releases/latest"><img alt="Version 4.0" src="https://img.shields.io/badge/Version-4.0-success"></a>
  <img alt="Internet: Freesound, BigSoundBank and OpenGameArt only" src="https://img.shields.io/badge/Internet-Freesound%2C%20BigSoundBank%20%26%20OpenGameArt%20only-lightgrey">
</p>

<p align="center">
  <a href="README.md">English</a> ·
  <a href="README.fr.md">Français</a> ·
  <a href="README.de.md">Deutsch</a> ·
  <a href="README.ru.md">Русский</a> ·
  <a href="README.zh.md">中文</a> ·
  <b>हिन्दी</b>
</p>

---

Sound Downloader एक HTML पेज पढ़ता है जिसमें [Freesound](https://freesound.org),
[BigSoundBank](https://bigsoundbank.com) और [OpenGameArt](https://opengameart.org) की ध्वनियों के लिंक हों, सभी ध्वनियाँ
डाउनलोड करता है और फ़ाइलों को फ़ोल्डरों में रखता है। Freesound और BigSoundBank के लिए आपके अपने खाते इस्तेमाल होते हैं। यह तब काम आता है जब किसी फ़िल्म, गेम या पॉडकास्ट के लिए तैयार सूची की दर्जनों
ध्वनियाँ चाहिए हों।

**डाउनलोड:** APK [रिलीज़ पेज](../../releases/latest) पर है। Android 10 या उससे नया संस्करण चाहिए।

<p align="center">
  <img src="docs/screenshots/hi/list.png" width="24%" alt="श्रेणियों वाली लोड की गई सूची">
  <img src="docs/screenshots/hi/progress.png" width="24%" alt="डाउनलोड जारी">
  <img src="docs/screenshots/hi/bank-step.png" width="24%" alt="BigSoundBank के लिए एक चरण">
  <img src="docs/screenshots/hi/progress-dark.png" width="24%" alt="गहरे डिज़ाइन में डाउनलोड">
</p>

## सुविधाएँ

- **सूचियाँ पढ़ता है।** शीर्षक श्रेणियाँ बन जाते हैं। हर ध्वनि के पास विवरण, लेखक, आकार और लाइसेंस दिखते हैं। लिंक वाली
  टेक्स्ट और Markdown फ़ाइलें भी चलती हैं।
- **Freesound और BigSoundBank पर साइन इन;** OpenGameArt के लिए खाता ज़रूरी नहीं। *सेटिंग > खाते* में आप साइट के अपने पेज पर साइन इन करते हैं। ऐप न आपका पासवर्ड पढ़ता है,
  न सत्र: डाउनलोड भी ऐप के ब्राउज़र में ही चलते हैं।
- **प्रगति दिखाता है:** प्रतिशत, बीता समय, अनुमानित शेष समय, मौजूदा ध्वनि।
- **पृष्ठभूमि में काम करता है** और सूचना दिखाता है। रुका हुआ डाउनलोड वहीं से आगे चलता है, और अगली बार बचे हुए से शुरू होता है।
- **स्रोत दर्ज करता है।** `Credits.txt` में हर ध्वनि का लेखक, लाइसेंस और स्रोत होता है, जैसा CC BY में ज़रूरी है।
- **माँगने पर ZIP बनाता है** और शेयर करने की विंडो खोलता है।
- **11 भाषाएँ:** अंग्रेज़ी, जर्मन, चीनी, हिन्दी, स्पेनिश, फ़्रेंच, अरबी, बांग्ला, पुर्तगाली, रूसी, उर्दू। पहली शुरुआत पर ऐप भाषा पूछता है।
- **डीबग लॉग** .txt फ़ाइल के रूप में: पहली शुरुआत के बाद 24 घंटे चालू, फिर हर शुरुआत के बाद पहले मिनट में। अवधि को
  हमेशा तक बढ़ाया जा सकता है, और लॉग तुरंत चालू किया जा सकता है। त्रुटियाँ हमेशा दर्ज होती हैं,
  उनसे पहले के अंतिम चरणों के साथ।
- सभी प्रविष्टियाँ **रीसेट** करने और ऐप **बंद** करने के बटन।

## सूची कैसी दिखती है

```html
<h1>लघु फ़िल्म की ध्वनियाँ</h1>
<h3>बारिश</h3>
<ul>
  <li><a href="https://freesound.org/people/USER/sounds/12345/">Rain on leaves</a>
      <small>लगातार बारिश · USER · 8.6 MB · CC0</small></li>
  <li><a href="https://bigsoundbank.com/s0123.html">Thunder</a></li>
  <li><a href="https://opengameart.org/content/example-page">उल्लू की आवाज़ें (owls.zip)</a></li>
</ul>
```

केवल लिंक ज़रूरी हैं। `<h1>` सूची का नाम है, लिंक के ऊपर का सबसे नज़दीकी शीर्षक उसकी श्रेणी है, और `<small>` का पाठ
वैकल्पिक है: विवरण, लेखक, आकार, लाइसेंस।

OpenGameArt के एक पेज पर कई फ़ाइलें हो सकती हैं। अगर लिंक में ऊपर की तरह किसी एक का नाम हो, तो ऐप केवल वही लेता है, नहीं तो
सभी। ZIP फ़ाइलें जैसी हैं वैसी ही सहेजी जाती हैं।

सूची को ऐप के बटन से खोलें, या किसी दूसरे ऐप से फ़ाइल को Sound Downloader के साथ शेयर करें।

## ऐप तीनों साइटों के साथ कैसे काम करता है

- **Freesound:** ऐप एक-एक करके ध्वनि के पेज खोलता है और उनका डाउनलोड बटन इस्तेमाल करता है; दो ध्वनियों के बीच कम से कम दो
  सेकंड का विराम रहता है। Freesound हर खाते को एक दिन में सीमित डाउनलोड की अनुमति देता है (दिसंबर 2026 के
  [सोर्स कोड](https://github.com/MTG/freesound) के अनुसार 200)। सीमा पूरी होने पर ऐप वहीं रुकता है, बाकी ध्वनियाँ
  सूची में रखता है और बताता है कि कब आगे बढ़ सकते हैं। दिन UTC के अनुसार गिने जाते हैं।
- **OpenGameArt:** ऐप रचना का पेज खोलता है और उसकी फ़ाइलें डाउनलोड करता है। साइट दो अनुरोधों के बीच 10 सेकंड का अंतर चाहती है
  ([robots.txt](https://opengameart.org/robots.txt)); ऐप इसका पालन करता है, इसलिए लंबी सूचियों में समय लगता है।
  नाम देने के बारे में लेखक की टिप्पणी `Credits.txt` में दर्ज होती है।
- **BigSoundBank** का अनुरोध है कि स्क्रिप्ट उसकी ऑडियो फ़ाइलें एक-एक करके न लें
  ([ai.txt](https://bigsoundbank.com/ai.txt)); वह कई ध्वनियों के लिए “Download favorites” देता है और चाहता है कि यह
  डाउनलोड कोई व्यक्ति शुरू करे। इसलिए ऐप आपके खाते में ध्वनियों पर दिल लगाता है और पेज खोलता है। वहाँ आप *Download* पर
  टैप करते हैं; ऐप ZIP फ़ाइल लेता है, उसे खोलता है और अपने लगाए दिल हटा देता है। आपके अपने पसंदीदा बने रहते हैं। यह साइट
  एक ही व्यक्ति चलाता है और यह [दान](https://bigsoundbank.com/donation.html) पर चलती है।

Google ऐप के भीतर “Continue with Google” की अनुमति नहीं देता। BigSoundBank के लिए ई-मेल पता और पासवर्ड इस्तेमाल करें।

अगर ZIP वाला चरण विफल हो, तो ब्राउज़र में पसंदीदा डाउनलोड करें और मेनू में *BigSoundBank ZIP पढ़ें* चुनें। ऐप फ़ाइलों को उसी तरह
जमा देगा।

## फ़ाइलें कहाँ जाती हैं

`Download/Sound Downloader/<सूची>/<श्रेणी>/`, या आपका चुना हुआ फ़ोल्डर।

## जानने योग्य

- साइटें कभी भी अपने पेज बदल सकती हैं। कोई ध्वनि न चले तो कारण उसके पास दिखता है; विवरण डीबग लॉग में है।
- संस्करण 4.0 को तीनों साइटों के नमूना पेजों के साथ परखा गया: ऐप का ब्राउज़र Chromium के साथ, बाकी सिमुलेशन और एमुलेटर में।
  OpenGameArt के पेज साइट के [प्रकाशित सोर्स कोड](https://github.com/OpenGameArt) के अनुसार बनाए गए। असली साइटों पर अब तक
  केवल Freesound से फ़ोन पर डाउनलोड की पुष्टि हुई है।
- Google Play Protect ने इस ऐप के पहले संस्करण पर चेतावनी दी थी। संस्करण 2.0 से ऐप सत्र का कोई डेटा नहीं पढ़ता, जो शायद उसका कारण था।
  चेतावनी फिर दिखेगी या नहीं, यह Google तय करता है।
- Android ऐसे पृष्ठभूमि काम को दिन में छह घंटे तक सीमित करता है। उसके बाद फिर शुरू करें।
- Freesound, BigSoundBank या OpenGameArt से कोई संबंध नहीं। हर ध्वनि पर उसका अपना लाइसेंस लागू होता है।

## निजता

न सर्वर, न आँकड़े, न विज्ञापन। ऐप केवल इन तीन साइटों से बात करता है। सत्र ऐप के ब्राउज़र में ही रहता है, ऐप उसे नहीं पढ़ता।
Android बैकअप बंद है। डीबग लॉग में पासवर्ड, कुकी या टोकन नहीं होते, लेकिन ध्वनियों के नाम और पते होते हैं।

## बनाना

JDK 17 या नया और प्लेटफ़ॉर्म 37.2 वाला Android SDK चाहिए।

```
./gradlew assembleGithubDebug
./gradlew testGithubDebugUnitTest
./gradlew connectedGithubDebugAndroidTest
```

आख़िरी कमांड के लिए जुड़ा हुआ डिवाइस या एमुलेटर चाहिए। वह डिवाइस पर एक टेस्ट सर्वर चलाता है और `Download/Sound Downloader` में
छोटी टेस्ट फ़ाइलें सहेजता है।

ब्राउज़र के टेस्ट के लिए बिना विंडो वाला Chromium चाहिए: दूसरी कमांड में `-Pchromium=<पथ>` जोड़ें।

हस्ताक्षरित संस्करण के लिए keystore और `signing.properties` को `signing` फ़ोल्डर में रखें (कुंजियाँ `github.storeFile`,
`github.storePassword`, `github.keyAlias`, `github.keyPassword`) और `./gradlew assembleGithubRelease` चलाएँ। यह फ़ोल्डर Git से
बाहर रखा गया है।

## लाइसेंस

[Apache License 2.0](LICENSE)। AndroidX और Kotlin (Apache License 2.0) तथा jsoup (MIT License) का उपयोग।
