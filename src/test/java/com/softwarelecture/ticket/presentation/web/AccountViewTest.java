package com.softwarelecture.ticket.presentation.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AccountViewTest {
    @Test
    void signInReturnsToTheSelectedEventTicketPage() {
        assertEquals("/bilet?faces-redirect=true&event=7", AccountView.targetAfterSignIn("7"));
    }

    @Test
    void signInNeverFollowsAnArbitraryAddress() {
        assertEquals("/index?faces-redirect=true", AccountView.targetAfterSignIn("https://example.com"));
        assertEquals("/index?faces-redirect=true", AccountView.targetAfterSignIn("7&next=x"));
        assertEquals("/index?faces-redirect=true", AccountView.targetAfterSignIn(null));
        assertEquals("/giris?faces-redirect=true", AccountView.withEvent("/giris", "-1"));
    }

    @Test
    void onlyPositiveNumbersAreEventIds() {
        assertEquals(12L, EventDetailView.parseId("12"));
        assertNull(EventDetailView.parseId("0"));
        assertNull(EventDetailView.parseId("abc"));
        assertNull(EventDetailView.parseId(""));
    }
}
