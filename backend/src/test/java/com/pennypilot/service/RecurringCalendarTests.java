package com.pennypilot.service;
import static org.junit.jupiter.api.Assertions.assertEquals;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class RecurringCalendarTests {
    @Test void monthlyRepeatsRetainTheOriginalDayAfterFebruary() {
        var anchor=LocalDate.of(2027,1,31);
        var february=RecurringService.nextDate(anchor,anchor,"MONTHLY");
        assertEquals(LocalDate.of(2027,2,28),february);
        assertEquals(LocalDate.of(2027,3,31),RecurringService.nextDate(anchor,february,"MONTHLY"));
    }
    @Test void leapDayReturnsInTheNextLeapYear() {
        var anchor=LocalDate.of(2024,2,29);
        var due=anchor;
        for(int year=2025;year<=2028;year++) due=RecurringService.nextDate(anchor,due,"YEARLY");
        assertEquals(LocalDate.of(2028,2,29),due);
        assertEquals(LocalDate.of(2024,3,7),RecurringService.nextDate(anchor,anchor,"WEEKLY"));
    }
}
