package com.softwarelecture.ticket.presentation.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EventDetailViewTest {
    @Test
    void positiveNumberIsAnEventId() {
        assertEquals(12L, EventDetailView.parseId("12"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "abc", ""})
    void anythingElseIsNotAnEventId(String value) {
        assertNull(EventDetailView.parseId(value));
    }
}
