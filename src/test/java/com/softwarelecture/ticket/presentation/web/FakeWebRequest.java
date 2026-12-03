package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.RegisteredUser;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import com.softwarelecture.ticket.presentation.security.SessionCsrf;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Görünüm sınamaları için istek, oturum ve hesap: yalnız okunan parametreler ve oturum öznitelikleri vardır. */
final class FakeWebRequest {
    final UUID owner = UUID.randomUUID();
    final Map<String, String[]> parameters = new HashMap<>();
    final Map<String, Object> attributes = new HashMap<>();
    String method = "GET";
    private final HttpSession session = proxy(HttpSession.class, (target, called, args) -> switch (called.getName()) {
        case "getAttribute" -> attributes.get((String) args[0]);
        case "setAttribute" -> attributes.put((String) args[0], args[1]);
        default -> defaultValue(called.getReturnType());
    });
    private final HttpServletRequest request = proxy(HttpServletRequest.class,
            (target, called, args) -> switch (called.getName()) {
                case "getParameter" -> firstValue((String) args[0]);
                case "getParameterValues" -> parameters.get((String) args[0]);
                case "getMethod" -> method;
                case "getSession" -> session;
                default -> defaultValue(called.getReturnType());
            });

    HttpServletRequest request() {
        return request;
    }

    CurrentAccount account() {
        return account("USER");
    }

    CurrentAccount account(String role) {
        RegisteredUser user = new RegisteredUser(owner, "kisi@example.com", role);
        return new CurrentAccount() {
            @Override
            public RegisteredUser require() {
                return user;
            }
        };
    }

    /** Oturumu olmayan ziyaretçi: her erişim "kimlik doğrulanamadı" ile reddedilir. */
    static CurrentAccount visitor() {
        return new CurrentAccount() {
            @Override
            public RegisteredUser require() {
                throw new DomainException(DomainException.Kind.UNAUTHENTICATED, "Kimlik doğrulanamadı.");
            }
        };
    }

    FakeWebRequest param(String name, String value) {
        parameters.put(name, new String[] {value});
        return this;
    }

    FakeWebRequest seats(String... values) {
        parameters.put("seat", values);
        return this;
    }

    /** Oturumdaki form belirtecini gönderilen parametre olarak da ekler. */
    FakeWebRequest withValidToken() {
        return param("csrfToken", SessionCsrf.token(session));
    }

    String token() {
        return SessionCsrf.token(session);
    }

    private String firstValue(String name) {
        String[] values = parameters.get(name);
        return values == null ? null : values[0];
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class || type == long.class) {
            return 0;
        }
        return null;
    }
}
