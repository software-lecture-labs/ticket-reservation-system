package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.RegisteredUser;
import com.softwarelecture.ticket.application.service.IdentityService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import jakarta.faces.application.FacesMessage;
import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.SecurityContext;
import java.lang.reflect.Proxy;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link AccountView} giriş, kayıt, çıkış ve sayfa erişimi; sunucu ve veritabanı olmadan. */
class AccountViewFlowTest {
    private final FakeWebRequest web = new FakeWebRequest();
    private final BookingView bookingForm = new BookingView(null, null, null, null);
    private FakeFaces.Context faces;

    private Optional<RegisteredUser> authenticated;
    private RegisteredUser registered;
    private DomainException identityFailure;
    private AuthenticationStatus containerStatus = AuthenticationStatus.SUCCESS;
    private CurrentAccount account;

    @BeforeEach
    void setUp() {
        faces = FakeFaces.install();
        registered = new RegisteredUser(web.owner, "ayse@example.com", "USER");
        authenticated = Optional.of(registered);
        account = web.account();
    }

    @AfterEach
    void tearDown() {
        faces.close();
    }

    @Test
    void successfulLoginOpensTheSessionAndGoesHome() {
        web.withValidToken();
        AccountView view = view();
        view.setEmail("ayse@example.com");
        view.setPassword("parola-123456");

        assertEquals("/index?faces-redirect=true", view.login());
        assertEquals(registered, web.attributes.get(CurrentAccount.SESSION_KEY));
        assertEquals("ayse@example.com", view.getEmail());
        assertEquals("parola-123456", view.getPassword());
    }

    @Test
    void loginFromAnEventPageReturnsToThatEventTicketPage() {
        web.withValidToken();
        AccountView view = view();
        view.setEventId("42");

        assertEquals(AccountView.targetAfterSignIn("42"), view.login());
        assertEquals("42", view.getEventId());
    }

    @Test
    void wrongCredentialsAreReportedWithoutOpeningASession() {
        authenticated = Optional.empty();
        web.withValidToken();

        assertNull(view().login());
        assertEquals("E-posta veya parola hatalı.", faces.messages().get(0).getSummary());
        assertFalse(web.attributes.containsKey(CurrentAccount.SESSION_KEY));
    }

    @Test
    void invalidInputFromTheServiceIsShownAsAnError() {
        identityFailure = new DomainException(DomainException.Kind.VALIDATION, "Parola çok kısa.");
        web.withValidToken();

        assertNull(view().login());
        assertEquals("Parola çok kısa.", faces.messages().get(0).getSummary());
    }

    @Test
    void containerRefusalIsReportedAndNoSessionAttributeIsLeftBehind() {
        containerStatus = AuthenticationStatus.SEND_FAILURE;
        web.withValidToken();

        assertNull(view().login());
        assertEquals("Giriş yapılamadı. Sayfayı yenileyip tekrar deneyin.", faces.messages().get(0).getSummary());
        assertFalse(web.attributes.containsKey(CurrentAccount.SESSION_KEY));
    }

    @Test
    void loginWithoutAValidTokenIsRefused() {
        web.param("csrfToken", "yanlis");

        assertNull(view().login());
        assertEquals("Oturum belirteci geçersiz. Sayfayı yenileyin.", faces.messages().get(0).getSummary());
        assertFalse(web.attributes.containsKey(CurrentAccount.SESSION_KEY));
    }

    @Test
    void registrationWithoutAValidTokenIsRefused() {
        web.param("csrfToken", "yanlis");

        assertNull(view().register());
        assertEquals("Oturum belirteci geçersiz. Sayfayı yenileyin.", faces.messages().get(0).getSummary());
    }

    @Test
    void logoutWithoutAValidTokenIsRefused() {
        web.param("csrfToken", "yanlis");

        assertNull(view().logout());
        assertEquals("Oturum belirteci geçersiz. Sayfayı yenileyin.", faces.messages().get(0).getSummary());
    }

    @Test
    void registrationSignsTheNewUserIn() {
        web.withValidToken();
        AccountView view = view();
        view.setPassword("parola-123456");
        view.setPasswordRepeat("parola-123456");

        assertEquals("/index?faces-redirect=true", view.register());
        assertEquals(registered, web.attributes.get(CurrentAccount.SESSION_KEY));
        assertEquals("parola-123456", view.getPasswordRepeat());
    }

    @Test
    void registrationWithDifferentPasswordsIsRefused() {
        web.withValidToken();
        AccountView view = view();
        view.setPassword("parola-123456");
        view.setPasswordRepeat("baska-parola");

        assertNull(view.register());
        assertEquals("Parolalar aynı değil.", faces.messages().get(0).getSummary());
    }

    @Test
    void registrationWithoutAPasswordIsRefused() {
        web.withValidToken();
        AccountView view = view();
        view.setPasswordRepeat("parola-123456");

        assertNull(view.register());
        assertFalse(web.attributes.containsKey(CurrentAccount.SESSION_KEY));
    }

    @Test
    void registrationConflictFromTheServiceIsShown() {
        identityFailure = new DomainException(DomainException.Kind.CONFLICT, "Bu e-posta adresi zaten kayıtlı.");
        web.withValidToken();
        AccountView view = view();
        view.setPassword("parola-123456");
        view.setPasswordRepeat("parola-123456");

        assertNull(view.register());
        assertEquals(FacesMessage.SEVERITY_ERROR, faces.messages().get(0).getSeverity());
    }

    @Test
    void logoutGoesHome() {
        web.withValidToken();

        assertEquals("/index?faces-redirect=true", view().logout());
    }

    @Test
    void visitorOnAProtectedPageIsSentToLoginKeepingTheEvent() {
        account = FakeWebRequest.visitor();
        AccountView view = view();
        view.setEventId("5");

        assertEquals(AccountView.withEvent("/giris", "5"), view.requireLogin());
    }

    @Test
    void visitorOpeningTheTicketPageIsSentToLoginKeepingTheEvent() {
        account = FakeWebRequest.visitor();
        AccountView view = view();
        view.setEventId("5");

        assertEquals(AccountView.withEvent("/giris", "5"), view.openTicketPage());
    }

    @Test
    void visitorHasNoAccountMenu() {
        account = FakeWebRequest.visitor();
        AccountView view = view();

        assertNull(view.getUser());
        assertFalse(view.isAdmin());
        assertNull(view.getInitial());
    }

    @Test
    void signedInUserPassesTheLoginCheck() {
        assertNull(view().requireLogin());
    }

    @Test
    void signedInUserOpensTheTicketPageWithTheAccountEmailFilledIn() {
        AccountView view = view();
        view.setEventId("5");

        assertNull(view.openTicketPage());
        assertEquals(5L, bookingForm.getEventId());
        assertEquals("kisi@example.com", bookingForm.getCustomerEmail());
    }

    @Test
    void menuInformationComesFromTheSignedInAccount() {
        AccountView user = view();

        assertEquals("kisi@example.com", user.getUser().email());
        assertFalse(user.isAdmin());
        assertEquals("K", user.getInitial());
    }

    @Test
    void adminAccountIsRecognisedForTheMenu() {
        account = web.account("ADMIN");

        assertTrue(view().isAdmin());
    }

    @Test
    void formTokenComesFromTheSession() {
        assertEquals(web.token(), view().getCsrfToken());
    }

    private AccountView view() {
        IdentityService identity = new IdentityService() {
            @Override
            public Optional<RegisteredUser> authenticate(String email, String password) {
                if (identityFailure != null) {
                    throw identityFailure;
                }
                return authenticated;
            }

            @Override
            public RegisteredUser register(String email, String password) {
                if (identityFailure != null) {
                    throw identityFailure;
                }
                return registered;
            }
        };
        SecurityContext security = (SecurityContext) Proxy.newProxyInstance(
                SecurityContext.class.getClassLoader(), new Class<?>[] {SecurityContext.class},
                (target, called, args) -> "authenticate".equals(called.getName()) ? containerStatus : null);
        return new AccountView(identity, account, security, web.request(), () -> bookingForm);
    }
}
