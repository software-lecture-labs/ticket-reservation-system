package com.softwarelecture.ticket.application.service;

import com.softwarelecture.ticket.application.dto.RegisteredUser;
import com.softwarelecture.ticket.domain.exception.DomainException;
import com.softwarelecture.ticket.domain.model.User;
import com.softwarelecture.ticket.domain.repository.UserRepository;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IdentityServiceTest {
    private static final String PASSWORD = "örnek kayıt parolası";
    private final Map<String, User> stored = new HashMap<>();
    private final IdentityService service = new IdentityService(new UserRepository() {
        @Override
        public Optional<User> findByEmail(String email) {
            return Optional.ofNullable(stored.get(email));
        }

        @Override
        public boolean insertIfEmailAvailable(User user) {
            return stored.putIfAbsent(user.getEmail(), user) == null;
        }
    });

    @Test
    void registrationNormalizesTheEmail() {
        assertEquals("ada@example.com", service.register("  ADA@Example.com  ", PASSWORD).email());
    }

    @Test
    void registrationStoresTheReturnedUser() {
        RegisteredUser user = service.register("ada@example.com", PASSWORD);

        assertEquals(stored.get(user.email()).getId(), user.id());
    }

    @Test
    void newUserGetsTheUserRole() {
        assertEquals("USER", service.register("ada@example.com", PASSWORD).role());
    }

    @Test
    void differentUsersGetDifferentIds() {
        RegisteredUser first = service.register("ada@example.com", PASSWORD);
        RegisteredUser second = service.register("other@example.com", PASSWORD);

        assertNotEquals(first.id(), second.id());
    }

    @Test
    void storedHashDoesNotContainThePassword() {
        service.register("ada@example.com", PASSWORD);

        assertFalse(stored.get("ada@example.com").getPasswordHash().contains(PASSWORD));
    }

    @Test
    void storedHashUsesPbkdf2With600000Iterations() {
        String[] parts = hashParts("ada@example.com");

        assertEquals("PBKDF2WithHmacSHA256", parts[0]);
        assertEquals(600_000, Integer.parseInt(parts[1]));
    }

    @Test
    void saltIs16Bytes() {
        assertEquals(16, Base64.getDecoder().decode(hashParts("ada@example.com")[2]).length);
    }

    @Test
    void samePasswordGetsADifferentSaltForEachUser() {
        assertNotEquals(hashParts("ada@example.com")[2], hashParts("other@example.com")[2]);
    }

    @Test
    void storedHashMatchesAnIndependentPbkdf2Calculation() throws Exception {
        String[] parts = hashParts("ada@example.com");
        byte[] salt = Base64.getDecoder().decode(parts[2]);
        PBEKeySpec spec = new PBEKeySpec(PASSWORD.toCharArray(), salt, Integer.parseInt(parts[1]), 256);
        try {
            assertArrayEquals(Base64.getDecoder().decode(parts[3]),
                    SecretKeyFactory.getInstance(parts[0]).generateSecret(spec).getEncoded());
        } finally {
            spec.clearPassword();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ada@example.com", " ADA@EXAMPLE.COM "})
    void rejectsDuplicate(String duplicate) {
        service.register("ada@example.com", PASSWORD);
        assertEquals(DomainException.Kind.CONFLICT,
                assertThrows(DomainException.class, () -> service.register(duplicate, PASSWORD)).getKind());
        assertEquals(1, stored.size());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"invalid", "a@@example.com", "a..b@example.com", "a@.com"})
    void rejectsInvalidEmail(String email) {
        assertEquals(DomainException.Kind.VALIDATION,
                assertThrows(DomainException.class, () -> service.register(email, PASSWORD)).getKind());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short", "                 "})
    void rejectsInvalidPassword(String password) {
        assertEquals(DomainException.Kind.VALIDATION,
                assertThrows(DomainException.class, () -> service.register("ada@example.com", password)).getKind());
    }

    @ParameterizedTest
    @ValueSource(chars = {Character.MIN_HIGH_SURROGATE, Character.MIN_LOW_SURROGATE})
    void rejectsUnpairedSurrogatesBeforeStoringUser(char surrogate) {
        assertEquals(DomainException.Kind.VALIDATION, assertThrows(DomainException.class,
                () -> service.register("ada@example.com", PASSWORD + surrogate)).getKind());
        assertEquals(0, stored.size());
    }

    @Test
    void acceptsSupplementaryCharactersAtPasswordLengthLimit() {
        RegisteredUser user = service.register("ada@example.com", "🎟".repeat(128));
        assertEquals(user.id(), stored.get(user.email()).getId());
    }

    @Test
    void authenticatesWithANormalizedEmail() {
        RegisteredUser user = service.register("ada@example.com", PASSWORD);

        assertEquals(Optional.of(user), service.authenticate(" ADA@EXAMPLE.COM ", PASSWORD));
    }

    @Test
    void wrongPasswordGivesNoUser() {
        RegisteredUser user = service.register("ada@example.com", PASSWORD);

        assertEquals(Optional.empty(), service.authenticate(user.email(), PASSWORD + "x"));
    }

    @Test
    void unknownEmailGivesNoUserAndCreatesNone() {
        service.register("ada@example.com", PASSWORD);

        assertEquals(Optional.empty(), service.authenticate("missing@example.com", PASSWORD));
        assertEquals(1, stored.size());
    }

    @Test
    void authenticationRequiresAnEmail() {
        assertThrows(DomainException.class, () -> service.authenticate(null, PASSWORD));
    }

    @Test
    void authenticationRequiresAPassword() {
        assertThrows(DomainException.class, () -> service.authenticate("ada@example.com", null));
    }

    @Test
    void authenticationRejectsAnUnpairedSurrogate() {
        String password = PASSWORD + Character.MIN_LOW_SURROGATE;

        assertThrows(DomainException.class, () -> service.authenticate("ada@example.com", password));
    }

    @Test
    void rejectsOverlongPassword() {
        assertThrows(DomainException.class, () -> service.register("ada@example.com", "x".repeat(129)));
    }

    /** Belirtilen adresle kayıt açar ve saklanan özetin "algoritma:tekrar:tuz:özet" parçalarını döndürür. */
    private String[] hashParts(String email) {
        service.register(email, PASSWORD);
        return stored.get(email).getPasswordHash().split(":");
    }
}
