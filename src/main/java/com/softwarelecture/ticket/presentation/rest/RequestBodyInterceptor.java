package com.softwarelecture.ticket.presentation.rest;

import com.softwarelecture.ticket.domain.exception.DomainException;
import jakarta.json.JsonException;
import jakarta.json.bind.JsonbException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.ext.Provider;
import jakarta.ws.rs.ext.ReaderInterceptor;
import jakarta.ws.rs.ext.ReaderInterceptorContext;
import java.io.IOException;

/**
 * Okunamayan istek gövdesi istemci hatasıdır. Yalnız istek okunurken çalışır; yanıt yazılırken oluşan
 * hatalar sunucu hatası olarak kalır. İstek DTO'sunun kurucusundan gelen doğrulama mesajı korunur.
 */
@Provider
public class RequestBodyInterceptor implements ReaderInterceptor {
    @Override
    public Object aroundReadFrom(ReaderInterceptorContext context) throws IOException {
        try {
            return context.proceed();
        } catch (ProcessingException | JsonbException | JsonException exception) {
            throw clientError(exception);
        }
    }

    private static DomainException clientError(RuntimeException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof DomainException domain) {
                return domain;
            }
        }
        return new DomainException(DomainException.Kind.VALIDATION,
                "İstek gövdesi geçerli bir JSON nesnesi olmalı.");
    }
}
