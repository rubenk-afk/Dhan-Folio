package dev.dhanfolio;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import static dev.dhanfolio.Ledger.*;
import static dev.dhanfolio.Ledger.Kind.*;
import static dev.dhanfolio.Ledger.Unit.*;

class LedgerTest {
    Entry row(Kind kind, Unit unit, long amount) {
        return new Entry(UUID.randomUUID(), UUID.randomUUID(), 100, 100, kind, unit, amount, "Demo", false);
    }

    @Test void openingBalanceIsNotIncome() {
        assertEquals(new Totals(500000, 0, 0, 0), summarize(INR, List.of()));
    }

    @Test void groceriesAndTransferFromTheHandbook() {
        List<Entry> events = List.of(row(INCOME, INR, 250000), row(EXPENSE, INR, 82550),
                                     row(TRANSFER, INR, 50000));
        Totals result = summarize(INR, events);
        assertEquals(new Totals(617450, 50000, 250000, 82550), result);
        assertEquals(667450, result.available());
    }

    @Test void currenciesStaySeparateAndOverdraftsAreAllowed() {
        var entries = List.of(row(EXPENSE, USD, 999), row(INCOME, INR, 20));
        assertEquals(-999, summarize(USD, entries).bank());
        assertEquals(500020, summarize(INR, entries).bank());
    }
}
