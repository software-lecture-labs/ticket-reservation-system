package com.softwarelecture.ticket.presentation.web;

import com.softwarelecture.ticket.application.dto.PaymentOverview;
import com.softwarelecture.ticket.application.dto.RefundResult;
import com.softwarelecture.ticket.application.service.PaymentOverviewService;
import com.softwarelecture.ticket.application.service.RefundService;
import com.softwarelecture.ticket.application.service.ReservationService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.RefundStatus;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.application.FacesMessage;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.util.UUID;

/**
 * İptal ve ardından gelen iade. Backend bu iki işlemi ayrı sunduğu için web sayfaları sırayı buradan
 * yürütür; kurallar ve sahiplik denetimi servislerdedir.
 */
@Named
@RequestScoped
public class CancellationFlow {
    private ReservationService reservations;
    private PaymentOverviewService overviews;
    private RefundService refunds;

    protected CancellationFlow() {
        // CDI proxy constructor.
    }

    @Inject
    public CancellationFlow(ReservationService reservations, PaymentOverviewService overviews,
                            RefundService refunds) {
        this.reservations = reservations;
        this.overviews = overviews;
        this.refunds = refunds;
    }

    /** İptal sonrasındaki güncel rezervasyon ve kullanıcıya gösterilecek sonuç. */
    record Outcome(Reservation reservation, PaymentView.Notice notice) {
    }

    /** İptal eder; ödenmiş rezervasyonda iadeyi de aynı istekte başlatır. */
    Outcome cancel(UUID owner, UUID reservationId) {
        Reservation cancelled = reservations.cancel(owner, reservationId);
        if (cancelled.getStatus() != ReservationStatus.REFUND_PENDING) {
            return new Outcome(cancelled, new PaymentView.Notice(FacesMessage.SEVERITY_INFO,
                    BookingView.cancellationMessage(cancelled.getStatus())));
        }
        PaymentView.Notice notice;
        try {
            notice = refund(owner, reservationId);
        } catch (DomainException exception) {
            // İptal kaydedildi; yalnız iade yapılamadı. Bu, iptal hatası gibi gösterilmez.
            notice = new PaymentView.Notice(FacesMessage.SEVERITY_WARN,
                    "Rezervasyon iptal edildi ancak iade başlatılamadı: " + exception.getMessage());
        }
        return new Outcome(reservations.find(owner, reservationId), notice);
    }

    /** İade bekleyen rezervasyonun iadesini ister veya yarım kalanı tamamlar. */
    PaymentView.Notice refund(UUID owner, UUID reservationId) {
        PaymentOverview overview = overviews.find(owner, reservationId);
        if (overview.paymentId() == null) {
            throw new DomainException(DomainException.Kind.CONFLICT, "İade edilecek bir ödeme bulunamadı.");
        }
        RefundResult result = refunds.refund(owner, overview.paymentId(),
                refundKey(overview.paymentId(), overview.declinedRefunds()));
        return notice(result.status());
    }

    /** Aynı ödemede kesin red sayısı değişmedikçe anahtar aynıdır; ikinci bir iade başlamaz. */
    static String refundKey(UUID paymentId, long declinedRefunds) {
        return "web-refund-" + paymentId + "-" + declinedRefunds;
    }

    static PaymentView.Notice notice(RefundStatus status) {
        return switch (status) {
            case COMPLETED -> new PaymentView.Notice(FacesMessage.SEVERITY_INFO,
                    "Rezervasyon iptal edildi, iade tamamlandı ve koltuklar serbest bırakıldı.");
            case DECLINED -> new PaymentView.Notice(FacesMessage.SEVERITY_ERROR,
                    "İade reddedildi. Rezervasyonlarım sayfasından tekrar deneyebilirsin.");
            case PENDING, UNKNOWN -> new PaymentView.Notice(FacesMessage.SEVERITY_WARN,
                    "İade sonucu henüz kesin değil; koltuklar şimdilik serbest bırakılmadı.");
            case PROVIDER_APPROVED -> new PaymentView.Notice(FacesMessage.SEVERITY_WARN,
                    "İade onaylandı ancak kayıt tamamlanamadı. Rezervasyonlarım sayfasından tamamlayabilirsin.");
        };
    }

    /** İade bekleyen kayıtta gösterilecek düğme; tekrar istek bir şeyi değiştirmeyecekse null. */
    static String retryLabel(RefundStatus status) {
        if (status == null) {
            return "İadeyi başlat";
        }
        return switch (status) {
            case DECLINED -> "İadeyi tekrar dene";
            case PROVIDER_APPROVED -> "İadeyi tamamla";
            case PENDING, UNKNOWN, COMPLETED -> null;
        };
    }
}
