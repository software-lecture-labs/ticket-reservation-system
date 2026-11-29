# Mimari ve işlem sınırları

Tek Maven WAR içinde katmanlı bir monolit seçildi. Altı kişinin geliştirmesine yetecek ayrım sağlanırken dağıtık servis ve ayrı deployment karmaşıklığı eklenmez.

```mermaid
flowchart LR
  Web[Jakarta Faces / REST] --> Service[Application servisleri]
  Service --> Port[Domain repository arayüzleri]
  JPA[JPA adaptörleri] -. uygular .-> Port
  JPA --> DB[(PostgreSQL)]
  Service --> Model[Domain iş kuralları]
```

`domain` sadece iş modeli, iş hatası ve repository sözleşmelerini içerir. JPA anotasyonları burada tutulur; bu saf bir framework bağımsız domain iddiası değildir. `application` kullanım senaryolarını ve `@Transactional` sınırını yönetir. `infrastructure` veri erişimini uygular. `presentation` DTO/form eşlemesi ve HTTP/ekran davranışını yönetir; entity'ler doğrudan JSON'a verilmez.

## SOLID karşılıkları

| İlke | Somut uygulama |
|---|---|
| S | Kontenjan kuralı `Event`, rezervasyon akışı `ReservationService`, JPA erişimi ayrı adaptör |
| O | Gelecekte ödeme sağlayıcısı domain portunu uygulayan yeni adaptörle eklenir; checkout sağlayıcıya bağlanmaz |
| L | Repository uygulamaları aynı `Optional` ve kilitleme sözleşmesini sağlamalı; bulunamayan kayıt `null` sızdırmaz |
| I | Etkinlik ve rezervasyon repository'leri küçük ve farklı sözleşmelere sahip; genel amaçlı dev bir repository yok |
| D | Servisler constructor injection ile arayüz alır; testler veritabanı olmadan fake/mock uygulamalarla çalışır |

OCP'nin ödeme örneği geliştirme planıdır; ödeme modülü henüz yazılmadı. Mimari testleri domain/application katmanlarının dış katmanlara, sunumun da JPA'ya bağımlı olmasını engeller.

## Rezervasyon transaction'ı

1. CDI proxy'si `ReservationService.create` çağrısını JTA transaction içinde başlatır.
2. Etkinlik `PESSIMISTIC_WRITE` ile okunur. PostgreSQL'de aynı etkinliğin kontenjan değişiklikleri sıraya girer.
3. Süresi dolmuş tutmalar bırakılır; adet, müşteri, etkinlik tarihi, kontenjan ve seçilen koltuklar doğrulanır.
4. Fiyat veri tabanındaki etkinlik fiyatından hesaplanır; istemci fiyat göndermez.
5. Kontenjan azaltılır; rezervasyon ve seçilen koltuk geçmişi persist edilir, canlı koltuklar rezervasyona atanır.
6. Metot başarıyla biterse container commit eder; herhangi bir exception'da `rollbackOn = Exception.class` tüm değişiklikleri geri alır.

Oluşturma, iptal, süre aşımı ve ödeme/iade callback'lerinin ortak kilit sırası **etkinlik → rezervasyon → koltuk** şeklindedir. Sahiplik/etkinlik kimliği önce entity yüklemeyen bir scalar sorguyla çözülür; böylece beklemeden önce yüklenmiş eski rezervasyon durumu kullanılmaz. Aynı rezervasyonun ikinci iptali `CONFLICT` üretir. Ödenmiş rezervasyon iptali `REFUND_PENDING` olur ve ödeme modülü iadeyi onaylamadan stok açılmaz. Çoklu etkinlik/sepet özelliği eklenirse etkinlikler için de sıralı kilitleme tasarlanmalıdır.

Payara `ReservationExpiryJob` her 10 saniyede en fazla 100 aday tarar; her aday `REQUIRES_NEW` transaction içinde işlenir. Tek bir hatalı aday diğerlerinin commit'ini geri almaz. Zamanlayıcı gecikse bile oluşturma, koltuk listesi ve tekil rezervasyon sorgusu süresi dolmuş tutmaları uzlaştırabilir. Durum diyagramı, canlı tahsis/geçmiş ayrımı ve migration: [RESERVATIONS.md](RESERVATIONS.md).

`@Version` ek bir tutarlılık kontrolüdür; fazla satışın asıl koruması kontenjan kontrolüyle birlikte pessimistic lock'tur. İkinci seviye cache kapalıdır. JVM içi `synchronized` kullanılmaz; veritabanı kilidi birden fazla uygulama instance'ında da geçerlidir.

Unit testler domain/servis kurallarını doğrular; JTA'nın gerçekten rollback yaptığını unit test mock'ları ispatlamaz. `scripts/smoke_test.py`, gerçek Payara ve PostgreSQL üzerinde başarısız kayıt sonrası kontenjanı ve rezervasyon tablosunu kontrol eder.

## Veri modeli

```mermaid
erDiagram
  VENUES |o--o{ EVENTS : hosts
  CATEGORIES |o--o{ EVENTS : classifies
  EVENTS ||--o{ RESERVATIONS : contains
  EVENTS ||--o{ EVENT_SEATS : "has seats"
  USERS o|--o{ RESERVATIONS : owns
  RESERVATIONS |o--o{ EVENT_SEATS : holds
  RESERVATIONS ||--o{ RESERVATION_SEATS : "seat history"
  RESERVATIONS ||--o{ PAYMENTS : "paid by"
  USERS ||--o{ PAYMENTS : owns
  PAYMENTS ||--o| TICKETS : issues
  PAYMENTS ||--o{ REFUNDS : "refunded by"
  VENUES {
    bigint id PK
    varchar name
    varchar city
    varchar address
  }
  CATEGORIES {
    bigint id PK
    varchar name UK
  }
  USERS {
    uuid id PK
    varchar email UK
    varchar password_hash
    varchar role
  }
  EVENTS {
    bigint id PK
    varchar title
    varchar venue "venues.name kopyası"
    bigint venue_id FK "nullable"
    bigint category_id FK "nullable"
    timestamptz starts_at
    int capacity
    int available_seats
    numeric ticket_price
    boolean active "pasife alma"
    bigint version
  }
  EVENT_SEATS {
    bigint id PK
    bigint event_id FK
    int seat_number "event_id ile UK"
    uuid reservation_id FK "nullable, boşsa serbest"
    bigint version
  }
  RESERVATIONS {
    uuid id PK
    bigint event_id FK
    uuid user_id FK
    varchar customer_name
    varchar customer_email
    int quantity
    numeric total_price
    varchar status
    timestamptz created_at
    timestamptz expires_at
    varchar payment_reference UK
    bigint version
  }
  RESERVATION_SEATS {
    uuid reservation_id PK
    int seat_position PK
    int seat_number
  }
  PAYMENTS {
    uuid id PK
    uuid reservation_id FK
    uuid owner_id FK
    varchar idempotency_key "owner_id ile UK"
    numeric amount
    varchar status
    varchar provider_reference UK
  }
  TICKETS {
    uuid id PK
    uuid payment_id FK
    uuid reservation_id FK
    varchar code UK
    timestamptz issued_at
  }
  REFUNDS {
    uuid id PK
    uuid payment_id FK
    uuid requested_by_user_id FK
    varchar type
    numeric amount
    varchar status
    varchar provider_reference UK
  }
```

Zamanlar UTC `Instant`, para TL cinsinden `BigDecimal` olarak tutulur. `006` migration'ı canlı tahsis için `event_seats`, seçim geçmişi için `reservation_seats` ve rezervasyon süre/ödeme alanlarını ekler. Canlı etkinlik/koltuk çifti benzersizdir; geçmiş kayıtlar koltuğun yeniden kullanılmasını engellemez. `007` ve `008` migration'ları ödeme, bilet ve iade tablolarını (Üye 4) ekler; `010` ücretsiz biletin iadesi için sıfır tutarlı iade kaydına izin verir.

**Katalog (Üye 2):** `003` migration'ı `venues` ve `categories` tablolarını, `events.venue_id` ve `events.category_id` sütunlarını ekler. İkisi de boş olabilir; böylece eski etkinlikler ve metin olan `events.venue` sütunu çalışmaya devam eder. Yönetim API'si etkinlik kaydederken `events.venue` metnini seçilen mekânın adından doldurur. `009` migration'ı `events.active` sütununu ekler: etkinlikler silinmez, pasife alınır; rezervasyon, ödeme ve bilet geçmişi bu yüzden korunur (`reservations.event_id` yabancı anahtarı silmeyi zaten engeller). Katalog sorguları yalnız `active = true` ve gelecekte başlayan etkinlikleri sabit sırayla (`starts_at`, `id`) döner; arama parametreleri [API sözleşmesinde](API.md) açıklanmıştır.

## Kimlik, roller ve rezervasyon sahipliği

`CurrentAccount` oturum özetini, Jakarta Security principal adını ve container rolünü eşleştirir. REST filtresi kimlik ve CSRF kontrolünü istek gövdesi doğrulamasından önce yapar. Faces formu aynı oturum belirtecini gizli alandan doğrular. Her iki giriş noktası servise aynı güvenilir kullanıcı UUID’sini iletir.

`ReservationService.create(userId, command)` sahipliği yeni kayda yazar. `find(userId, id)` ve `cancel(userId, id)` için repository `id` ve `userId` koşullarını birlikte kullanır. Sahip eşleşmezse yalnızca kaydın varlığı sınanır; kişisel alanlar okunmaz. Varlığı bilinen yabancı kayıt 403, kayıp kayıt 404 üretir. İzin reddi stok veya durum güncellenmeden önce gerçekleşir. Sayfalı liste de güvenilir kullanıcı kimliğine göre filtrelenir.

Üye 1 için dört dakikalık demo: ilk dakika kayıt ve tekrar kayıt; ikinci dakika giriş, oturum ve `/me`; üçüncü dakika iki hesapla rezervasyon ve başka sahibin 403 yanıtı; son dakika yetkili iptal, stok iadesi ve çıkış. Yönetim CRUD demosu Üye 2’nin uçlarıyla tamamlanacaktır.

## Raporlama mimarisi (Üye 6)

Raporlama modülü mevcut katmanlı monolit mimarisine
uygun olarak geliştirilmiştir. Yeni bir mikroservis,
veritabanı tablosu veya ayrı bir uygulama oluşturulmamıştır.

### Katmanlar ve sorumluluklar

| Katman | Sınıf | Sorumluluk |
|---|---|---|
| Presentation | ReportResource | REST endpoint, yetkilendirme ve HTTP yanıtı |
| Application | ReportService | Tarih doğrulama ve rapor hesaplamaları |
| Application DTO | ReportResult | Rapor sonucunun taşınması |
| Domain | ReportRepository | Veri erişim sözleşmesi |
| Infrastructure | JpaReportRepository | JPA ve JPQL sorguları |

### Raporlama akışı

```mermaid
flowchart TD
    Admin[ADMIN kullanıcısı] --> Resource[ReportResource]
    Resource --> Service[ReportService]
    Service --> Port[ReportRepository]
    JPA[JpaReportRepository] -. uygular .-> Port
    JPA --> DB[(PostgreSQL)]
    Service --> DTO[ReportResult]
    DTO --> Resource
    Resource --> JSON[JSON yanıtı]
```

1. Yönetici GET /api/reports isteğini gönderir.
2. Mevcut yetkilendirme filtresi kimliği ve ADMIN rolünü
   kontrol eder.
3. ReportResource tarih parametrelerini Instant türüne
   dönüştürür.
4. ReportService tarih aralığını doğrular.
5. ReportRepository üzerinden gerekli veriler sorgulanır.
6. JpaReportRepository, JPQL sorgularını çalıştırır.
7. ReportService doluluk, rezervasyon ve ciro hesaplarını
   gerçekleştirir.
8. ReportResult nesnesi JSON yanıtı olarak döndürülür.

### Veri erişimi

Raporlama mevcut dört temel veri kaynağını kullanır:

| Entity | Tablo | Kullanım amacı |
|---|---|---|
| Event | events | Kapasite ve koltuk doluluğu |
| Reservation | reservations | Rezervasyon ve iptal durumları |
| Payment | payments | Tahsil edilen ödeme toplamı |
| Refund | refunds | Tamamlanan iade toplamı |

Repository sorgularında tarih aralığı başlangıç dahil,
bitiş hariç olacak şekilde uygulanır.

Rezervasyon sayıları JPQL COUNT, ödeme ve iade toplamları
JPQL SUM sorguları ile hesaplanır.

Parasal toplamların boş dönmesi durumunda BigDecimal.ZERO
kullanılır.

Parametreli JPQL sorguları kullanılır. Kullanıcıdan alınan
tarih değerleri doğrudan sorgu metnine birleştirilmez.

### Transaction sınırı

ReportService, Jakarta Transactions @Transactional
anotasyonu ile çalışır.

Raporlama işlemi mevcut verileri okur ve herhangi bir
rezervasyon, ödeme, iade veya stok kaydını değiştirmez.

PostgreSQL'in varsayılan READ COMMITTED izolasyonunda
ayrı sorgular farklı anlık veri görünümlerini okuyabilir.
Eşzamanlı veri değişiklikleri sırasında raporun bütün
alanları için tek bir tutarlı snapshot garanti edilmez.

### SOLID ilkeleri

| İlke | Raporlama modülündeki karşılığı |
|---|---|
| SRP | HTTP işlemleri, hesaplamalar ve veri erişimi ayrı sınıflardadır |
| OCP | Yeni rapor türleri mevcut iş modülleri değiştirilmeden geliştirilebilir |
| LSP | Repository uygulamaları aynı ReportRepository sözleşmesine uyar |
| ISP | Raporlama için ayrı ve amaca yönelik repository arayüzü kullanılır |
| DIP | ReportService doğrudan JPA uygulamasına değil ReportRepository arayüzüne bağımlıdır |

ReportService, repository bağımlılığını constructor
injection ile alır. Böylece servis hesaplamaları
veritabanından bağımsız olarak test edilebilir.

### DTO ve veri güvenliği

ReportResult, Java record yapısıyla tanımlanmıştır.

Raporlama yanıtı üç temel veri grubundan oluşur:

- EventOccupancy: etkinlik doluluk bilgileri.
- ReservationSummary: rezervasyon durumlarının sayıları.
- RevenueSummary: brüt ciro, iade ve net ciro.

Etkinlik listesi List.copyOf ile savunmacı biçimde
kopyalanır. Böylece dışarıdan listenin değiştirilmesi
engellenir.

Domain entity nesneleri doğrudan REST yanıtına verilmez.
Raporlama yanıtında müşteri adı, e-posta, parola,
ödeme referansı veya bilet kodu gibi kişisel ve hassas
alanlar bulunmaz.

### Hesaplama kuralları

Parasal hesaplamalarda BigDecimal kullanılır.
Doluluk oranı ve parasal toplamlar iki ondalık basamak
hassasiyetinde hesaplanır.

Net ciro, tahsil edilen ödeme toplamından tamamlanan
iadelerin çıkarılmasıyla elde edilir.

Raporlama mevcut rezervasyon, ödeme ve iade durumlarını
kullanır. Diğer ekip üyelerinin iş kuralları yeniden
uygulanmaz veya değiştirilmez.

API sözleşmesi ve ayrıntılı hesaplama kuralları:
[API.md](API.md#raporlama-üye-6).

Test sonuçları: [VERIFICATION.md](VERIFICATION.md).
