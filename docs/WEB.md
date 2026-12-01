# Web arayüzü: kullanıcı akışı ve doğrulama

Jakarta Faces arayüzünün sayfaları, kullanıcı akışı ve 1 Aralık 2026 tarihinde yapılan denemelerin sonuçları.
Görüntüler ayrı bir deneme veritabanıyla alınmıştır; ilk deneme `main` dalındaki `1ed8f67` sürümündedir. Mobil alt çubuk ve site simgesi bu denemeden sonra eklenmiştir. Hesaplar ve kayıtlar deneme verisidir.

## Sayfalar ve erişim

| Sayfa | İçerik | Erişim |
|---|---|---|
| `index.xhtml` | Kategori kutuları, filtre, etkinlik afişleri | Herkes |
| `kategori.xhtml?id=` | Kategoriye göre liste, şehir ve tarih filtresi | Herkes |
| `etkinlik.xhtml?id=` | Etkinlik bilgileri, "Bilet Al" | Herkes |
| `giris.xhtml`, `kayit.xhtml` | Giriş ve üyelik | Herkes |
| `bilet.xhtml?event=` | Koltuk seçimi ve bilet sahibi bilgileri | Oturum gerekir |
| `odeme.xhtml?reservation=` | Deneme ödemesi ve bilet | Yalnız rezervasyon sahibi |
| `rezervasyonlarim.xhtml` | Rezervasyon listesi ve iptal | Oturum gerekir |
| `hesabim.xhtml` | Hesap bilgisi ve çıkış | Oturum gerekir |
| `yonetim.xhtml`, `yonetim-etkinlik.xhtml` | Etkinlik yönetimi | Yalnız `ADMIN` |

Erişim sunucuda denetlenir; menüdeki bağlantıyı gizlemek tek başına koruma sayılmaz.

## Akış

```mermaid
flowchart LR
  A[Ana sayfa] --> B[Etkinlik detayı]
  A --> K[Kategori] --> B
  B -->|Bilet Al| C{Oturum var mı?}
  C -->|Hayır| D[Giriş veya üyelik] --> E
  C -->|Evet| E[Koltuk seçimi]
  E --> F[Ödeme] --> G[Bilet]
  F -->|Vazgeç| E
  G --> H[Rezervasyonlarım]
  H -->|İptal ve iade| H
```

## 1. Etkinlik keşfi

Ana sayfada kategori kutuları, şehir, kategori ve tarih filtresi ile etkinlik afişleri bulunur.

![Ana sayfa](images/web/01-ana-sayfa-masaustu.png)

Kategori sayfasında sayfa yolu ve şehir ile tarih filtresi vardır.

![Kategori sayfası](images/web/02-kategori-masaustu.png)

Afiş kartı detay sayfasını açar. Satın alma "Bilet Al" düğmesiyle başlar.

![Etkinlik detayı](images/web/03-etkinlik-detayi-masaustu.png)

## 2. Giriş ve üyelik

Oturumu olmayan kullanıcı "Bilet Al" dediğinde giriş sayfasına gelir. Giriş veya üyelikten sonra aynı etkinliğin bilet sayfasına döner.

![Giriş](images/web/04-giris-masaustu.png)

![Üyelik](images/web/05-uyelik-masaustu.png)

Parola 15–128 karakterdir. Uzunluk ve eşleşme bilgisi yazarken güncellenir; asıl denetim sunucudadır.

## 3. Koltuk seçimi

En fazla 10 koltuk seçilir. Özet ve toplam seçim yapıldıkça güncellenir. Koltuklar seçildiğinde değil, form gönderildiğinde süreli olarak tutulur. Koltuk numaraları salondaki yeri göstermez; perde şeridi temsilidir.

![Boş koltuk seçimi](images/web/06-koltuk-secimi-masaustu.png)

![Seçili koltuk ve dolu form](images/web/08-koltuk-secili-masaustu.png)

### Hatalı form

Hata ilgili alanın altında gösterilir. Girilen değerler ve koltuk seçimi korunur.

![Geçersiz e-posta](images/web/07-alan-hatasi-masaustu.png)

## 4. Ödeme ve bilet

Ödeme sayfasında rezervasyon özeti ve kalan süre bulunur. Ödeme sahte sağlayıcıyla yapılır; kart bilgisi istenmez.

![Ödeme](images/web/09-odeme-masaustu.png)

![Bilet](images/web/10-bilet-masaustu.png)

## 5. Rezervasyonlar, iptal ve hesap

![Rezervasyonlarım](images/web/11-rezervasyonlarim-masaustu.png)

İptal iki adımlıdır. Ödenmiş kaydın iptali iadeyi de ister.

![İptal onayı](images/web/12-iptal-onayi-masaustu.png)

![İade sonrası](images/web/13-iptal-sonrasi-masaustu.png)

![Hesabım](images/web/14-hesabim-masaustu.png)

## 6. Yönetim

Yönetici etkinlik ekler, günceller, yayından kaldırır ve geri alır.

![Etkinlik yönetimi](images/web/16-yonetim-masaustu.png)

![Yeni etkinlik](images/web/17-yeni-etkinlik-masaustu.png)

![Yayından kaldırma ve geri alma](images/web/18-yayindan-kaldirma-masaustu.png)

Normal kullanıcı yönetim adresini elle açarsa 403 alır.

![Yetkisiz erişim](images/web/15-yetkisiz-masaustu.png)

## Mobil görünüm

375 piksel genişlikte alınmıştır. Koltuk sayfasında özet ve form koltukların altındadır.

900 pikselden dar ekranda koltuk seçilince altta sabit bir çubuk çıkar. Seçilen koltuk sayısını ve toplamı gösterir; "Bilgilere geç" düğmesi formu göndermeden "Ad soyad" alanına götürür. Özet ekrana girince çubuk gizlenir. JavaScript kapalıysa görünmez.

<img src="images/web/19-alt-cubuk-mobil.png" width="300" alt="Mobil koltuk seçiminde alt çubuk">

| Ana sayfa | Koltuk seçimi | Bilet |
|---|---|---|
| <img src="images/web/01-ana-sayfa-mobil.png" width="250" alt="Mobil ana sayfa"> | <img src="images/web/08-koltuk-secili-mobil.png" width="250" alt="Mobil koltuk seçimi"> | <img src="images/web/10-bilet-mobil.png" width="250" alt="Mobil bilet"> |

| Ödeme | İptal onayı | Yönetim |
|---|---|---|
| <img src="images/web/09-odeme-mobil.png" width="250" alt="Mobil ödeme"> | <img src="images/web/12-iptal-onayi-mobil.png" width="250" alt="Mobil iptal onayı"> | <img src="images/web/16-yonetim-mobil.png" width="250" alt="Mobil yönetim"> |

## Klavye kullanımı

| Yer | Davranış |
|---|---|
| Üst menüler | `Enter` açar; `Escape` kapatır |
| Afiş kartı | `Tab` ile ulaşılır, `Enter` ile açılır |
| Koltuk | `Boşluk` seçer; `Enter` "Ad soyad" alanına geçer, formu göndermez |
| Hatalı form | İlk hatalı alana odaklanılır |
| İptal onayı | `Enter` ile açılır |

## Doğrulama (1 Aralık 2026)

### Arayüz entegrasyon testi

`WebFlowUiTest` üyelik, koltuk seçimi, ödeme, iptal, iade ve yönetim sayfalarına yetkisiz erişimi dener.
Sonuç: 1 test, 0 hata, 0 atlanan. Alt çubuk eklendikten sonra uygulama adresiyle çalıştırılan `mvnw verify`: 360 test, 0 hata, 0 atlanan.

Test gerçek tarayıcı açmaz. Uygulama adresi verilmezse atlanır; mevcut CI adres vermediği için orada çalışmaz.
Asıl veritabanından ayrı bir ortamda çalıştırmak için (PowerShell):

```powershell
$env:DB_PORT="55432"; $env:APP_PORT="18080"
docker compose -p ticket-ui-test up -d --build
.\mvnw.cmd test "-Dtest=WebFlowUiTest" "-Dui.baseUrl=http://localhost:18080"
docker compose -p ticket-ui-test down
Remove-Item Env:DB_PORT, Env:APP_PORT
```

### Tarayıcı denemesi

Ekransız (headless) Google Chrome, geçici bir betikle sürüldü; betik repoya eklenmedi, CI'da tekrarlanmaz.
41 kontrolün 41'i geçti.

- **Klavye:** üyelik formu, koltuk seçimi, rezervasyon, ödeme, iptal onayı ve menüler `Tab`, `Enter`, `Boşluk` ve `Escape` tuş olaylarıyla denendi; metin girişi tarayıcıya doğrudan metin ekleme ile yapıldı.
- **Formlar:** alan hataları, girilen değerlerin korunması, 10 koltuk sınırı ve ikinci gönderimin engellenmesi.
- **Yetki:** normal kullanıcıya yönetim sayfalarında 403; olmayan `.xhtml` adresinde 404.
- **Yönetim:** ekleme, güncelleme, yayından kaldırma ve geri alma. Yönetici rolü yalnız deneme veritabanında verildi.
- **Görünüm:** 20 sayfa durumu 1536×864 ve 375×812 boyutlarında (40 görünüm) denetlendi. Yatay taşma, yinelenen `id`, etiketsiz form alanı ve adsız bağlantı veya düğme bulunmadı. Görüntülerin hepsi gözle tek tek incelenmedi.

### Bulunan eksikler

- Denemede site simgesi yoktu ve konsolda `favicon.ico` için 404 görünüyordu. Sonrasında `resources/images/favicon.svg` eklendi; ana sayfada konsol hatası kalmadı.
- Denemede mobilde 100 koltuklu etkinlikte özet ve forma ulaşmak için uzun kaydırma gerekiyordu. Sonrasında alt çubuk eklendi. Ayrı bir denemede 16 kontrolün 16'sı geçti: görünme ve gizlenme, adet ve toplam, formun gönderilmemesi, odaklanan koltuğun çubuğun arkasında kalmaması, 899/900 piksel sınırı.

### Denenmeyenler

- Gerçek telefon, dokunmatik kullanım, Firefox, Safari ve Edge.
- Ekran okuyucu ve renk karşıtlığı ölçümü.
- JavaScript kapalı kullanım.
- "Onay bekleniyor" ve "iade başarısız" gibi sağlayıcı hatası ekranları (birim testleri vardır, tarayıcıda üretilmedi), süresi dolan rezervasyon ve ücretsiz bilet akışı.
- 500'den fazla koltuklu etkinlikte otomatik atama ekranı.
- Sunucu tarafında tek kullanımlık form belirteci yoktur; çift gönderim koruması tarayıcıdadır, ödeme tekrarı ise servis tarafında aynı anahtarla yönetilir.
