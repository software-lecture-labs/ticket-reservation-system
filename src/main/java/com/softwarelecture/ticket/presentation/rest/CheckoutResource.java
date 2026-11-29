package com.softwarelecture.ticket.presentation.rest;

import com.softwarelecture.ticket.application.service.CheckoutService;
import com.softwarelecture.ticket.presentation.rest.dto.CheckoutRequest;
import com.softwarelecture.ticket.presentation.rest.dto.CheckoutResponse;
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

/** Rezervasyon sahibinin ödemesi; kimlik istek gövdesinden değil oturumdan alınır. */
@ProtectedOperation
@Path("/checkout")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class CheckoutResource {
    private CheckoutService checkout;
    private CurrentAccount account;

    @Inject
    void inject(CheckoutService checkout, CurrentAccount account) {
        this.checkout = checkout;
        this.account = account;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response pay(@NotNull CheckoutRequest request) {
        CheckoutResponse result = new CheckoutResponse(
                checkout.checkout(account.require().id(), request.reservationId, request.idempotencyKey));
        // Yanıt bilet kodu taşıyabilir.
        return Response.ok(result).header("Cache-Control", "no-store").build();
    }
}
