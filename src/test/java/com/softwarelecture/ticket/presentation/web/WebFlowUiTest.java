package com.softwarelecture.ticket.presentation.web;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Çalışan uygulamanın web sayfalarını bir kullanıcı gibi dener: sayfayı açar, formdaki alanları doldurup
 * gönderir ve dönen sayfayı denetler. Gerçek tarayıcı değildir; JavaScript, görünüm ve klavye denenmez.
 *
 * <p>Yalnız adres verildiğinde çalışır:
 * {@code ./mvnw test -Dtest=WebFlowUiTest -Dui.baseUrl=http://localhost:8080}
 *
 * <p>Her çalıştırma yerel veritabanında bir deneme hesabı bırakır; açtığı rezervasyonları iptal eder.
 * Ödeme sahte sağlayıcıyla yapılır; ödenen rezervasyonlar iptal ve iadeyle geri bırakılır.
 */
@EnabledIfSystemProperty(named = "ui.baseUrl", matches = ".+")
class WebFlowUiTest {
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");
    private static final Pattern FORM = Pattern.compile("<form\\b[^>]*>.*?</form>", Pattern.DOTALL);
    private static final Pattern INPUT = Pattern.compile("<input\\b[^>]*>", Pattern.DOTALL);

    private final HttpClient client = HttpClient.newBuilder()
            .cookieHandler(new CookieManager())
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private URI base;
    private String openReservation;

    @Test
    void userCanRegisterReserveASeatAndCancelIt() throws IOException, InterruptedException {
        base = localBaseUrl(System.getProperty("ui.baseUrl"));
        long eventId = firstEventWithAFreeSeat();
        String ticketPath = "/bilet.xhtml?event=" + eventId;

        // 1. Girişsiz kullanıcı bilet sayfası yerine girişi görür.
        Page anonymous = get(ticketPath);
        assertEquals("/giris.xhtml", anonymous.path());

        // 2. Formdan üyelik; kullanıcı istediği etkinliğin bilet sayfasına döner.
        Page register = get("/kayit.xhtml?event=" + eventId);
        String password = UUID.randomUUID().toString();
        Page seatPage = submit(register, form(register, "id=\"register\""), "Üye ol", Map.of(
                "register:email", "ui-test-" + UUID.randomUUID() + "@example.com",
                "register:password", password,
                "register:passwordRepeat", password), List.of());
        assertEquals("/bilet.xhtml", seatPage.path(), "Üyelikten sonra bilet sayfası beklenir");
        assertContains(seatPage, "Seçimin");

        // 3. Koltuk seçilmeden gönderim rezervasyon oluşturmaz.
        String proceed = seatPage.body().contains("value=\"Devam et\"") ? "Devam et" : "Ödemeye geç";
        Page empty = submit(seatPage, form(seatPage, "id=\"booking\""), proceed,
                Map.of("booking:name", "Arayüz Testi"), List.of());
        assertContains(empty, "En az bir koltuk seç.");

        // 4. Boş bir koltukla rezervasyon ödeme sayfasını açar.
        String seat = freeSeats(empty).get(0);
        Page payment = reserve(empty, proceed, seat);

        // 5. Ayrılan koltuk artık seçilemez.
        Page reopened = get(ticketPath);
        assertFalse(freeSeats(reopened).contains(seat), "Ayrılan koltuk hâlâ seçilebiliyor: " + seat);
        assertContains(reopened, "aria-label=\"" + seat + " numaralı koltuk - Dolu\"");

        // 6. Ödeme sayfasından vazgeçmek koltuğu bırakır.
        Page givenUp = submit(payment, form(payment, "id=\"payment\""), "Evet, vazgeç", Map.of(), List.of());
        assertEquals("/bilet.xhtml", givenUp.path(), "Vazgeçince bilet sayfası beklenir");
        assertContains(givenUp, "Rezervasyon iptal edildi");
        openReservation = null;
        assertTrue(freeSeats(givenUp).contains(seat), "Vazgeçilen koltuk boşa çıkmadı: " + seat);

        // 7. Yeni rezervasyonun ödeme sayfasına listeden dönülür.
        reserve(givenUp, proceed, seat);
        assertContains(get("/rezervasyonlarim.xhtml"), "odeme.xhtml?reservation=" + openReservation);
        assertContains(get("/odeme.xhtml?reservation=" + openReservation), "Koltukların süreli olarak ayrıldı");
        assertContains(get("/odeme.xhtml?reservation=" + UUID.randomUUID()), "Rezervasyon bulunamadı");

        // 8. Rezervasyonlarım sayfasından iptal.
        Page cancelled = cancelFromList(openReservation);
        assertContains(cancelled, "Rezervasyon iptal edildi");
        assertContains(cancelled, "İptal edildi");
        openReservation = null;
        assertTrue(freeSeats(get(ticketPath)).contains(seat), "İptal edilen koltuk boşa çıkmadı: " + seat);

        // 9. Ödeme bileti üretir; listeden iptal iadeyi de tamamlar ve koltuğu bırakır.
        pay(reserve(get(ticketPath), proceed, seat));
        assertContains(get("/rezervasyonlarim.xhtml"), "Biletimi gör");
        Page refunded = cancelFromList(openReservation);
        assertContains(refunded, "iade tamamlandı");
        assertContains(refunded, "İade edildi");
        openReservation = null;
        assertTrue(freeSeats(get(ticketPath)).contains(seat), "İade edilen koltuk boşa çıkmadı: " + seat);

        // 10. Hesabım sayfasındaki numarayla iptal de aynı iadeyi yapar.
        pay(reserve(get(ticketPath), proceed, seat));
        Page account = get("/hesabim.xhtml");
        Page byNumber = submit(account, form(account, "id=\"cancel\""), "Rezervasyonu iptal et",
                Map.of("cancel:reference", openReservation), List.of());
        assertContains(byNumber, "iade tamamlandı");
        assertContains(byNumber, "İade edildi");
        openReservation = null;
        assertTrue(freeSeats(get(ticketPath)).contains(seat), "İade edilen koltuk boşa çıkmadı: " + seat);

        // 11. Normal kullanıcı yönetim sayfalarına erişemez.
        for (String path : List.of("/yonetim.xhtml", "/yonetim-etkinlik.xhtml")) {
            Page denied = get(path);
            assertEquals(403, denied.status(), path);
            assertContains(denied, "Bu sayfaya erişim yetkin yok.");
        }
    }

    private Page reserve(Page seatPage, String button, String seat) throws IOException, InterruptedException {
        Page payment = submit(seatPage, form(seatPage, "id=\"booking\""), button,
                Map.of("booking:name", "Arayüz Testi"), List.of(seat));
        assertEquals("/odeme.xhtml", payment.path(), "Rezervasyondan sonra ödeme sayfası beklenir");
        assertContains(payment, "Koltukların süreli olarak ayrıldı");
        openReservation = find(payment.body(), "Rezervasyon no:\\s*([0-9a-f-]{36})", "rezervasyon numarası");
        return payment;
    }

    private void pay(Page payment) throws IOException, InterruptedException {
        String button = payment.body().contains("value=\"Bileti onayla\"") ? "Bileti onayla" : "Ödemeyi tamamla";
        Page ticket = submit(payment, form(payment, "id=\"payment\""), button, Map.of(), List.of());
        assertContains(ticket, "Biletin hazır");
        assertContains(ticket, "Bilet kodu");
    }

    /** Test yarıda kalırsa koltuk tutulu kalmasın diye iptal bir kez daha denenir. */
    @AfterEach
    void releaseTheSeat() throws IOException, InterruptedException {
        if (openReservation != null) {
            cancelFromList(openReservation);
        }
    }

    /** Test veri yazdığı için yalnız bu bilgisayarda çalışan uygulamayı kabul eder. */
    private static URI localBaseUrl(String value) {
        URI uri = URI.create(value);
        if (!LOCAL_HOSTS.contains(String.valueOf(uri.getHost()))) {
            fail("ui.baseUrl yalnız localhost olabilir.");
        }
        return uri;
    }

    private long firstEventWithAFreeSeat() throws IOException, InterruptedException {
        // Bilet sayfası oturum istediği için aday, herkese açık ana sayfadan ve detay sayfasından seçilir.
        Matcher links = Pattern.compile("etkinlik\\.xhtml\\?id=(\\d+)").matcher(get("/index.xhtml").body());
        while (links.find()) {
            if (get("/etkinlik.xhtml?id=" + links.group(1)).body().contains("bilet.xhtml?event=")) {
                return Long.parseLong(links.group(1));
            }
        }
        return fail("Ana sayfada satışa açık etkinlik yok.");
    }

    private Page cancelFromList(String reservation) throws IOException, InterruptedException {
        Page list = get("/rezervasyonlarim.xhtml");
        return submit(list, form(list, "value=\"" + reservation + "\""), "Evet, iptal et", Map.of(), List.of());
    }

    private Page get(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(base.resolve(path)).GET());
    }

    /** Tarayıcı gibi gönderir: gizli alanlar, doldurulan alanlar, seçilen koltuklar ve basılan düğme. */
    private Page submit(Page page, String form, String button, Map<String, String> values, List<String> seats)
            throws IOException, InterruptedException {
        List<String> fields = new ArrayList<>();
        boolean pressed = false;
        Matcher inputs = INPUT.matcher(form);
        while (inputs.find()) {
            String tag = inputs.group();
            String name = attribute(tag, "name");
            String type = attribute(tag, "type");
            if (name == null || "checkbox".equals(type)) {
                continue;
            }
            if ("submit".equals(type)) {
                if (button.equals(attribute(tag, "value"))) {
                    fields.add(field(name, button));
                    pressed = true;
                }
            } else {
                String current = attribute(tag, "value");
                fields.add(field(name, values.getOrDefault(name, current == null ? "" : current)));
            }
        }
        assertTrue(pressed, "Formda düğme bulunamadı: " + button);
        values.keySet().forEach(name -> assertTrue(form.contains("name=\"" + name + "\""),
                "Formda alan bulunamadı: " + name));
        seats.forEach(seat -> fields.add(field("seat", seat)));

        String action = attribute(form.substring(0, form.indexOf('>') + 1), "action");
        return send(HttpRequest.newBuilder(page.uri().resolve(action))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(
                        fields.stream().collect(Collectors.joining("&")))));
    }

    private Page send(HttpRequest.Builder request) throws IOException, InterruptedException {
        HttpResponse<String> response = client.send(request.timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Page(response.uri(), response.statusCode(), response.body());
    }

    private static String form(Page page, String marker) {
        Matcher forms = FORM.matcher(page.body());
        while (forms.find()) {
            if (forms.group().contains(marker)) {
                return forms.group();
            }
        }
        return fail("Form bulunamadı (" + marker + ") " + page.path() + " [" + page.status() + "]");
    }

    private static List<String> freeSeats(Page page) {
        List<String> seats = new ArrayList<>();
        Matcher inputs = INPUT.matcher(page.body());
        while (inputs.find()) {
            String tag = inputs.group();
            if ("seat".equals(attribute(tag, "name")) && attribute(tag, "disabled") == null) {
                seats.add(attribute(tag, "value"));
            }
        }
        assertFalse(seats.isEmpty(), "Sayfada seçilebilir koltuk yok: " + page.path());
        return seats;
    }

    private static String attribute(String tag, String name) {
        Matcher matcher = Pattern.compile("\\s" + name + "=\"([^\"]*)\"").matcher(tag);
        return matcher.find() ? matcher.group(1).replace("&amp;", "&") : null;
    }

    private static String field(String name, String value) {
        return URLEncoder.encode(name, StandardCharsets.UTF_8) + "="
                + URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String find(String text, String regex, String what) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        return matcher.find() ? matcher.group(1) : fail("Sayfada " + what + " bulunamadı.");
    }

    /** Hata mesajına sayfanın tamamı yazılmaz; yalnız aranan metin, adres ve durum kodu verilir. */
    private static void assertContains(Page page, String text) {
        assertTrue(page.body().contains(text),
                "Beklenen metin yok: \"" + text + "\" (" + page.path() + ", " + page.status() + ")");
    }

    private record Page(URI uri, int status, String body) {
        String path() {
            return uri.getPath();
        }
    }
}
