package com.softwarelecture.ticket.presentation.rest;

import com.softwarelecture.ticket.application.service.RefundService;
import com.softwarelecture.ticket.presentation.rest.dto.RefundRequest;
import com.softwarelecture.ticket.presentation.rest.dto.RefundResponse;
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import com.softwarelecture.ticket.presentation.security.ProtectedOperation;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** Ödeme sahibinin iade isteği. Telafi iadesi sistem içidir; istemciye açık bir ucu yoktur. */
@ProtectedOperation
@Path("/refunds")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class RefundResource {
    private RefundService refunds;
    private CurrentAccount account;

    @Inject
    void inject(RefundService refunds, CurrentAccount account) {
        this.refunds = refunds;
        this.account = account;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response refund(@NotNull RefundRequest request) {
        RefundResponse result = new RefundResponse(
                refunds.refund(account.require().id(), request.paymentId, request.idempotencyKey));
        return Response.ok(result).header("Cache-Control", "no-store").build();
    }
}
