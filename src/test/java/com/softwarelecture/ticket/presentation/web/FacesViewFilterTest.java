package com.softwarelecture.ticket.presentation.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FacesViewFilterTest {
    @Test
    void onlyForbiddenNotFoundAndExpiredHaveTheirOwnPage() {
        assertEquals("Bu sayfaya erişim yetkin yok.", FacesViewFilter.errorMessage(403));
        assertEquals("Sayfa bulunamadı.", FacesViewFilter.errorMessage(404));
        assertEquals("Formun süresi doldu. Sayfayı yeniden aç.", FacesViewFilter.errorMessage(410));
        assertNull(FacesViewFilter.errorMessage(500));
    }

    @Test
    void errorPageLinksBackToTheApplicationRoot() {
        String page = FacesViewFilter.errorPage(404, "/bilet");
        assertTrue(page.contains("<h1>Sayfa bulunamadı.</h1>"));
        assertTrue(page.contains("href=\"/bilet/\">Ana sayfaya dön</a>"));
        assertTrue(FacesViewFilter.errorPage(404, "").contains("href=\"/\">Ana sayfaya dön</a>"));
    }
}
