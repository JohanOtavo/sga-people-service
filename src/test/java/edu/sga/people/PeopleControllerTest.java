package edu.sga.people;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PeopleControllerTest {
    @Test
    void normalizesPageNumbersAndCapsPageSize() {
        assertEquals(0, PeopleController.normalizedPage(-1));
        assertEquals(0, PeopleController.normalizedPage(0));
        assertEquals(12, PeopleController.normalizedPage(12));
        assertEquals(1, PeopleController.normalizedPageSize(-8));
        assertEquals(20, PeopleController.normalizedPageSize(20));
        assertEquals(100, PeopleController.normalizedPageSize(500));
    }
}
