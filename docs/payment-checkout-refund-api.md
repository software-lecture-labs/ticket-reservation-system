# Checkout ve iade REST API sözleşmesi

Ödeme sağlayıcısı sahtedir (`FakePaymentGateway`): para hareketi yapmaz, kart bilgisi toplanmaz ve varsayılan olarak her isteği onaylar.

## Akış

1. `POST /api/reservations` koltukları süreli tutar (`ACTIVE`).
2. `POST /api/checkout` tutmayı öder. Onayda ödeme `APPROVED`, rezervasyon `CONFIRMED` olur ve bilet üretilir; üçü aynı transaction içinde yazılır.
3. `POST /api/reservations/{id}/cancel` ödenmiş rezervasyonu `REFUND_PENDING` yapar; koltuklar henüz bırakılmaz.
4. `POST /api/refunds` iadeyi yapar. Rezervasyon `REFUNDED` olur, koltuklar bırakılır, bilet geçersizleşir ve iade `COMPLETED` olur.

Ücretsiz rezervasyon da aynı akıştan geçer; tutar sıfırdır.

## Ortak istek kuralları

- İki uç da JSON gövdesi alır. `Content-Type` değeri `application/json` olmalı.
- Idempotency anahtarı yalnızca JSON gövdesindeki `idempotencyKey` alanından alınır. `Idempotency-Key` HTTP üstbilgisi bu sözleşmede kullanılmaz. Anahtar zorunludur, yalnızca boşluklardan oluşamaz ve en fazla 255 karakter olabilir.
- Kimlik, mevcut oturum çerezi ve doğrulanmış container principal üzerinden `CurrentAccount` ile çözülür. İstek gövdesinden `userId` alınmaz. Checkout rezervasyon sahibine, normal iade ödeme sahibine açıktır. `ADMIN` rolü sahiplik kontrolünü kaldırmaz.
- İki uç da `@ProtectedOperation` filtresini kullanır. İstemci aktif oturuma ait belirteci `X-CSRF-Token` üstbilgisinde göndermeli. Girişten sonra `GET /api/auth/csrf` ile güncel belirteç alınabilir.
- Ödeme tutarı rezervasyon kaydından, iade tutarı ödeme kaydından alınır. İstemci tutar, para birimi veya sağlayıcı referansı belirleyemez. Sistem telafisi için istemciye işlem türü veya ayrı bir REST ucu sunulmaz.
- Başarılı yanıtlar `Cache-Control: no-store` taşır.

## POST /api/checkout

İstek alanları `reservationId` (standart UUID metni) ve `idempotencyKey` (metin).

```json
{
  "reservationId": "00000000-0000-0000-0000-000000000001",
  "idempotencyKey": "checkout-order-1"
}
```

Yanıt `paymentId` (UUID metni), `status` (ödeme durumu), `completed` (boolean) ve varsa `ticket` içerir. `ticket`, `id`, `code` ve UTC ISO 8601 biçiminde `issuedAt` alanlarından oluşur. Yalnızca `APPROVED` durumunda geçerli bilet varsa `completed` değeri `true` olur. Diğer durumlarda `ticket` alanı bulunmaz. İadesi tamamlanmış ödemenin tekrar isteği `APPROVED`, `completed: false` ve biletsiz döner.

```json
{
  "paymentId": "00000000-0000-0000-0000-000000000002",
  "status": "APPROVED",
  "completed": true,
  "ticket": {
    "id": "00000000-0000-0000-0000-000000000003",
    "code": "0123456789abcdef0123456789abcdef",
    "issuedAt": "2030-01-01T12:00:00Z"
  }
}
```

| Ödeme durumu | Anlamı |
| --- | --- |
| `PENDING` | Ödeme girişimi kaydedildi, kesin sonuç henüz yok. |
| `UNKNOWN` | Sağlayıcı sonucu belirsiz. Tahsilat gerçekleşmiş olabileceğinden yeni bir anahtarla tekrar ödeme başlatılamaz. |
| `DECLINED` | Sağlayıcı kesin red verdi. Yeni bir anahtarla tekrar denenebilir. |
| `APPROVED` | Ödeme onaylandı ve rezervasyon doğrulandı. |
| `COMPENSATION_REQUIRED` | Sağlayıcı tahsilatı onayladı ancak rezervasyon doğrulanamadı (tutma iptal edildi, süresi doldu veya kayıt yazılamadı). Sistem telafi iadesi başlatır. Arayüz bilet veya başarı göstermemeli. |

Süresi dolmuş, iptal edilmiş veya zaten ödenmiş rezervasyon için tahsilat başlatılmaz (`409`). Pasife alınmış bir etkinlikte önceden tutulmuş koltukların ödemesi şu an kabul edilir.

## POST /api/refunds

Normal iade isteğinin alanları `paymentId` (standart UUID metni) ve `idempotencyKey` (metin). Rezervasyon `REFUND_PENDING` değilse sağlayıcı çağrılmadan `409` döner.

```json
{
  "paymentId": "00000000-0000-0000-0000-000000000002",
  "idempotencyKey": "refund-order-1"
}
```

Yanıt `refundId` (UUID metni), `status` (iade durumu) ve `completed` (boolean) içerir.

```json
{
  "refundId": "00000000-0000-0000-0000-000000000004",
  "status": "COMPLETED",
  "completed": true
}
```

| İade durumu | Anlamı |
| --- | --- |
| `PENDING` | İade girişimi kaydedildi, kesin sonuç henüz yok. |
| `UNKNOWN` | Sağlayıcı sonucu belirsiz. Yeni bir anahtarla ikinci iade başlatılamaz. |
| `DECLINED` | Sağlayıcı iadeyi kesin olarak reddetti. Yeni bir anahtarla tekrar denenebilir. |
| `PROVIDER_APPROVED` | Sağlayıcı iadeyi onayladı ancak yerel tamamlama yazılamadı. Aynı anahtarla tekrar istek, sağlayıcıyı yeniden çağırmadan tamamlar. |
| `COMPLETED` | Sağlayıcı iadesi ve yerel tamamlama kaydedildi. `completed` değeri `true` olur. |

Ödeme ve iade sağlayıcısının dahili referansları yanıtlarda bulunmaz.

## HTTP durumları

| Kod | Kullanım |
| --- | --- |
| `200` | Yeni veya mevcut işlem durumu DTO ile döndürülür. Kesin red ve bekleyen sonuç da bu kodla dönebilir. |
| `400` | Eksik veya bozuk JSON, geçersiz UUID ya da eksik, boş veya uzun idempotency anahtarı. |
| `401` | Oturum yok veya oturumun kimliği doğrulanamıyor. |
| `403` | Sahiplik kontrolü başarısız veya `X-CSRF-Token` eksik ya da geçersiz. |
| `404` | İstenen rezervasyon veya ödeme bulunamadı. |
| `409` | Anahtar başka rezervasyon veya ödeme için kullanılmış, başka bir girişim işlemi engelliyor ya da mevcut durum işleme izin vermiyor. |
| `415` | Gövde `application/json` değil. |
| `500` | Beklenmeyen sunucu veya kayıt hatası. Hata eşleyicisi genel mesaj ve tanılama referansı döndürür. |

Uygulama hataları `code` ve `message` alanlarını taşır. Okunamayan istek gövdesi `400 VALIDATION` döner.

## Durum geçişleri

```mermaid
stateDiagram-v2
  [*] --> PENDING: Ödeme girişimi
  PENDING --> APPROVED: Onay + rezervasyon doğrulandı
  PENDING --> DECLINED: Red
  PENDING --> UNKNOWN: Sonuç belirsiz
  PENDING --> COMPENSATION_REQUIRED: Onay var, rezervasyon doğrulanamadı
```

```mermaid
stateDiagram-v2
  [*] --> PENDING: İade girişimi
  PENDING --> PROVIDER_APPROVED: Sağlayıcı onayı
  PENDING --> DECLINED: Red
  PENDING --> UNKNOWN: Sonuç belirsiz
  PROVIDER_APPROVED --> COMPLETED: Yerel tamamlama
```

## Hata, tekrar ve telafi sınırları

Sağlayıcı çağrısı veritabanı transaction'ının dışındadır; JTA harici sağlayıcıyı atomik olarak geri alamaz. Girişim kaydı çağrıdan önce commit edilir.

- Aynı anahtarla tekrar istek ikinci tahsilat veya ikinci iade göndermez.
- Tahsilat onaylandığı halde onay yazılamazsa ödeme ayrı bir transaction ile `COMPENSATION_REQUIRED` yapılır ve telafi iadesi başlatılır. Telafi başlatılamazsa aynı checkout anahtarıyla gelen sonraki istek yeniden başlatır.
- Telafi iadesi `DECLINED` veya `UNKNOWN` olursa otomatik tekrar yoktur; elle uzlaştırma gerekir.
- `UNKNOWN` ödeme veya iade ile süreç yarıda kaldığı için `PENDING` kalan kayıtlar otomatik uzlaştırılmaz.
- Gerçek bir sağlayıcı eklenecekse outbox ve arka plan uzlaştırması tasarlanmalıdır.

## Üye 5 için entegrasyon notları

- Her yeni işlem niyeti için bir anahtar üret ve aynı rezervasyon ya da ödeme için yeniden gönderimlerde bu anahtarı aynen kullan. Aynı kullanıcı, aynı kaynak ve aynı anahtar kaydedilmiş sonucu tekrar okur.
- Ağ hatası, `500`, `PENDING` veya `UNKNOWN` sonrasında yeni anahtar üretip işlemi yeniden başlatma. Tekrar istekte aynı anahtarı kullan. `COMPENSATION_REQUIRED` durumunu ayrı bir durum olarak göster.
- İşlem tamamlanmasını `completed` üzerinden belirle. Checkout’ta bilet ancak alan mevcutsa gösterilmeli. İadede `PROVIDER_APPROVED` için yerel tamamlama bekleniyor durumu gösterilmeli.
- Bir rezervasyonun ödeme veya bilet bilgisini anahtar olmadan okuyan bir REST ucu yok; REST istemcisi `paymentId` değerini checkout yanıtından saklamalı.
- Faces sayfaları aynı bilgiyi `PaymentOverviewService.find(userId, reservationId)` ile okur. Yalnız rezervasyon sahibine `paymentId`, ödeme durumu, geçerli bilet, iade durumu ve reddedilen girişim sayıları döner. İade, rezervasyon `REFUND_PENDING` olduktan sonra `RefundService.refund` ile ayrıca istenir.

## Mevcut veritabanını yükseltme

Boş Compose volume üzerinde migration'lar sırayla uygulanır. Daha önce `009` uygulanmış bir volume için ücretsiz bilet iadesine izin veren `010` bir kez çalıştırılmalı:

```powershell
docker compose exec -T db sh -c 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /docker-entrypoint-initdb.d/010-free-refunds.sql'
```

## Doğrulama

`./mvnw verify` model ve servis senaryolarını (onay, red, belirsiz sonuç, tekrar istek, yazma hatası, telafi) çalıştırır. `python scripts/smoke_test.py`, `checkout_smoke.py` üzerinden gerçek Payara ve PostgreSQL'de erişim denetimini, istek doğrulamayı, eşzamanlı istekleri, ücretsiz bileti, telafiyi ve yarıda kalan iadenin tamamlanmasını dener. Sağlayıcı reddi ve kesintisi birim testlerindedir.
