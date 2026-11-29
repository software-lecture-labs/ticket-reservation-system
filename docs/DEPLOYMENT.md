
# Çalıştırma ve application server üzerinde yayınlama

Uygulama Spring Boot/standalone HTTP server yerine Jakarta EE application server olan **Payara Micro** üzerinde WAR olarak çalışır. Payara'nın kendi JTA, CDI, JPA ve Faces uygulamaları kullanılır. Java 21 gereklidir; sürümler `pom.xml` içinde sabitlenmiştir.

## Docker Compose

Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

Linux/macOS:

```sh
cp -n .env.example .env
```

`.env` dosyasındaki gerekli ortam değişkenlerini ayarladıktan sonra:

```sh
docker compose up -d --build
docker compose logs -f app
```

PostgreSQL sağlıklı olmadan migration işlemi başlatılmaz. Flyway migration işlemlerini başarıyla tamamladıktan sonra uygulama başlatılır.

Uygulama ve PostgreSQL portları geliştirmede localhost'a bağlıdır. Değişiklik sonrası `docker compose up -d --build app` ile yeniden dağıtılır. `docker compose down` veriyi korur. Bekleyen migration dosyaları Flyway tarafından uygulanır. `down -v` veriyi sileceğinden rutin yeniden başlatma için kullanılmaz.

## Veritabanı sürümleme (Flyway)

Veritabanı şeması Flyway 11.8.2 kullanılarak sürümlü migration yaklaşımıyla yönetilir. Migration dosyaları `docker/migrations/` klasöründe bulunur.

### Migration dosyaları

| Sürüm | Dosya | Açıklama |
|---|---|---|
| V1 | V1__schema.sql | Temel veritabanı şeması |
| V2 | V2__demo.sql | Başlangıç demo verileri |
| V3 | V3__venues_categories.sql | Mekan ve kategori tabloları |
| V4 | V4__users.sql | Kullanıcı tablosu |
| V5 | V5__reservation_owner.sql | Rezervasyon sahipliği |
| V6 | V6__seats_and_reservation_lifecycle.sql | Koltuk yönetimi ve rezervasyon yaşam döngüsü |
| V7 | V7__payments_and_tickets.sql | Ödeme ve bilet tabloları |
| V8 | V8__refunds.sql | İade işlemleri |
| V9 | V9__event_management.sql | Etkinlik yönetimi |
| V10 | V10__free_refunds.sql | Ücretsiz bilet iade desteği |

Mevcut `docker/postgres/` klasörü eski entegrasyon testleriyle geriye dönük uyumluluk amacıyla korunmaktadır. Aktif veritabanı şema yönetimi `docker/migrations/` üzerinden gerçekleştirilir.

### Migration çalıştırma

Migration işlemini bağımsız olarak çalıştırmak için:

```sh
docker compose run --rm flyway migrate
```

Migration geçmişini kontrol etmek için:

```sh
docker compose run --rm flyway info
```

Migration dosyalarının doğrulanması için:

```sh
docker compose run --rm flyway validate
```

Flyway, uygulanan migration sürümlerini `flyway_schema_history` tablosunda saklar. Daha önce başarıyla uygulanmış migration dosyaları tekrar çalıştırılmaz.

Uygulanmış migration dosyaları değiştirilmemelidir. Yeni şema değişiklikleri yeni sürüm numarasına sahip migration dosyalarıyla gerçekleştirilmelidir. Her özellik sahibi kendi migration dosyasını oluşturmalıdır.

### Mevcut veritabanının Flyway'e geçirilmesi

Flyway kullanılmadan oluşturulmuş mevcut veritabanlarında baseline işleminden önce uygulama durdurulmalı, veritabanı yedeklenmeli ve mevcut şemanın ilgili migration sürümüyle tamamen uyumlu olduğu doğrulanmalıdır.

V10 ile tamamen uyumlu olduğu doğrulanan ve henüz Flyway geçmişi bulunmayan eski veritabanları için:

```sh
docker compose stop app
docker compose run --rm flyway -baselineVersion=10 baseline
docker compose run --rm flyway migrate
docker compose up -d app
```

Baseline işlemi mevcut veritabanı şemasını yeniden oluşturmaz. Doğrulanmış mevcut sürümü Flyway migration geçmişine kaydeder.

V10 ile uyumlu olmayan veya sürümü bilinmeyen veritabanlarında bu komutlar doğrudan uygulanmamalıdır. Otomatik baseline ve Flyway clean işlemi güvenlik amacıyla devre dışı bırakılmıştır.

### Migration testleri

Otomatik migration testlerini çalıştırmak için:

```sh
bash scripts/migration_test.sh
```

Test verileri `docker/tests/migration_test_data.sql` dosyasında bulunmaktadır.

Testler asıl uygulama veritabanından bağımsız, izole bir Docker Compose ortamında gerçekleştirilir.

| Test | Yerel sonuç |
|---|---|
| Temiz veritabanı kurulumu (V1-V9) | Başarılı |
| Migration test verilerinin eklenmesi | Başarılı |
| V9 sürümünde sıfır tutarlı iadenin reddedilmesi | Başarılı |
| V9'dan V10'a veri kaybı olmadan yükseltme | Başarılı |
| V10 sürümünde sıfır tutarlı iadenin kabulü ve negatif tutarın reddedilmesi | Başarılı |
| Migration işleminin tekrar çalıştırılması | Başarılı |
| Yeniden başlatma sonrasında veri kalıcılığı | Başarılı |

Yedi otomatik test aşaması yerel ortamda başarıyla tamamlanmıştır.

Ayrıca temiz veritabanında V1-V10 kurulumu, mevcut şemanın karşılaştırılması, backup/restore, baseline ve Payara Micro uygulama sağlık kontrolleri manuel olarak doğrulanmıştır.

Otomatik migration testleri `.github/workflows/ci.yml` dosyasına eklenmiştir. GitHub Actions üzerindeki CI sonucu, değişiklikler ilgili uzak dala gönderildikten veya pull request açıldıktan sonra doğrulanacaktır.

## IDE / yerel Java ile

Önce PostgreSQL'i ve Flyway migration işlemini çalıştırın:

```sh
docker compose run --rm flyway migrate
```

Java 21'i `JAVA_HOME` ve `PATH` içinde ayarlayın. Maven ayrıca kurulmak zorunda değildir; Wrapper indirir.

Windows PowerShell:

```powershell
.\scripts\start-local.ps1
```

Script `.env` değerlerini yalnızca o süreç ortamına yükler, `mvnw -Pruntime verify` çalıştırır ve Payara'yı önde başlatır. Durdurmak için Ctrl+C. Port değişikliği için `-Port 8081` verilebilir.

Linux/macOS:

```sh
set -a
. ./.env
set +a
sh mvnw -Pruntime verify
java -jar target/runtime/payara-micro.jar --addlibs target/runtime/postgresql.jar \
  --deploy target/ticket-reservation-system.war --contextroot / --disablephonehome --nocluster
```

`.env` için verilen örnek kabukla uyumludur; shell metakarakterleri içeren değerlerde uygun tırnaklama kullanın. `runtime` profili Payara ve JDBC driver JAR'larını `target/runtime` altına indirir. Normal `verify` yalnızca WAR ve kalite raporlarını üretir.

## Payara Server'a WAR dağıtımı

Java 21/Jakarta EE 11 destekleyen Payara Server kullanın. PostgreSQL JDBC sürücüsünü sunucunun library dizinine ekleyip sunucuyu yeniden başlatın.

`DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` değerlerini sunucu **başlamadan önce** ortamına verin.

Uygulama dağıtılmadan önce hedef PostgreSQL veritabanına `docker/migrations/` klasöründeki Flyway migration dosyalarını uygulayın. Harici bir PostgreSQL sunucusu kullanılıyorsa Flyway bağlantı ayarları hedef veritabanına göre yapılandırılmalıdır.

Sonra:

```sh
sh mvnw verify
asadmin deploy --contextroot / target/ticket-reservation-system.war
```

`WEB-INF/payara-resources.xml`, uygulama kapsamında `java:app/jdbc/TicketDS` pool/resource oluşturur; `persistence.xml` JTA veri kaynağını kullanır. `${ENV=...}` Payara ortam değişkeni çözümlemesidir. Aynı sunucuda farklı uygulamalar için uygulama kapsamı ad çakışmasını azaltır.

## Gerçek hosting için hazır yayın yapılandırması

Henüz bir hosting hesabına dağıtım yapılmadı. Kimlik/yetki özellikleri tamamlandıktan sonra Linux sunucuda Docker ve Compose kurulu olmalı; alan adının DNS A/AAAA kaydı bu sunucuya yönelmeli, 80/443 erişilebilir olmalıdır. `.env` değerlerini oluşturup `APP_DOMAIN=bilet.ornek.edu.tr` ekleyin; örnek alan adını kendi alan adınızla değiştirin.

```sh
docker compose -f compose.yaml -f compose.publish.yaml up -d --build
```

Caddy HTTPS bağlantısını karşılar ve istekleri Payara'ya iletir. PostgreSQL ve Payara'nın doğrudan portları localhost'ta kalır.

Yayın sonrası `/api/health`, kullanıcı → rezervasyon → ödeme → iptal demosu ve loglar kontrol edilir. Şema değiştiren smoke testi gerçek kullanıcı veritabanında çalıştırılmaz; ayrı test kurulumunda çalıştırılır.

Yayın adresi, sürüm commit'i ve ekran görüntüsü teslim kanıtlarına eklenir.

## Yedekleme ve geri yükleme

### PostgreSQL yedekleme (Backup)

Veritabanının SQL formatında yedeğini almak için:

```sh
docker compose exec -T db pg_dump -U tickets -d tickets > tickets-backup.sql
```

Kullanıcı/DB adlarını `.env` ile eşleştirin. `>` ile SQL yedeği alırken UTF-8 destekleyen shell kullanın; Windows PowerShell 5 yerine PowerShell 7 veya `cmd` tercih edilebilir.

Yedek dosyaları güvenli bir konumda saklanmalı ve GitHub deposuna yüklenmemelidir.

### PostgreSQL geri yükleme (Restore)

Geri yükleme işlemi asıl veritabanından bağımsız, boş bir test veritabanında gerçekleştirilmelidir.

İzole test ortamını oluşturmak için:

```sh
DB_PORT=55433 APP_PORT=18081 docker compose -p ticket-restore-test up -d --wait db
```

Test veritabanının boş olduğunu doğrulamak için:

```sh
DB_PORT=55433 APP_PORT=18081 docker compose -p ticket-restore-test exec -T db psql -U tickets -d tickets -c "\dt"
```

Yedeği geri yüklemek için:

```sh
DB_PORT=55433 APP_PORT=18081 docker compose -p ticket-restore-test exec -T db psql -v ON_ERROR_STOP=1 -U tickets -d tickets < tickets-backup.sql
```

Geri yükleme sonrasında tablo yapıları, kayıt sayıları ve veri içerikleri kontrol edilmelidir.

### Yedekleme ve veri kalıcılığı test sonuçları

Yerel test ortamında aşağıdaki işlemler başarıyla doğrulanmıştır:

- Mevcut PostgreSQL veritabanının yedeğinin alınması.
- Yedeğin boş ve izole bir test veritabanına yüklenmesi.
- Kaynak ve geri yüklenen veritabanındaki kayıtların karşılaştırılması.
- Geri yüklenen veritabanının Flyway baseline işlemiyle sürüm yönetimine alınması.
- Migration sonrasında mevcut verilerin korunması.
- Docker yeniden başlatma sonrasında verilerin korunması.

Backup/restore testi yerel ortamda tamamlanmıştır. Gerçek hosting ortamındaki yedekleme ve yayın sonrası smoke testleri dağıtım aşamasında ayrıca doğrulanacaktır.

## Kaynaklar

- [Payara CLI seçenekleri](https://docs.azul.com/payara-community/technical-documentation/payara-micro-documentation/payara-micro-configuration-and-management/micro-management/command-line-options/command-line-options.html)
- [Payara ortam değişkenleri](https://docs.azul.com/payara-community/technical-documentation/payara-server-documentation/general-administration/configuration-variables-reference)
- [Payara uygulama resource tanımları](https://docs.azul.com/payara-community/technical-documentation/application-deployment/deployment-descriptor-files)
- [Flyway dokümantasyonu](https://documentation.red-gate.com/flyway)
- [PostgreSQL pg_dump dokümantasyonu](https://www.postgresql.org/docs/17/app-pgdump.html)
- [PostgreSQL psql dokümantasyonu](https://www.postgresql.org/docs/17/app-psql.html)
