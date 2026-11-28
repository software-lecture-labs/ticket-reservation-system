package com.softwarelecture.ticket.presentation.web;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NavigationViewTest {
    @Test
    void citiesFollowTheTurkishAlphabet() {
        assertEquals(List.of("Ankara", "Isparta", "İzmir", "Konya", "Zonguldak"),
                NavigationView.sortTurkish(List.of("Zonguldak", "İzmir", "Konya", "Isparta", "Ankara")));
    }

    @Test
    void brandNameComesFromASingleSource() {
        assertEquals(NavigationView.BRAND_NAME, new NavigationView().getBrandName());
    }
}
