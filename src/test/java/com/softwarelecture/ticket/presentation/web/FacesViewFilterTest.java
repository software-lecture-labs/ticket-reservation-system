package com.softwarelecture.ticket.presentation.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FacesViewFilterTest {
    @ParameterizedTest
    @CsvSource({
        "403, Bu sayfaya erişim yetkin yok.",
        "404, Sayfa bulunamadı.",
        "410, Formun süresi doldu. Sayfayı yeniden aç."
    })
    void forbiddenNotFoundAndExpiredHaveTheirOwnPage(int status, String message) {
        assertEquals(message, FacesViewFilter.errorMessage(status));
    }

    @Test
    void otherErrorsKeepTheServerPage() {
        assertNull(FacesViewFilter.errorMessage(500));
    }

    @Test
    void errorPageShowsTheMessageAsItsHeading() {
        assertTrue(FacesViewFilter.errorPage(404, "/bilet").contains("<h1>Sayfa bulunamadı.</h1>"));
    }

    @Test
    void errorPageLinksBackToTheApplicationRoot() {
        assertTrue(FacesViewFilter.errorPage(404, "/bilet").contains("href=\"/bilet/\">Ana sayfaya dön</a>"));
    }

    @Test
    void errorPageOnTheRootContextLinksToSlash() {
        assertTrue(FacesViewFilter.errorPage(404, "").contains("href=\"/\">Ana sayfaya dön</a>"));
    }
}
