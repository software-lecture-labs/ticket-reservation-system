package com.softwarelecture.ticket.presentation.web;

import jakarta.faces.application.ViewExpiredException;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Web sayfalarının önbellek ayarı ve hata ekranı. Yalnız Faces isteklerinde çalışır; REST yanıtları etkilenmez.
 */
@WebFilter(servletNames = "Faces Servlet")
public class FacesViewFilter implements Filter {
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletResponse http = (HttpServletResponse) response;
        http.setHeader("Cache-Control", "no-store");
        ErrorCapture capture = new ErrorCapture(http);
        try {
            chain.doFilter(request, capture);
        } catch (ServletException exception) {
            if (!(exception.getRootCause() instanceof ViewExpiredException) || http.isCommitted()) {
                throw exception;
            }
            capture.status = HttpServletResponse.SC_GONE;
        }
        if (capture.status != 0) {
            write(http, capture.status, ((HttpServletRequest) request).getContextPath());
        }
    }

    private static void write(HttpServletResponse response, int status, String contextPath) throws IOException {
        // Yarım kalan çıktı atılır; sıfırlama başlıkları da sildiği için önbellek ayarı yeniden verilir.
        response.reset();
        response.setStatus(status);
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("text/html");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(errorPage(status, contextPath));
    }

    /** Bu üç durum dışındaki hata kodları sunucunun olağan davranışına bırakılır; onlar için null döner. */
    static String errorMessage(int status) {
        return switch (status) {
            case HttpServletResponse.SC_FORBIDDEN -> "Bu sayfaya erişim yetkin yok.";
            case HttpServletResponse.SC_NOT_FOUND -> "Sayfa bulunamadı.";
            case HttpServletResponse.SC_GONE -> "Formun süresi doldu. Sayfayı yeniden aç.";
            default -> null;
        };
    }

    /**
     * Süresi dolan form yeni bir Faces görünümüne aktarılamadığı için sayfa burada üretilir.
     * İstekten gelen hiçbir değer metne eklenmez; yalnız sunucunun uygulama yolu kullanılır.
     */
    static String errorPage(int status, String contextPath) {
        return """
                <!DOCTYPE html>
                <html lang="tr">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>{message} | {brand}</title>
                  <link rel="stylesheet" href="{path}/jakarta.faces.resource/app.css.xhtml?ln=css">
                </head>
                <body>
                  <header class="topbar">
                    <div class="container topbar-inner"><a class="brand" href="{path}/">{brand}</a></div>
                  </header>
                  <main id="content">
                    <div class="container page-section">
                      <h1>{message}</h1>
                      <p class="state-action"><a class="button" href="{path}/">Ana sayfaya dön</a></p>
                    </div>
                  </main>
                </body>
                </html>
                """
                .replace("{path}", contextPath)
                .replace("{message}", errorMessage(status))
                .replace("{brand}", NavigationView.BRAND_NAME);
    }

    /** Sunucunun hata ekranı yazılmadan önce hata kodu tutulur. */
    private static final class ErrorCapture extends HttpServletResponseWrapper {
        private int status;

        ErrorCapture(HttpServletResponse response) {
            super(response);
        }

        @Override
        public void sendError(int code) throws IOException {
            if (errorMessage(code) == null) {
                super.sendError(code);
            } else {
                status = code;
            }
        }

        @Override
        public void sendError(int code, String message) throws IOException {
            if (errorMessage(code) == null) {
                super.sendError(code, message);
            } else {
                status = code;
            }
        }
    }
}
