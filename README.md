# Yolda Öğren

Yolda Öğren, ekrana bakmadan yabancı dil çalışmak için kişisel bir Android uygulaması.
Android Auto'da bir müzik uygulaması gibi görünür. Direksiyondaki tuşlarla cevap verirsin:

| Tuş | Anlamı |
|---|---|
| **İleri (Next)** | Biliyorum / cümle doğru |
| **Geri (Previous)** | Bilmiyorum / cümle yanlış |
| **Oynat / Duraklat** | Dersi durdur, devam et |
| **Hız** (Android Auto ekranında) | Yavaş / normal konuşma |

Navigasyon konuşunca uygulama susar, navigasyon bitince kaldığı cümleden devam eder.

### Sesli cevap

Tuşa basmak yerine konuşarak da cevap verebilirsin. Uygulama sadece kendisi sustuğunda dinler.

| Söyle | Anlamı |
|---|---|
| **biliyorum**, evet, doğru | İleri ile aynı |
| **bilmiyorum**, hayır, yanlış | Geri ile aynı |
| **tekrar**, bir daha | Kelimeyi ya da cümleyi yeniden söyler |
| **bitir** | Dersi bitirir, yolculuk özetini söyler |

Telefonda "Sesli cevap" anahtarıyla açılıp kapanır. İlk açılışta mikrofon izni ister.
Android, arka plandaki uygulamaların mikrofonu kullanmasını kısıtlar. Sesli cevap çalışmazsa
dersi arabaya binince telefondaki **Oynat** tuşuyla başlat, sonra telefonu bırak.

## Neler var (ilk sürüm)

- **Seviye tespiti:** Yaklaşık 10 dakikalık, uyarlamalı doğru/yanlış testi. Seni A1 ile C1 arasında bir yere koyar.
- **Isınma aşaması:** Bir dile sıfırdan başlayınca (ya da seviye testi A1 çıkınca) ilk günler sadece kelime ve 2-5 kelimelik kısa ifadeler çalışılır. Her dilde selamlaşma, sayılar, aile, yemek, yol gibi somut konulardan 150'den fazla ısınma kelimesi var. Yeni kelime önce öğretilir (kelime, Türkçesi, sesli tekrar, kısa bir ifade ve Türkçesi), birkaç kelime sonra sorulur. Diğer beceriler bildiğin kelime sayısına göre açılır: 100 kelimede gramer merdiveni, 150 kelimede dinleme, Türkçeden cümle kurma ve senaryolar. İçerik `tools/warmup/` altındaki listelerden `python3 tools/warmup/build.py` ile üretilir.
- **Kelime turu:** En yaygın kelimeler, aralıklı tekrarla (Leitner kutuları). Bilmediğin kelime aynı turda bir kez daha ve sonraki günlerde daha sık gelir.
- **Gramer merdiveni:** A1'den C1'e 100 konu. Son 10 cevabın en az 8'i doğruysa (doğru ve yanlış cümlelerden en az 3'er tane doğru bilinmişse) bir basamak çıkarsın. Merdivende geri düşme yoktur: zorlandığın konuda 20 cevaptan sonra konu tekrar anlatılır, 30 cevapta konu zayıf olarak işaretlenip bir sonrakine geçilir.
- **Yolculuk modu:** İlk sürüşte seviye tespiti, sonra kelime ve gramer sırayla döner.
- **Oyunlaştırma:** XP, günlük seri, öğrenilen kelime sayısı. Telefon ekranında özet olarak görünür.
- **Yapay zeka (Claude):** Kelime listesi ve gramer soruları bittikçe yenilerini üretir. Üretilenler telefonda saklanır, tünelde de çalışır.
- **Türkçeden İngilizceye:** Daha önce bildiğin kelimelerde artık Türkçesi söylenir, sen İngilizcesini sesli söylersin, uygulama ses tanımayla kontrol eder (yanlış duyduysa ileri tuşuyla doğru saydırabilirsin). Sesli cevap kapalıysa düşünme süresinden sonra doğrusu söylenir, ileri ya da geri tuşuna basarsın. Cümle kurmada gramer konuna uygun 5-10 kelimelik bir Türkçe cümle söylenir, sen İngilizcesini kurarsın; yapay zeka kontrol eder, düzeltir ve kısa bir Türkçe açıklama yapar. Hatalar hata defterine yazılır. Yolculuk modunda her iki turda bir 3 cümle gelir; ayrıca **Türkçeden İngilizceye** modu olarak da başlatılabilir. Cümle kontrolü için fonksiyonların yeniden yüklenmesi gerekir: `firebase deploy --only functions`.
- **Serbest sohbet:** Yapay zeka İngilizce bir soru sorar, sen İngilizce cevap verirsin. Cümlende hata varsa önce doğrusunu ve kısa bir Türkçe açıklama söyler, sonra sohbete devam eder. "Stop" ya da "bitir" deyince biter. İleri tuşu konuyu değiştirir, geri tuşu son cümleyi tekrarlar. İnternet ve mikrofon gerekir.
- **Dinleme:** Seviyene uygun 30 ila 60 saniyelik iki kişilik bir İngilizce konuşma dinlersin (iki kişi farklı sesle konuşur), sonra konuşmayla ilgili 3 ila 4 cümle gelir. Doğruysa ileri ya da "doğru", yanlışsa geri ya da "yanlış". Yanlış cevapta konuşmadaki ilgili cümle yeniden okunur; kötü geçen konuşma ileride bir daha gelir. Dinleme seviyesi ayrı takip edilir: üst üste 3 konuşmada en az %75 doğru seviyeyi yükseltir, üst üste 2 konuşmada %50 ve altı düşürür. Uygulamada her seviyeden 5 hazır konuşma var (internetsiz çalışır); bitmeye yakın yapay zeka yenilerini yazar, ikinci bir kontrol cevapları doğrulamazsa konuşma eklenmez. Yolculuk modunda her iki turda bir dinleme bloğu çıkar.
- **Senaryolu sohbet:** Otelde check-in, restoranda sipariş, iş toplantısı, plan yapma, fikir belirtme gibi A1'den B2'ye 15 gerçek hayat senaryosu. Yapay zeka karşı tarafı oynar, her senaryonun bir hedefi vardır (örneğin "daha sessiz bir odaya geç"). Cevaplar 1-2 cümledir. Takılırsan ileri tuşu ya da "ipucu" demek söyleyebileceğin bir cümleyi verir, geri tuşu son cümleyi tekrarlar. Anlaşılmazsa "tekrar söyler misin" diye sorar. Sonunda hedefe ulaşıp ulaşmadığını ve en önemli 1-2 düzeltmeyi Türkçe söyler; düzeltmeler hata defterine yazılır, önceki hataların da sohbete yansır. Seviyene uygun ve en az oynadığın senaryo seçilir; Android Auto'da **Senaryolar** klasöründen istediğini seçebilirsin. Yolculuk modu da her üç turda bir kısa bir senaryo oynatır. İnternet ve mikrofon gerekir.
- **Kelime konusu:** İş İngilizcesi, Seyahat ya da Günlük konuşma. Android Auto'da **Kelime konusu** klasöründen ya da telefondan seçilir. Yeni kelimeler o konudan gelir (her konu için 30 kelime içinde gelir, bitince yapay zeka yenilerini üretir). Sohbet de o konuda olur.
- **Hata defteri:** Sohbette düzeltilen cümleler deftere yazılır ve sonraki yolculuklarda sürerken tekrar sorulur: ya Türkçesini duyup İngilizcesini söylersin, ya da cümleyi duyup doğru mu yanlış mı diye cevaplarsın. Bildikçe aralar açılır (1, 3, 7, 21 gün), beş kez doğru bilinen cümle öğrenilmiş sayılır. Yolculuk modu her turun başında vadesi gelen en fazla 3 cümleyi sorar; **Hata defterim** modu hepsini sorar. Yanlış not edilmiş bir cümle için "sil" demen yeterli. İnternetsiz çalışır.
- **Yolculuk özeti:** "Bitir" deyince ya da Android Auto ekranındaki **Bitir** tuşuna basınca bu yolculukta kaç kelime çalıştığını, kaç yenisini öğrendiğini, gramer sonucunu ve kaç günlük serin olduğunu söyler. Araba özetten önce kapanırsa, bir sonraki yolculuğun başında kısaca söyler.
- **Gelişim raporları:** XP ve seri motivasyon için kalır, ama başarı beş beceride ayrı ölçülür: **kelime** (bir hafta ya da daha sonra tekrar sorulan kelimeyi hatırlama), **gramer** (ilk kez görülen cümlelerde doğru), **dinleme** (konuşma sorularında doğru), **konuşma** (Türkçeden İngilizceye kurulan cümlelerde doğru) ve **iletişim** (senaryoda hedefe ulaşma). Haftalık sonuçlar telefonda saklanır (`reports.json`). Telefondaki **Gelişim** kartı her beceri için bu haftayı geçen haftayla karşılaştırır, artış ▲ düşüş ▼ ile gösterilir. Haftanın ilk yolculuğunda (pazartesi ya da ondan sonraki ilk sürüş) yaklaşık 1 dakikalık **sesli haftalık rapor** gelir: ne kadar çalıştın, en çok neyi ilerlettin, en zayıf alanın ne ve bu hafta neye odaklanıyoruz. Odak beceri o hafta yolculukta daha sık çıkar. İleri tuşu raporu geçer; Android Auto'daki **Haftalık rapor** ile istediğin zaman tekrar dinlersin. Kartın altındaki **Aylık rapor** bu ayı geçen ayla karşılaştıran sade bir özet açar (çalışılan gün, dakika, yeni kelime, senaryo, beceri oranları, son haftalar ve öneri). Bir beceride yeterli cevap yoksa oran yerine — görünür.

- **İtalyanca:** Telefonda **Öğrendiğim dil** kartından ya da Android Auto'daki **Dil seç** klasöründen İtalyancaya geçilir. Her dilin seviyesi, kelimeleri, gramer merdiveni ve hata defteri ayrıdır; seri, XP ve raporlar ortaktır. Gramer konuları Türkçe anlatılır, örnekler İtalyanca okunur, mikrofon İtalyanca dinler. İçerik `tools/italian/` altındaki dosyalardan `python3 tools/italian/build.py` ile üretilir ve `python3 tools/check_content.py it` ile kontrol edilir.
- **İspanyolca:** İtalyanca gibi seçilir (İspanya İspanyolcası, `es-ES`). İçerik `tools/spanish/` altındaki dosyalardan `python3 tools/spanish/build.py` ile üretilir ve `python3 tools/check_content.py es` ile kontrol edilir.
- **Almanca:** Aynı şekilde seçilir (Almanya Almancası, `de-DE`). İçerik `tools/german/` altındaki dosyalardan `python3 tools/german/build.py` ile üretilir ve `python3 tools/check_content.py de` ile kontrol edilir.

Uygulama yapay zeka olmadan da çalışır (130 kelime ve 120 gramer sorusu içinde gelir).

## Kurulum

### 1. APK'yı indir ve yükle

1. GitHub'da **Actions** sekmesine git, en son başarılı **Build APK** çalışmasını aç.
2. Alttaki **yolda-ingilizce-apk** dosyasını indir, zip'i aç, `app-debug.apk`'yı telefona at ve yükle.
   (Telefon "bilinmeyen kaynak" izni isteyebilir.)

### 2. Android Auto'da görünmesi için

Android Auto, Play Store dışından yüklenen medya uygulamalarını varsayılan olarak gizler.

1. Telefonda **Android Auto ayarları**nı aç.
2. En alttaki **Sürüm** satırına art arda 10 kez dokun, geliştirici modunu aç.
3. Sağ üstteki menüden **Geliştirici ayarları**na gir, **Bilinmeyen kaynaklar** seçeneğini aç.
4. Araba bağlıyken Android Auto'daki uygulama listesinde **Yolda Öğren**'i göreceksin.
   Gerekirse Android Auto ayarlarında "Başlatıcıyı özelleştir" bölümünden ekle.

Sesli başlatma: "Hey Google, Yolda Öğren'de gramer çal" ya da "kelime çal", "seviye testi çal", "sohbet çal", "senaryo çal", "seyahat çal", "özet çal", "rapor çal".
Dil adı söylenirse önce o dile geçer: "İtalyanca çal", "İtalyanca gramer çal", "Yunanca çal", "İspanyolca çal", "Almanca çal", "İngilizce kelime çal".
Yunanca için telefonda Yunanca ses yüklü olmalı. Yoksa uygulama dil seçiminin altında "Yunanca sesi indir" düğmesi gösterir.

### 3. Yapay zekayı bağla (Firebase, bir kere yapılır)

**a) Android uygulamasını Firebase'e ekle**
1. Firebase konsolunda `yoldaingilizce` projesinde **Add app → Android**.
   Paket adı: `com.mocuscuk.yoldaingilizce`.
2. İndirdiğin `google-services.json` dosyasının içeriğini kopyala.
3. GitHub'da repo **Settings → Secrets and variables → Actions → New repository secret**:
   ad `GOOGLE_SERVICES_JSON`, değer dosyanın içeriği.
4. Firebase konsolunda **Authentication → Sign-in method → Anonymous**'u aç.
5. Actions'ta yeni bir derleme çalıştır (ya da yeni bir commit gelince kendisi çalışır) ve yeni APK'yı yükle.

**b) Cihaz kimliğini al**
Uygulamayı aç. Ekranın altındaki "Yapay zeka" bölümünde bir **cihaz kimliği** göreceksin. Bunu not et.

**c) Fonksiyonu yükle** (bilgisayarda, Node.js 22 ve `npm i -g firebase-tools` kurulu olmalı)
```bash
firebase login
firebase functions:secrets:set ANTHROPIC_API_KEY   # Claude API anahtarını yapıştır
cd functions && npm ci && cd ..
firebase deploy --only functions                    # ALLOWED_UIDS sorulunca cihaz kimliğini yaz
```
Birden fazla telefon için kimlikleri virgülle ayır. Değer `functions/.env.yoldaingilizce` dosyasında saklanır (bu dosya repoya gitmez).

Fonksiyon kodu değiştiğinde (örneğin sohbet ya da dinleme modu eklendiğinde) son satırı yeniden çalıştırman yeterli: `firebase deploy --only functions`.

Fonksiyon `europe-west1` bölgesinde çalışır ve `claude-opus-5-5` modelini düşük "effort" ile kullanır.
Sadece `ALLOWED_UIDS` listesindeki telefonlar çağırabilir, böylece anahtarın başkası tarafından kullanılamaz.

## Proje yapısı

```
app/                     Android uygulaması (Kotlin, Jetpack Compose, Media3)
  playback/              Android Auto medya servisi ve "ders oynatıcı"
  lesson/                Seviye testi, kelime turu, gramer merdiveni, yolculuk modu
  data/                  İçerik ve ilerleme (JSON dosyaları): progress.json, memory.json
                         (hata defteri, yolculuk geçmişi), events/ (her cevap, aylık dosya),
                         backups/ (format yükseltmeden önce progress.json yedeği)
  ai/                    Firebase Functions istemcisi
  assets/                Başlangıç kelimeleri ve gramer soruları
functions/               Firebase Cloud Function: Claude proxy
.github/workflows/       APK derlemesi
```

## Sonraki adımlar

- Günlük haber (Engoo Daily News)
- Daha doğal sesler (bulut TTS)
