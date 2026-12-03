
package com.softwarelecture.ticket.infrastructure.persistence;

import com.softwarelecture.ticket.domain.model.Category;
import com.softwarelecture.ticket.domain.model.Event;
import com.softwarelecture.ticket.domain.model.Payment;
import com.softwarelecture.ticket.domain.model.Refund;
import com.softwarelecture.ticket.domain.model.Reservation;
import com.softwarelecture.ticket.domain.model.ReservationStatus;
import com.softwarelecture.ticket.domain.model.Venue;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.SharedCacheMode;
import jakarta.persistence.ValidationMode;
import jakarta.persistence.spi.ClassTransformer;
import jakarta.persistence.spi.PersistenceUnitInfo;
import jakarta.persistence.spi.PersistenceUnitTransactionType;
import javax.sql.DataSource;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.net.URL;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import org.eclipse.persistence.jpa.PersistenceProvider;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JpaReportRepositoryTest {

    private static final Instant FROM =
            Instant.parse("2030-01-01T00:00:00Z");

    private static final Instant TO =
            Instant.parse("2030-02-01T00:00:00Z");

    private static final Instant INSIDE =
            Instant.parse("2030-01-15T12:00:00Z");

    private static final UUID USER_ID = new UUID(0L, 1L);

    private static EntityManagerFactory factory;

    private EntityManager entityManager;
    private JpaReportRepository repository;

    @BeforeAll
    static void startProvider() {
        factory = new PersistenceProvider()
                .createContainerEntityManagerFactory(
                        new TestUnit(), Map.of(
                                "jakarta.persistence.jdbc.driver",
                                "org.h2.Driver",
                                "jakarta.persistence.jdbc.url",
                                "jdbc:h2:mem:reporttest;DB_CLOSE_DELAY=-1;MODE=LEGACY",
                                "jakarta.persistence.jdbc.user", "sa",
                                "jakarta.persistence.jdbc.password", "",
                                "eclipselink.target-database",
                                "org.eclipse.persistence.platform.database.H2Platform",
                                "eclipselink.ddl-generation", "create-tables",
                                "eclipselink.ddl-generation.output-mode", "database"));

        fixUuidColumns();
    }

    private static void fixUuidColumns() {
        try (EntityManager manager = factory.createEntityManager()) {
            manager.getTransaction().begin();

            List<String> statements = List.of(
                    "ALTER TABLE reservations ALTER COLUMN id BINARY(16)",
                    "ALTER TABLE reservations ALTER COLUMN user_id BINARY(16)",
                    "ALTER TABLE reservation_seats ALTER COLUMN reservation_id BINARY(16)",
                    "ALTER TABLE payments ALTER COLUMN id BINARY(16)",
                    "ALTER TABLE payments ALTER COLUMN reservation_id BINARY(16)",
                    "ALTER TABLE payments ALTER COLUMN owner_id BINARY(16)",
                    "ALTER TABLE refunds ALTER COLUMN id BINARY(16)",
                    "ALTER TABLE refunds ALTER COLUMN payment_id BINARY(16)",
                    "ALTER TABLE refunds ALTER COLUMN requested_by_user_id BINARY(16)");

            for (String statement : statements) {
                manager.createNativeQuery(statement).executeUpdate();
            }

            manager.getTransaction().commit();
        }
    }

    @AfterAll
    static void stopProvider() {
        factory.close();
    }

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        entityManager = factory.createEntityManager();
        repository = new JpaReportRepository();

        Field field = JpaReportRepository.class
                .getDeclaredField("entityManager");

        field.setAccessible(true);
        field.set(repository, entityManager);

        entityManager.getTransaction().begin();
    }

    @AfterEach
    void cleanUp() {
        if (entityManager.getTransaction().isActive()) {
            entityManager.getTransaction().rollback();
        }
        entityManager.close();
    }

    @Test
    void findsEventsWithinHalfOpenDateRange() {
        persist(event("Before", FROM.minusSeconds(1)));
        persist(event("Start", FROM));
        persist(event("Inside", INSIDE));
        persist(event("End", TO));

        Event inactive = event("Inactive", INSIDE.plusSeconds(1));
        inactive.deactivate();
        persist(inactive);

        flushAndClear();

        List<String> titles = repository.findEvents(FROM, TO)
                .stream()
                .map(Event::getTitle)
                .toList();

        assertEquals(List.of("Start", "Inside", "Inactive"), titles);
    }

    @Test
    void countsReservationsWithinDateRange() {
        persistReservationsAroundTheRange();

        assertEquals(2L, repository.countReservations(FROM, TO));
    }

    @Test
    void countsReservationsOfAStatusWithinDateRange() {
        persistReservationsAroundTheRange();

        assertEquals(2L, repository.countReservationsByStatus(FROM, TO, ReservationStatus.ACTIVE));
    }

    @Test
    void statusWithoutReservationsCountsZero() {
        persistReservationsAroundTheRange();

        assertEquals(0L, repository.countReservationsByStatus(FROM, TO, ReservationStatus.CANCELLED));
    }

    /** Aralıktan önce, başında, içinde ve bitişinde birer etkin rezervasyon; yalnız ortadaki ikisi sayılır. */
    private void persistReservationsAroundTheRange() {
        persist(reservation(FROM.minusSeconds(1)));
        persist(reservation(FROM));
        persist(reservation(INSIDE));
        persist(reservation(TO));
        flushAndClear();
    }

    @Test
    void sumsOnlyApprovedPaymentsWithinDateRange() {
        Payment first = payment("first", "100.50", FROM);
        first.approve("charge-first", FROM);
        persist(first);

        Payment second = payment("second", "250.25", INSIDE);
        second.approve("charge-second", INSIDE);
        persist(second);

        Payment declined = payment("declined", "500.00", INSIDE);
        declined.decline(INSIDE);
        persist(declined);

        persist(payment("pending", "600.00", INSIDE));

        Payment outside = payment("outside", "700.00", TO);
        outside.approve("charge-outside", TO);
        persist(outside);

        flushAndClear();

        assertAmount("350.75",
                repository.sumCollectedPayments(FROM, TO));
    }

    @Test
    void usesPaymentUpdateTimeInsteadOfCreationTime() {
        Payment payment = payment(
                "late-payment", "125.50", FROM.minusSeconds(60));

        payment.approve("late-charge", FROM);
        persist(payment);

        flushAndClear();

        assertAmount("125.50",
                repository.sumCollectedPayments(FROM, TO));
    }

    @Test
    void sumsOnlyCompletedRefundsWithinDateRange() {
        persist(refund("completed", "100.25", INSIDE, true));
        persist(refund("pending", "200.00", INSIDE, false));
        persist(refund("outside", "300.00", TO, true));

        flushAndClear();

        assertAmount("100.25",
                repository.sumCompletedRefunds(FROM, TO));
    }

    @Test
    void emptyDatabaseHasNoEvents() {
        assertTrue(repository.findEvents(FROM, TO).isEmpty());
    }

    @Test
    void emptyDatabaseCountsNoReservations() {
        assertEquals(0L, repository.countReservations(FROM, TO));
    }

    @Test
    void emptyDatabaseCountsNoReservationsOfAStatus() {
        assertEquals(0L, repository.countReservationsByStatus(FROM, TO, ReservationStatus.REFUNDED));
    }

    @Test
    void emptyDatabaseCollectedNothing() {
        assertAmount("0", repository.sumCollectedPayments(FROM, TO));
    }

    @Test
    void emptyDatabaseRefundedNothing() {
        assertAmount("0", repository.sumCompletedRefunds(FROM, TO));
    }

    private static Event event(String title, Instant startsAt) {
        return Event.create(
                title, "Test Sahnesi", startsAt, 100, BigDecimal.TEN);
    }

    private static Reservation reservation(Instant createdAt) {
        return Reservation.create(
                USER_ID, 1L, "Ada", "ada@example.com",
                1, BigDecimal.TEN, createdAt);
    }

    private static Payment payment(
            String key, String amount, Instant createdAt) {

        return Payment.create(
                UUID.randomUUID(), USER_ID, key,
                new BigDecimal(amount), createdAt);
    }

    private Refund refund(
            String key, String amount, Instant date, boolean completed) {

        Payment payment = payment("payment-" + key, amount, date);
        payment.approve("charge-" + key, date);
        persist(payment);

        Refund refund = Refund.request(payment, USER_ID, key, date);

        if (completed) {
            refund.approveByProvider("refund-" + key, date);
            refund.complete(date);
        }

        return refund;
    }

    private void persist(Object entity) {
        entityManager.persist(entity);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }

    private static final class TestUnit implements PersistenceUnitInfo {

        @Override
        public String getPersistenceUnitName() {
            return "reportTestPU";
        }

        @Override
        public String getPersistenceProviderClassName() {
            return PersistenceProvider.class.getName();
        }

        @Override
        public String getScopeAnnotationName() {
            return null;
        }

        @Override
        public List<String> getQualifierAnnotationNames() {
            return List.of();
        }

        @Override
        public PersistenceUnitTransactionType getTransactionType() {
            return PersistenceUnitTransactionType.RESOURCE_LOCAL;
        }

        @Override
        public DataSource getJtaDataSource() {
            return null;
        }

        @Override
        public DataSource getNonJtaDataSource() {
            return null;
        }

        @Override
        public List<String> getMappingFileNames() {
            return List.of();
        }

        @Override
        public List<URL> getJarFileUrls() {
            return List.of();
        }

        @Override
        public URL getPersistenceUnitRootUrl() {
            return Event.class.getProtectionDomain()
                    .getCodeSource().getLocation();
        }

        @Override
        public List<String> getManagedClassNames() {
            return List.of(
                    Event.class.getName(),
                    Venue.class.getName(),
                    Category.class.getName(),
                    Reservation.class.getName(),
                    Payment.class.getName(),
                    Refund.class.getName());
        }

        @Override
        public boolean excludeUnlistedClasses() {
            return true;
        }

        @Override
        public SharedCacheMode getSharedCacheMode() {
            return SharedCacheMode.NONE;
        }

        @Override
        public ValidationMode getValidationMode() {
            return ValidationMode.NONE;
        }

        @Override
        public Properties getProperties() {
            return new Properties();
        }

        @Override
        public String getPersistenceXMLSchemaVersion() {
            return "3.2";
        }

        @Override
        public ClassLoader getClassLoader() {
            return Thread.currentThread().getContextClassLoader();
        }

        @Override
        public void addTransformer(ClassTransformer transformer) {
            // Test ortaminda sinif donusumu kullanilmaz.
        }

        @Override
        public ClassLoader getNewTempClassLoader() {
            return getClassLoader();
        }
    }
}
