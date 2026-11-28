package com.softwarelecture.ticket.presentation.rest;

import com.softwarelecture.ticket.domain.exception.DomainException;
import jakarta.json.bind.JsonbException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.ext.ReaderInterceptorContext;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RequestBodyInterceptorTest {
    private final RequestBodyInterceptor interceptor = new RequestBodyInterceptor();

    @Test
    void passesAReadableBodyThrough() throws Exception {
        Object body = new Object();

        assertSame(body, interceptor.aroundReadFrom(context(() -> body)));
    }

    @Test
    void keepsTheValidationMessageRaisedWhileBuildingTheRequest() {
        DomainException invalid = new DomainException(DomainException.Kind.VALIDATION, "Geçerli bir anahtar gerekli.");
        ProcessingException wrapped = new ProcessingException(new JsonbException("creator failed", invalid));

        assertSame(invalid, assertThrows(DomainException.class, () -> interceptor.aroundReadFrom(context(() -> {
            throw wrapped;
        }))));
    }

    @Test
    void reportsUnreadableJsonAsAValidationError() {
        DomainException error = assertThrows(DomainException.class,
                () -> interceptor.aroundReadFrom(context(() -> {
                    throw new ProcessingException(new JsonbException("unexpected token"));
                })));

        assertEquals(DomainException.Kind.VALIDATION, error.getKind());
    }

    @Test
    void doesNotHideUnrelatedServerFailures() {
        IllegalStateException failure = new IllegalStateException("server bug");

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> interceptor.aroundReadFrom(context(() -> {
                    throw failure;
                }))));
    }

    private interface Body {
        Object read();
    }

    private static ReaderInterceptorContext context(Body body) {
        return (ReaderInterceptorContext) Proxy.newProxyInstance(ReaderInterceptorContext.class.getClassLoader(),
                new Class<?>[] {ReaderInterceptorContext.class}, (proxy, method, arguments) -> {
                    assertEquals("proceed", method.getName());
                    return body.read();
                });
    }
}
