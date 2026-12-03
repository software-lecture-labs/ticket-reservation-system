package com.softwarelecture.ticket.presentation.rest;

import com.softwarelecture.ticket.application.dto.RegisteredUser;
import com.softwarelecture.ticket.application.dto.ReservationPage;
import com.softwarelecture.ticket.application.service.EventService;
import com.softwarelecture.ticket.application.service.ReportService;
import com.softwarelecture.ticket.application.service.ReservationService;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.EventSeat;
import com.softwarelecture.ticket.domain.repository.ReportRepository;
import com.softwarelecture.ticket.presentation.rest.dto.ReservationPageResponse;
import com.softwarelecture.ticket.presentation.rest.dto.SeatResponse;
import com.softwarelecture.ticket.presentation.security.CurrentAccount;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Başlatıcı metotla verilen bağımlılıkların kaynaklar tarafından kullanıldığını denetler. */
class ResourceInjectionTest {
    private static <T> T unused(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    throw new AssertionError("Beklenmeyen çağrı: " + method.getName());
                }));
    }

    @Test
    void seatListShowsEachSeatFromTheService() {
        EventSeat free = EventSeat.available(7L, 1);
        EventSeat taken = EventSeat.available(7L, 2);
        taken.assignTo(UUID.randomUUID());
        SeatResource resource = new SeatResource();
        resource.inject(new ReservationService() {
            @Override
            public List<EventSeat> listSeats(Long eventId) {
                assertEquals(7L, eventId);
                return List.of(free, taken);
            }
        });

        List<SeatResponse> seats = resource.list(7L);

        assertEquals(List.of(1, 2), seats.stream().map(seat -> seat.number).toList());
        assertEquals(List.of(true, false), seats.stream().map(seat -> seat.available).toList());
    }

    @Test
    void healthReportsUpWhenTheCatalogCanBeRead() {
        HealthResource healthy = new HealthResource();
        healthy.inject(new EventService() {
            @Override
            public List<Event> listUpcoming() {
                return List.of();
            }
        });

        assertEquals(Map.of("status", "UP", "database", "UP"), healthy.health());
    }

    @Test
    void healthFailsWhenTheCatalogCannotBeRead() {
        IllegalStateException outage = new IllegalStateException("veritabanı yok");
        HealthResource broken = new HealthResource();
        broken.inject(new EventService() {
            @Override
            public List<Event> listUpcoming() {
                throw outage;
            }
        });

        assertSame(outage, assertThrows(IllegalStateException.class, broken::health));
    }

    @Test
    void eventLookupKeepsTheServiceError() {
        DomainException missing = new DomainException(DomainException.Kind.NOT_FOUND, "Etkinlik bulunamadı.");
        EventResource resource = new EventResource();
        resource.inject(new EventService() {
            @Override
            public Event find(Long id) {
                assertEquals(9L, id);
                throw missing;
            }
        });

        assertSame(missing, assertThrows(DomainException.class, () -> resource.find(9L)));
    }

    @Test
    void reportRejectsAReversedRangeBeforeQueryingData() {
        ReportResource resource = new ReportResource();
        resource.inject(new ReportService(unused(ReportRepository.class)));
        String earlier = Instant.parse("2030-01-01T00:00:00Z").toString();
        String later = Instant.parse("2030-02-01T00:00:00Z").toString();

        DomainException error = assertThrows(DomainException.class, () -> resource.generate(later, earlier));

        assertEquals(DomainException.Kind.VALIDATION, error.getKind());
    }

    @Test
    void reservationListUsesTheSignedInAccount() {
        UUID owner = UUID.randomUUID();
        List<Object> query = new ArrayList<>();
        ReservationResource resource = new ReservationResource();
        resource.inject(new ReservationService() {
            @Override
            public ReservationPage listMine(UUID userId, int page, int size) {
                query.add(userId);
                query.add(page);
                query.add(size);
                return new ReservationPage(List.of(), page, size, 0);
            }
        }, new CurrentAccount() {
            @Override
            public RegisteredUser require() {
                return new RegisteredUser(owner, "member@example.com", "USER");
            }
        });

        ReservationPageResponse response = resource.listMine(1, 20);

        assertEquals(List.of(owner, 1, 20), query);
        assertEquals(0, response.totalElements);
    }

    @Test
    void authResourceKeepsTheSessionToken() {
        AuthResource resource = authResource();
        HttpServletRequest request = sessionRequest();

        assertEquals(resource.csrf(request), resource.csrf(request));
    }

    @Test
    void authResourceRejectsAnEmptyRegistration() {
        AuthResource resource = authResource();

        DomainException error = assertThrows(DomainException.class, () -> resource.register(null));

        assertEquals(DomainException.Kind.VALIDATION, error.getKind());
    }

    private static AuthResource authResource() {
        AuthResource resource = new AuthResource();
        resource.inject(new CurrentAccount(), null, null);
        return resource;
    }

    /** Her çağrıda aynı oturumu veren istek; oturum yalnız öznitelik okuyup yazar. */
    private static HttpServletRequest sessionRequest() {
        Map<String, Object> attributes = new HashMap<>();
        HttpSession session = HttpSession.class.cast(Proxy.newProxyInstance(HttpSession.class.getClassLoader(),
                new Class<?>[]{HttpSession.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getAttribute" -> attributes.get(args[0]);
                    case "setAttribute" -> attributes.put((String) args[0], args[1]);
                    default -> throw new AssertionError(method.getName());
                }));
        return HttpServletRequest.class.cast(Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class},
                (proxy, method, args) -> {
                    assertEquals("getSession", method.getName());
                    return session;
                }));
    }
}
