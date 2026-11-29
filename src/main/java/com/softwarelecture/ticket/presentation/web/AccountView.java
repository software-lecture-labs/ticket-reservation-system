package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.RegisteredUser;
import com.softwarelecture.ticket.application.service.IdentityService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import com.softwarelecture.ticket.presentation.security.SessionAuthentication.VerifiedIdentity;
import com.softwarelecture.ticket.presentation.security.SessionCsrf;
import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Provider;
import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.SecurityContext;
import jakarta.security.enterprise.authentication.mechanism.http.AuthenticationParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Locale;
import java.util.Optional;

/** Giriş, kayıt, çıkış ve sayfa erişimi. Kimlik doğrulama kuralları servis ve güvenlik katmanındadır. */
@Named
@RequestScoped
public class AccountView {
    private static final String REDIRECT = "?faces-redirect=true";

    private IdentityService identity;
    private CurrentAccount account;
    private SecurityContext security;
    private HttpServletRequest request;
    private Provider<BookingView> booking;

    private String email;
    private String password;
    private String passwordRepeat;
    private String eventId;

    protected AccountView() {
        // CDI proxy constructor.
    }

    @Inject
    public AccountView(IdentityService identity, CurrentAccount account, SecurityContext security,
                       HttpServletRequest request, Provider<BookingView> booking) {
        this.identity = identity;
        this.account = account;
        this.security = security;
        this.request = request;
        this.booking = booking;
    }

    public String login() {
        if (!acceptsForm()) {
            return null;
        }
        try {
            Optional<RegisteredUser> found = identity.authenticate(email, password);
            if (found.isEmpty()) {
                error("E-posta veya parola hatalı.");
                return null;
            }
            return signIn(found.get());
        } catch (DomainException exception) {
            error(exception.getMessage());
            return null;
        }
    }

    public String register() {
        if (!acceptsForm()) {
            return null;
        }
        if (password == null || !password.equals(passwordRepeat)) {
            error("Parolalar aynı değil.");
            return null;
        }
        try {
            return signIn(identity.register(email, password));
        } catch (DomainException exception) {
            error(exception.getMessage());
            return null;
        }
    }

    public String logout() {
        if (!acceptsForm()) {
            return null;
        }
        clearSession();
        return "/index" + REDIRECT;
    }

    /** Sayfa açılırken sunucuda çalışır; oturumu olmayan kullanıcı giriş ekranına gönderilir. */
    public String requireLogin() {
        return getUser() == null ? withEvent("/giris", eventId) : null;
    }

    /** Bilet sayfası: oturum zorunludur, hesap e-postası forma hazır gelir. */
    public String openTicketPage() {
        RegisteredUser user = getUser();
        if (user == null) {
            return withEvent("/giris", eventId);
        }
        BookingView form = booking.get();
        form.setEventId(EventDetailView.parseId(eventId));
        form.setCustomerEmail(user.email());
        return null;
    }

    /** Oturum açmış kullanıcı; ziyaretçi için null. */
    public RegisteredUser getUser() {
        try {
            return account.require();
        } catch (DomainException exception) {
            return null;
        }
    }

    /** Yalnız menü görünürlüğü içindir; yönetim sayfaları erişimi ayrıca denetler. */
    public boolean isAdmin() {
        RegisteredUser user = getUser();
        return user != null && "ADMIN".equals(user.role());
    }

    public String getInitial() {
        RegisteredUser user = getUser();
        return user == null ? null : user.email().substring(0, 1).toUpperCase(Locale.forLanguageTag("tr-TR"));
    }

    public String getCsrfToken() {
        return SessionCsrf.token(request.getSession());
    }

    /** Giriş sonrası hedef yalnız sayısal etkinlik kimliğinden üretilir; dışarıdan adres kabul edilmez. */
    static String targetAfterSignIn(String requestedEvent) {
        return EventDetailView.parseId(requestedEvent) == null
                ? "/index" + REDIRECT : withEvent("/bilet", requestedEvent);
    }

    static String withEvent(String page, String requestedEvent) {
        Long id = EventDetailView.parseId(requestedEvent);
        return page + REDIRECT + (id == null ? "" : "&event=" + id);
    }

    private String signIn(RegisteredUser user) {
        // REST girişiyle aynı sıra: eski oturum kapatılır, yeni oturumda kapsayıcı kimliği kurulur.
        clearSession();
        HttpSession session = request.getSession(true);
        HttpServletResponse response =
                (HttpServletResponse) FacesContext.getCurrentInstance().getExternalContext().getResponse();
        AuthenticationStatus status = security.authenticate(request, response,
                AuthenticationParameters.withParams().credential(new VerifiedIdentity(user)));
        if (status != AuthenticationStatus.SUCCESS) {
            clearSession();
            error("Giriş yapılamadı. Sayfayı yenileyip tekrar deneyin.");
            return null;
        }
        session.setAttribute(CurrentAccount.SESSION_KEY, user);
        return targetAfterSignIn(eventId);
    }

    private void clearSession() {
        try {
            request.logout();
        } catch (ServletException exception) {
            throw new IllegalStateException("Oturum kapatılamadı.", exception);
        }
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    private boolean acceptsForm() {
        if (SessionCsrf.accepts(request.getSession(false), request.getParameter("csrfToken"))) {
            return true;
        }
        error("Oturum belirteci geçersiz. Sayfayı yenileyin.");
        return false;
    }

    private static void error(String text) {
        FacesContext.getCurrentInstance().addMessage(null,
                new FacesMessage(FacesMessage.SEVERITY_ERROR, text, null));
    }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getPasswordRepeat() { return passwordRepeat; }
    public void setPasswordRepeat(String passwordRepeat) { this.passwordRepeat = passwordRepeat; }
    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
}
