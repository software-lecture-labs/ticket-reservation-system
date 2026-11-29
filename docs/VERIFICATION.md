# Yerel doğrulama kayıtları

## 19 Kasım 2026 — Üye 3 geliştirmesi

| Kontrol | Sonuç |
|---|---|
| Java 21 / Maven `-Pruntime verify` | Başarılı, WAR ve Payara çalışma dosyaları üretildi |
| JUnit domain/servis/güvenlik/mimari testleri | **76 test; 0 başarısızlık, 0 hata, 0 atlanan** |
| Checkstyle | 0 ihlal |
| SpotBugs | 0 bulgu / 0 analiz hatası |
| Dockerfile ile Linux üzerinde derleme ve aynı kalite kapıları | Başarılı |
| Gerçek PostgreSQL 17.6 + Payara Micro 7.2026.10 smoke paketi | **124 başarılı entegrasyon kontrolü**, süreç çıkış kodu 0 |
| XML/Python sözdizimi, yerel doküman bağlantıları, Git whitespace | Başarılı |

Tam smoke paketi mevcut kayıt/giriş/rol/CSRF/sahiplik kontrollerini de içerir. Üye 3 ek kontrolleri; sahipli ve anonim eski verilerin migration'ı, tutarsız stokta DDL rollback'i, sayfalama, aynı numaralı koltuğa yarış, gerçek Payara zamanlayıcısı, süre aşımı/iptal yarışı, iade beklerken stok koruma ve tahsis/bırakma sırasında zorlanan SQL hatalarının rollback'ini doğruladı.

Testler mevcut geliştirme volume'ü yerine `ticket-member3-20261118` Compose projesinde, 18083/15433 portlarında çalıştırıldı. Yerel çıktılar `target/member3-maven.log`, `target/member3-build.log` ve `target/member3-smoke.log` altında tutuldu; bunlar build çıktısı olduklarından commit edilmez. Smoke logundaki kasıtlı `Reservation inventory is inconsistent` hatası, başarısız migration'ın tamamen geri alındığı negatif testin beklenen çıktısıdır.

Ödeme sağlayıcısı çağrısı test edilmedi; Üye 4 için sunucu içi `ReservationCheckout` sözleşmesi ve durum/tekrar callback testleri eklendi. Bu doğrulama harici Sonar A derecesi iddia etmez. Kullanım, migration ve entegrasyon sınırları: [RESERVATIONS.md](RESERVATIONS.md).

## Geçmiş kayıt — 30 Ekim 2026 iskeleti

Tarih: 30 Ekim 2026. Bu kayıt gerçek çalıştırılan kontrolleri, CI'da çalışmak üzere eklenmiş kontrollerden ayırır.

| Kontrol | Sonuç |
|---|---|
| Java 21 kaynak ve test derlemesi | Başarılı |
| JUnit domain testleri | 11 başarılı |
| JUnit application servis testleri | 6 başarılı |
| ArchUnit katman testleri | 3 başarılı |
| Toplam | **20 test, 0 hata, 0 başarısızlık, 0 atlanan** |
| `docker compose --env-file .env.example config --quiet` | Başarılı |
| Yayın override'ı ile Compose config (`APP_DOMAIN` örnek değeriyle) | Başarılı |
| XML, Python, PowerShell sözdizimi ve Git whitespace kontrolü | Başarılı |

`mvn -o verify` sırasında derleme ve 20 test tamamlandı. Sonraki WAR paketleme aşaması, Maven War Plugin'in bazı bağımlılıkları yerel önbellekte bulunmadığı için çevrimdışı modda tamamlanamadı. Dolayısıyla bu bilgisayarda tam `verify`, Checkstyle/SpotBugs sonuçları veya tamamlanmış WAR iddia edilmiyor. Ağ erişimli bir geliştirme/CI ortamında `mvnw verify` tamamlanmalıdır.

Docker Desktop başlatma girişimi çalışan bir Linux engine üretmedi; bu nedenle Docker image build, Payara/PostgreSQL entegrasyon testleri ve gerçek hosting yayını bu oturumda doğrulanamadı. İlgili Docker dosyaları ve `scripts/smoke_test.py` eklendi. Çalışan Docker ortamında:

```sh
cp .env.example .env
docker compose up -d --build
python scripts/smoke_test.py
```

Sonar hesabı/token ayarlanmadı; gerçek A rating/gate raporu henüz alınmadı. Tamamlanacak teslim kanıtları `QUALITY.md` içindedir. Sonraki başarılı doğrulamada bu kayıt gerçek rapor bağlantılarıyla güncellenmelidir.

## 29 Kasım 2026 — Üye 6 geliştirmesi

Üye 6 kapsamında veritabanı migration altyapısı,
raporlama modülü, otomatik entegrasyon testleri ve
CI yapılandırması geliştirilmiştir.

Bu bölüm yerel ortamda gerçekten gerçekleştirilen
doğrulamalar ile henüz tamamlanmamış yayın ve kalite
kontrollerini birbirinden ayırır.

### Geliştirme ve test ortamı

| Bileşen | Teknoloji |
|---|---|
| İşletim sistemi | macOS |
| Java | Java 21 |
| Build aracı | Maven Wrapper |
| Application server | Payara Micro 7.2026.10 |
| Veritabanı | PostgreSQL 17.6 |
| Migration | Flyway 11.8.2 |
| Repository testleri | EclipseLink ve H2 |
| Entegrasyon testleri | Python |
| Container altyapısı | Docker Compose |

### Migration doğrulaması

| Kontrol | Sonuç |
|---|---|
| Flyway V1-V10 temiz kurulum | Başarılı |
| Migration tekrar çalıştırma | Başarılı, değişiklik yok |
| Eski ve yeni veritabanı şemalarının karşılaştırılması | Başarılı |
| Mevcut verilerle V9-V10 yükseltmesi | Başarılı |
| Yükseltme sonrası veri bütünlüğü | Başarılı |
| Sıfır tutarlı iade kabulü | Başarılı |
| Negatif tutarlı iade reddi | Başarılı |
| PostgreSQL backup | Başarılı |
| Boş veritabanına restore | Başarılı |
| Restore edilen verilerin karşılaştırılması | Başarılı |
| Restore edilen veritabanında Flyway V10 baseline | Başarılı |
| Yeniden başlatmada veri korunması | Başarılı |
| Otomatik migration test betiği | Başarılı |
| Mevcut REST entegrasyon testleri | Başarılı |

Migration testleri ana geliştirme veritabanından
bağımsız Docker Compose ortamlarında gerçekleştirilmiştir.

Kullanılan test ortamları:

| Compose projesi | PostgreSQL portu | Uygulama portu |
|---|---|---|
| ticket-migration-test | 55432 | 18080 |
| ticket-restore-test | 55433 | 18081 |
| ticket-upgrade-test | 55434 | 18082 |

Otomatik migration testleri geçici ve izole bir
Compose projesi kullanır. Test sonunda yalnızca
ilgili test ortamının kaynakları temizlenir.

Mevcut docker/postgres SQL dosyaları eski şema
testleriyle uyumluluğun korunması için saklanmıştır.

Flyway migration dosyaları docker/migrations
klasöründe bulunmaktadır.

Ana geliştirme veritabanının baseline işlemi
henüz gerçekleştirilmemiştir.

Migration, backup ve restore adımları:
[DEPLOYMENT.md](DEPLOYMENT.md).

### Java derleme ve kalite sonuçları

| Kontrol | Sonuç |
|---|---|
| Maven verify | BUILD SUCCESS |
| Toplam JUnit test sayısı | 314 |
| Başarılı test | 313 |
| Başarısız test | 0 |
| Hatalı test | 0 |
| Atlanan test | 1 |
| ReportServiceTest | 9 başarılı |
| JpaReportRepositoryTest | 6 başarılı |
| ArchUnit mimari testleri | 3 başarılı |
| Checkstyle | 0 ihlal |
| SpotBugs | 0 bulgu |
| WAR paketleme | Başarılı |
| Docker image build | Başarılı |

WebFlowUiTest kapsamında bir test atlanmıştır.
Bu nedenle tüm testlerin çalıştırıldığı iddia edilmez.

İlk statik analiz çalışmasında ReportResult listesinin
dışarıdan değiştirilebilmesine ilişkin SpotBugs
bulguları alınmıştır.

Liste List.copyOf ile savunmacı biçimde kopyalanarak
bulgular giderilmiş ve Maven verify başarıyla
tamamlanmıştır.

### Raporlama servis testleri

ReportServiceTest kapsamında aşağıdaki dokuz kontrol
başarıyla gerçekleştirilmiştir:

1. Etkinlik doluluk oranının hesaplanması.
2. Doluluk oranının iki ondalık basamağa yuvarlanması.
3. Rezervasyonların durumlarına göre sayılması.
4. İadeler düşüldükten sonra net cironun hesaplanması.
5. Negatif net cironun desteklenmesi.
6. Boş raporda sıfır değerlerin döndürülmesi.
7. Ters tarih aralığının reddedilmesi.
8. Eşit tarihlerin reddedilmesi.
9. Eksik tarihlerin reddedilmesi.

### Repository testleri

JpaReportRepositoryTest kapsamında gerçek JPQL
sorguları EclipseLink ve H2 üzerinde çalıştırılmıştır.

| Kontrol | Sonuç |
|---|---|
| Etkinlik tarih aralığı ve sınırları | Başarılı |
| Rezervasyon sayısı ve durum filtresi | Başarılı |
| Ödeme durumları ve tarih filtresi | Başarılı |
| Ödeme güncellenme tarihinin kullanılması | Başarılı |
| Tamamlanan iadeler ve tarih filtresi | Başarılı |
| Boş sorgu sonuçları | Başarılı |

H2 test ortamındaki UUID sütun türü uyumsuzluğu
yalnızca test veritabanı şeması üzerinde giderilmiştir.
Üretim entity sınıfları ve PostgreSQL şeması bu
nedenle değiştirilmemiştir.

### Manuel REST API doğrulaması

Raporlama API'si gerçek Payara Micro ve PostgreSQL
ortamında test edilmiştir.

| Kontrol | Beklenen ve alınan sonuç |
|---|---|
| Health endpoint | HTTP 200 |
| Anonim raporlama isteği | HTTP 401 |
| USER rolü ile raporlama | HTTP 403 |
| ADMIN rolü ile raporlama | HTTP 200 |
| Cache-Control | no-store |
| Eksik tarih | HTTP 400 |
| Geçersiz tarih | HTTP 400 |
| Ters tarih aralığı | HTTP 400 |
| Eşit tarihler | HTTP 400 |
| Başlangıç tarihinin dahil edilmesi | Başarılı |
| Bitiş tarihinin hariç tutulması | Başarılı |
| Boş tarih aralığı | Boş liste ve sıfır toplamlar |

İzole test veritabanında oluşturulan örnek kayıtlarla
aşağıdaki rapor sonuçları doğrulanmıştır.

| Rapor alanı | Sonuç |
|---|---|
| Toplam rezervasyon | 5 |
| Onaylanmış rezervasyon | 2 |
| Ödemesiz iptal | 1 |
| İade bekleyen rezervasyon | 1 |
| İadesi tamamlanan rezervasyon | 1 |
| Brüt ciro | 790.00 TRY |
| Tamamlanan iade | 350.00 TRY |
| Net ciro | 440.00 TRY |

Bekleyen 220.00 TRY tutarındaki iade net cirodan
düşülmemiştir.

Etkinlik doluluk sonuçları:

| Kapasite | Dolu koltuk | Boş koltuk | Doluluk |
|---|---|---|---|
| 100 | 0 | 100 | %0.00 |
| 60 | 2 | 58 | %3.33 |
| 150 | 1 | 149 | %0.67 |

### Otomatik raporlama entegrasyon testleri

scripts/report_smoke.py betiği gerçek uygulama
sunucusu ve PostgreSQL üzerinde çalıştırılmıştır.

Toplam 41 entegrasyon kontrolü başarıyla tamamlanmıştır.

Kontroller şunları kapsar:

- ADMIN, USER ve anonim kullanıcı yetkilendirmesi.
- Tarih parametrelerinin doğrulanması.
- Rezervasyon oluşturma.
- Ödeme işlemleri.
- Ödemesiz rezervasyon iptali.
- Tamamlanan ödeme iadesi.
- Bekleyen iade kayıtları.
- Etkinlik doluluk hesaplaması.
- Rezervasyon durumlarının sayılması.
- Brüt ciro, iade ve net ciro hesaplamaları.
- Etkinlik tarih aralığı sınırları.
- Boş rapor sonuçları.
- Test verilerinin temizlenmesi.

Otomatik test senaryosunda beklenen ve doğrulanan
finansal sonuçlar:

| Alan | Sonuç |
|---|---|
| Brüt ciro artışı | 376.50 TRY |
| Tamamlanan iade artışı | 125.50 TRY |
| Net ciro artışı | 251.00 TRY |
| Etkinlik kapasitesi | 10 |
| Dolu koltuk | 2 |
| Boş koltuk | 8 |
| Doluluk oranı | %20.00 |

Otomatik test yalnızca kendi oluşturduğu geçici
kayıtları temizler. Test sırasında başka işlemlerin
rapor toplamlarını değiştirmediği varsayılır.
Bu nedenle izole test ortamında çalıştırılmalıdır.

### Testlerin tekrar çalıştırılması

Tüm Java testleri ve kalite kontrolleri:

```bash
bash mvnw -B -ntp verify
```

Yalnızca raporlama servis testleri:

```bash
bash mvnw -B -ntp -Dtest=ReportServiceTest test
```

Yalnızca raporlama repository testleri:

```bash
bash mvnw -B -ntp -Dtest=JpaReportRepositoryTest test
```

Otomatik migration testleri:

```bash
bash scripts/migration_test.sh
```

İzole raporlama ortamının başlatılması:

```bash
COMPOSE_PROJECT_NAME=ticket-migration-test DB_PORT=55432 APP_PORT=18080 docker compose up --build -d
```

Mevcut entegrasyon testleri:

```bash
COMPOSE_PROJECT_NAME=ticket-migration-test DB_PORT=55432 APP_PORT=18080 python3 scripts/smoke_test.py --base-url http://127.0.0.1:18080
```

Raporlama entegrasyon testleri:

```bash
COMPOSE_PROJECT_NAME=ticket-migration-test DB_PORT=55432 APP_PORT=18080 python3 scripts/report_smoke.py --base-url http://127.0.0.1:18080
```

### CI yapılandırması

.github/workflows/ci.yml dosyasına aşağıdaki
kontroller eklenmiştir:

- Database migration tests.
- Reporting API integration tests.

Mevcut Maven, REST entegrasyon, log toplama,
artifact ve Sonar adımları korunmuştur.

### Henüz tamamlanmamış doğrulamalar

| Kontrol | Durum |
|---|---|
| Ana geliştirme veritabanının Flyway baseline işlemi | Bekliyor |
| GitHub Actions gerçek CI çalışması | Bekliyor |
| Sonar proje bağlantısı | Bekliyor |
| Sonar Reliability A rating | Bekliyor |
| Sonar Security A rating | Bekliyor |
| Sonar Maintainability A rating | Bekliyor |
| Gerçek hosting adresi | Bekliyor |
| Yayın sonrası smoke testi | Bekliyor |

Yerel testlerin başarılı olması, uzaktaki CI
çalışmasının veya Sonar kalite kapısının başarılı
olduğunu tek başına kanıtlamaz.

Gerçek yayın ve kalite sonuçları elde edildiğinde
bu doğrulama kaydı güncellenmelidir.

Raporlama API sözleşmesi: [API.md](API.md).

Raporlama mimarisi: [ARCHITECTURE.md](ARCHITECTURE.md).

Dağıtım ve migration: [DEPLOYMENT.md](DEPLOYMENT.md).

Kalite kabul ölçütleri: [QUALITY.md](QUALITY.md).
