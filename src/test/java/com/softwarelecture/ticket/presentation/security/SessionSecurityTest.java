package com.softwarelecture.ticket.presentation.security;

import com.softwarelecture.ticket.application.dto.RegisteredUser;
import com.softwarelecture.ticket.domain.exception.DomainException;
import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.SecurityContext;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.security.enterprise.authentication.mechanism.http.AuthenticationParameters;
import jakarta.security.enterprise.authentication.mechanism.http.HttpMessageContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.security.Principal;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionSecurityTest {
    // Only the servlet/container operations used in these contracts are supported by the doubles.
    private static <T> T stub(Class<T> type, InvocationHandler calls) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, calls));
    }

    private static HttpSession session() {
        Map<String, Object> attributes = new HashMap<>();
        return stub(HttpSession.class, (proxy, method, args) -> switch (method.getName()) {
            case "getAttribute" -> attributes.get(args[0]);
            case "setAttribute" -> attributes.put((String) args[0], args[1]);
            default -> throw new AssertionError(method);
        });
    }

    private static HttpServletRequest request(HttpSession session, String token) {
        return stub(HttpServletRequest.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getSession" -> {
                    assertEquals(false, args[0]);
                    return session;
                }
                case "getHeader" -> {
                    assertEquals("X-CSRF-Token", args[0]);
                    return token;
                }
                default -> throw new AssertionError(method);
            }
        });
    }

    @Test
    void csrfTokenIsStableWithinASession() {
        HttpSession session = session();

        assertEquals(SessionCsrf.token(session), SessionCsrf.token(session));
    }

    @Test
    void matchingCsrfTokenIsAccepted() {
        HttpSession session = session();

        assertTrue(SessionCsrf.accepts(request(session, SessionCsrf.token(session))));
    }

    @Test
    void missingCsrfTokenIsRejected() {
        HttpSession session = session();
        SessionCsrf.token(session);

        assertFalse(SessionCsrf.accepts(request(session, null)));
    }

    @Test
    void csrfTokenWithoutASessionIsRejected() {
        String token = SessionCsrf.token(session());

        assertFalse(SessionCsrf.accepts(request(null, token)));
    }

    @Test
    void csrfTokenIsRejectedInASessionThatHasNoTokenYet() {
        String token = SessionCsrf.token(session());

        assertFalse(SessionCsrf.accepts(request(session(), token)));
    }

    @Test
    void csrfTokenIsRejectedInASessionWithItsOwnToken() {
        String token = SessionCsrf.token(session());
        HttpSession other = session();

        assertNotEquals(token, SessionCsrf.token(other));
        assertFalse(SessionCsrf.accepts(request(other, token)));
    }

    @Test
    void alteredCsrfTokenIsRejected() {
        HttpSession session = session();
        String token = SessionCsrf.token(session);

        assertFalse(SessionCsrf.accepts(request(session, token + "x")));
    }

    @Test
    void explicitAuthenticationWithAVerifiedIdentitySucceeds() {
        RegisteredUser user = member("USER");

        assertEquals(AuthenticationStatus.SUCCESS,
                new SessionAuthentication().validateRequest(null, null, context(true, verified(user), user)));
    }

    @Test
    void ordinaryRequestDoesNotRegisterEvenAVerifiedIdentity() {
        RegisteredUser user = member("USER");

        assertEquals(AuthenticationStatus.NOT_DONE,
                new SessionAuthentication().validateRequest(null, null, context(false, verified(user), user)));
    }

    @Test
    void explicitAuthenticationWithoutAVerifiedIdentityDoesNothing() {
        RegisteredUser user = member("USER");

        assertEquals(AuthenticationStatus.NOT_DONE, new SessionAuthentication().validateRequest(null, null,
                context(true, AuthenticationParameters.withParams(), user)));
    }

    private static RegisteredUser member(String role) {
        return new RegisteredUser(UUID.randomUUID(), "member@example.com", role);
    }

    private static AuthenticationParameters verified(RegisteredUser user) {
        return AuthenticationParameters.withParams().credential(new SessionAuthentication.VerifiedIdentity(user));
    }

    private static HttpMessageContext context(boolean explicit, AuthenticationParameters params, RegisteredUser user) {
        return stub(HttpMessageContext.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "isAuthenticationRequest" -> { return explicit; }
                case "getAuthParameters" -> { return params; }
                case "doNothing" -> { return AuthenticationStatus.NOT_DONE; }
                case "notifyContainerAboutLogin" -> {
                    assertEquals(user.id().toString(), args[0]);
                    assertEquals(Set.of(user.role()), args[1]);
                    return AuthenticationStatus.SUCCESS;
                }
                default -> throw new AssertionError(method);
            }
        });
    }

    private static void setContext(Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static CurrentAccount account(HttpSession session, Principal principal, String containerRole) {
        CurrentAccount account = new CurrentAccount();
        account.inject(request(session, null), stub(SecurityContext.class, (proxy, method, args) -> switch (method.getName()) {
            case "getCallerPrincipal" -> principal;
            case "isCallerInRole" -> args[0].equals(containerRole);
            default -> throw new AssertionError(method);
        }));
        return account;
    }

    @Test
    void requestWithoutASessionIsUnauthenticated() {
        UUID id = UUID.randomUUID();

        assertDenied(DomainException.Kind.UNAUTHENTICATED, account(null, id::toString, "USER")::require);
    }

    @Test
    void sessionWithoutAUserIsUnauthenticated() {
        UUID id = UUID.randomUUID();

        assertDenied(DomainException.Kind.UNAUTHENTICATED, account(session(), id::toString, "USER")::require);
    }

    @Test
    void sessionUserWithoutAnIdIsUnauthenticated() {
        UUID id = UUID.randomUUID();
        HttpSession session = session();
        session.setAttribute(CurrentAccount.SESSION_KEY, new RegisteredUser(null, "member@example.com", "USER"));

        assertDenied(DomainException.Kind.UNAUTHENTICATED, account(session, id::toString, "USER")::require);
    }

    @Test
    void missingContainerPrincipalIsUnauthenticated() {
        HttpSession session = signedIn(UUID.randomUUID(), "USER");

        assertDenied(DomainException.Kind.UNAUTHENTICATED, account(session, null, "USER")::require);
    }

    @Test
    void principalThatIsNotAUserIdIsUnauthenticated() {
        HttpSession session = signedIn(UUID.randomUUID(), "USER");

        assertDenied(DomainException.Kind.UNAUTHENTICATED, account(session, () -> "unknown", "USER")::require);
    }

    @Test
    void principalOfAnotherUserIsUnauthenticated() {
        HttpSession session = signedIn(UUID.randomUUID(), "USER");

        assertDenied(DomainException.Kind.UNAUTHENTICATED,
                account(session, UUID.randomUUID()::toString, "USER")::require);
    }

    @Test
    void containerRoleThatDiffersFromTheSessionRoleIsForbidden() {
        UUID id = UUID.randomUUID();
        HttpSession session = signedIn(id, "USER");

        assertDenied(DomainException.Kind.FORBIDDEN, account(session, id::toString, "ADMIN")::require);
    }

    @Test
    void unknownRoleIsForbidden() {
        UUID id = UUID.randomUUID();
        HttpSession session = signedIn(id, "OTHER");

        assertDenied(DomainException.Kind.FORBIDDEN, account(session, id::toString, "OTHER")::require);
    }

    /** Oturuma verilen kimlik ve rolle girmiş bir kullanıcı yazar. */
    private static HttpSession signedIn(UUID id, String role) {
        HttpSession session = session();
        session.setAttribute(CurrentAccount.SESSION_KEY, new RegisteredUser(id, "member@example.com", role));
        return session;
    }

    private static void assertDenied(DomainException.Kind kind, Runnable operation) {
        assertEquals(kind, assertThrows(DomainException.class, operation::run).getKind());
    }

    @ProtectedOperation
    private static class Operations {
        public void read() { }

        @ProtectedOperation(adminOnly = true)
        public void manage() { }
    }

    private static void authorize(CurrentAccount account, HttpServletRequest request, String operation, String verb)
            throws ReflectiveOperationException {
        AuthorizationFilter filter = new AuthorizationFilter();
        filter.inject(account);
        // @Context alanlarını sunucu doldurur; testte yansımayla verilir.
        setContext(filter, "request", request);
        setContext(filter, "resource", stub(ResourceInfo.class, (proxy, method, args) -> switch (method.getName()) {
            case "getResourceClass" -> Operations.class;
            case "getResourceMethod" -> Operations.class.getMethod(operation);
            default -> throw new AssertionError(method);
        }));
        filter.filter(stub(ContainerRequestContext.class, (proxy, method, args) -> {
            assertEquals("getMethod", method.getName());
            return verb;
        }));
    }

    @Test
    void userCanReadAProtectedOperation() {
        UUID id = UUID.randomUUID();
        HttpSession session = signedIn(id, "USER");
        CurrentAccount user = account(session, id::toString, "USER");

        assertDoesNotThrow(() -> authorize(user, request(session, null), "read", "GET"));
    }

    @Test
    void userIsForbiddenFromManagementBeforeTheCsrfCheck() {
        UUID id = UUID.randomUUID();
        HttpSession session = signedIn(id, "USER");
        CurrentAccount user = account(session, id::toString, "USER");

        assertEquals(DomainException.Kind.FORBIDDEN, assertThrows(DomainException.class,
                () -> authorize(user, request(session, null), "manage", "POST")).getKind());
    }

    @Test
    void adminRoleInTheSessionAloneDoesNotGrantAdminAccess() {
        UUID id = UUID.randomUUID();
        HttpSession session = signedIn(id, "ADMIN");
        CurrentAccount user = account(session, id::toString, "USER");

        assertDenied(DomainException.Kind.FORBIDDEN, user::requireAdmin);
    }

    @Test
    void adminManagementWithoutACsrfTokenIsRejected() {
        UUID id = UUID.randomUUID();
        HttpSession session = signedIn(id, "ADMIN");
        CurrentAccount admin = account(session, id::toString, "ADMIN");
        SessionCsrf.token(session);

        assertEquals(DomainException.Kind.CSRF, assertThrows(DomainException.class,
                () -> authorize(admin, request(session, null), "manage", "POST")).getKind());
    }

    @Test
    void adminManagementWithAnotherSessionsCsrfTokenIsRejected() {
        UUID id = UUID.randomUUID();
        HttpSession session = signedIn(id, "ADMIN");
        CurrentAccount admin = account(session, id::toString, "ADMIN");
        SessionCsrf.token(session);
        String foreign = SessionCsrf.token(session());

        assertEquals(DomainException.Kind.CSRF, assertThrows(DomainException.class,
                () -> authorize(admin, request(session, foreign), "manage", "POST")).getKind());
    }

    @Test
    void adminWithAValidCsrfTokenCanManage() {
        UUID id = UUID.randomUUID();
        HttpSession session = signedIn(id, "ADMIN");
        CurrentAccount admin = account(session, id::toString, "ADMIN");
        String token = SessionCsrf.token(session);

        assertDoesNotThrow(() -> authorize(admin, request(session, token), "manage", "POST"));
    }

    @Test
    void disablesCachingBeforeDelegatingEvenWhenTheResourceFails() {
        Map<String, String> headers = new HashMap<>();
        HttpServletResponse response = stub(HttpServletResponse.class, (proxy, method, args) -> {
            assertEquals("setHeader", method.getName());
            headers.put((String) args[0], (String) args[1]);
            return null;
        });
        assertThrows(IllegalStateException.class, () -> new AuthCacheFilter().doFilter(null, response, (req, res) -> {
            assertEquals("no-store", headers.get("Cache-Control"));
            throw new IllegalStateException("downstream failure");
        }));
    }
}
