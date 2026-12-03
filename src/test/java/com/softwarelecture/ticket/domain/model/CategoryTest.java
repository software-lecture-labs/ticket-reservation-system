package com.softwarelecture.ticket.domain.model;

import com.softwarelecture.ticket.domain.exception.DomainException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CategoryTest {
    @Test
    void createTrimsName() {
        assertEquals("Konser", Category.create("  Konser ").getName());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = " ")
    void rejectsBlankOrNullName(String name) {
        assertThrows(DomainException.class, () -> Category.create(name));
    }

    @Test
    void rejectsTooLongName() {
        String name = "a".repeat(101);

        assertThrows(DomainException.class, () -> Category.create(name));
    }
}
