
package com.softwarelecture.ticket.presentation.rest;

import com.softwarelecture.ticket.application.service.ReportService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.presentation.security.ProtectedOperation;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Instant;
import java.time.format.DateTimeParseException;

@Path("/reports")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class ReportResource {

    private ReportService reports;

    @Inject
    void inject(ReportService reports) {
        this.reports = reports;
    }

    @GET
    @ProtectedOperation(adminOnly = true)
    public Response generate(
            @QueryParam("from") String from,
            @QueryParam("to") String to) {

        return Response.ok(
                reports.generate(
                        instant(from, "from"),
                        instant(to, "to")))
                .header("Cache-Control", "no-store")
                .build();
    }

    private static Instant instant(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new DomainException(
                    DomainException.Kind.VALIDATION,
                    "'" + field + "' tarih bilgisi zorunludur.");
        }

        try {
            return Instant.parse(value.trim());
        } catch (DateTimeParseException exception) {
            throw new DomainException(
                    DomainException.Kind.VALIDATION,
                    "'" + field + "' ISO-8601 UTC biçiminde olmalı.");
        }
    }
}
