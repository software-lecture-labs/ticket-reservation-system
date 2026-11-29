package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import com.softwarelecture.ticket.presentation.security.SessionCsrf;
import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Yönetim sayfalarının erişim denetimi. Etkinlik servisi rol denetlemediği için her sayfa açılışı ve
 * her yazma işlemi mevcut güvenlik sınıflarından geçer; menüyü gizlemek yetmez.
 */
@Named
@RequestScoped
public class AdminAccess {
    private CurrentAccount account;
    private HttpServletRequest request;

    protected AdminAccess() {
        // CDI proxy constructor.
    }

    @Inject
    public AdminAccess(CurrentAccount account, HttpServletRequest request) {
        this.account = account;
        this.request = request;
    }

    /** Oturumu olmayan girişe gönderilir; yönetici olmayan 403 yanıtı alır. */
    public String openPage() {
        try {
            account.requireAdmin();
            return null;
        } catch (DomainException exception) {
            if (exception.getKind() == DomainException.Kind.UNAUTHENTICATED) {
                return "/giris?faces-redirect=true";
            }
            deny();
            return null;
        }
    }

    /** Yazma işleminden önce çağrılır: yönetici rolü ve oturuma ait form belirteci birlikte aranır. */
    void requireWrite() {
        account.requireAdmin();
        if (!SessionCsrf.accepts(request.getSession(false), request.getParameter("csrfToken"))) {
            throw new DomainException(DomainException.Kind.CSRF, "Oturum belirteci geçersiz. Sayfayı yenileyin.");
        }
    }

    public String getCsrfToken() {
        return SessionCsrf.token(request.getSession());
    }

    private static void deny() {
        FacesContext context = FacesContext.getCurrentInstance();
        try {
            // Ekranda gösterilen Türkçe sayfayı FacesViewFilter üretir.
            context.getExternalContext().responseSendError(HttpServletResponse.SC_FORBIDDEN, "Forbidden");
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        context.responseComplete();
    }
}
