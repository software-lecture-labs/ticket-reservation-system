package com.softwarelecture.ticket.presentation.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AccountViewTest {
    @Test
    void signInReturnsToTheSelectedEventTicketPage() {
        assertEquals("/bilet?faces-redirect=true&event=7", AccountView.targetAfterSignIn("7"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"https://example.com", "7&next=x"})
    void signInNeverFollowsAnArbitraryAddress(String requested) {
        assertEquals("/index?faces-redirect=true", AccountView.targetAfterSignIn(requested));
    }

    @Test
    void pageLinkKeepsAValidEventNumber() {
        assertEquals("/giris?faces-redirect=true&event=5", AccountView.withEvent("/giris", "5"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "abc"})
    void pageLinkDropsAnInvalidEventNumber(String requested) {
        assertEquals("/giris?faces-redirect=true", AccountView.withEvent("/giris", requested));
    }
}
