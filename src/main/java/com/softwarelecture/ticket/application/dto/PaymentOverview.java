package com.softwarelecture.ticket.application.dto;

import com.softwarelecture.ticket.application.dto.CheckoutResult.TicketInfo;
import com.softwarelecture.ticket.domain.model.PaymentStatus;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import java.util.UUID;

/**
 * Bir rezervasyonun güncel ödeme görünümü. Hiç ödeme girişimi yoksa {@code paymentId} ve {@code payment}
 * boştur. {@code ticket} yalnız geçerli bilet varken, {@code refund} yalnız iade girişimi varken doludur.
 * Red sayıları, yeni bir işlem niyeti için yeni idempotency anahtarı üretmekte kullanılır.
 */
public record PaymentOverview(UUID paymentId, PaymentStatus payment, TicketInfo ticket, RefundStatus refund,
                              long declinedPayments, long declinedRefunds) {
}
