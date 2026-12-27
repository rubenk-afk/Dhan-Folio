package dev.dhanfolio;

import java.util.Collection;
import java.util.UUID;

/** Demo amounts use minor units. ₹825.50 becomes 82550 paise. */
public class Ledger {
    public enum Kind { INCOME, EXPENSE, TRANSFER }
    public enum Unit { INR, USD, GBP, EUR, AED }

    public record Entry(UUID id, UUID revision, long edited, long created,
                        Kind kind, Unit currency, long amount, String title, boolean removed) {
        boolean valid(long now) {
            return id != null && revision != null && kind != null && currency != null
                && amount > 0 && amount <= 99_999_999_999L && title != null
                && !title.isBlank() && title.length() <= 80 && created > 0
                && edited >= created && edited <= now + 300_000;
        }

        // Compare the time of the edit, even if the phone uploaded it much later.
        boolean newerThan(Entry old) {
            return edited > old.edited || (edited == old.edited
                && revision.toString().compareTo(old.revision.toString()) > 0);
        }
    }

    public record Totals(long bank, long cash, long income, long spent) {
        public long available() { return bank + cash; }
    }

    public static Totals summarize(Unit currency, Collection<Entry> entries) {
        long bank = currency == Unit.INR ? 500_000 : 0;
        long cash = 0, income = 0, spent = 0;
        for (Entry entry : entries) {
            if (entry.removed || entry.currency != currency) continue;
            long amount = entry.amount;
            switch (entry.kind) {
                case INCOME -> { bank += amount; income += amount; }
                case EXPENSE -> { bank -= amount; spent += amount; }
                case TRANSFER -> { bank -= amount; cash += amount; }
            }
        }
        return new Totals(bank, cash, income, spent);
    }
}
