package dev.dhanfolio;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;
import static dev.dhanfolio.Ledger.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties="spring.profiles.active=${TEST_PROFILE:lab}")
class SyncTest {
    @Autowired DemoController api;
    UUID book = UUID.randomUUID(), id = UUID.randomUUID();

    Entry edit(long time, long amount, boolean removed) {
        return new Entry(id, UUID.randomUUID(), time, 1, Kind.EXPENSE, Unit.INR, amount, "Tea", removed);
    }

    @Test void replayAndLateArrival() {
        var late = edit(1, 100, false);
        var latest = edit(2, 200, false);
        api.sync(book, List.of(latest));
        var result = api.sync(book, List.of(late, latest));
        assertEquals(1, result.entries().size());
        assertEquals(200, result.totals().get(Unit.INR).spent());
        assertTrue(api.sync(UUID.randomUUID(), List.of()).entries().isEmpty());
    }

    @Test void deletionSurvivesStaleCopyAndCanBeRestored() {
        var first = edit(1, 100, false);
        api.sync(book, List.of(first, edit(2, 100, true)));
        assertEquals(0, api.sync(book, List.of(first)).totals().get(Unit.INR).spent());
        assertEquals(100, api.sync(book, List.of(edit(3, 100, false))).totals().get(Unit.INR).spent());
    }

    @Test void badBatchCannotPartiallyPost() {
        assertThrows(ResponseStatusException.class,
            () -> api.sync(book, List.of(edit(1, 200, false), edit(2, -50, false))));
        assertTrue(api.sync(book, List.of()).entries().isEmpty());
    }
}
