package dev.dhanfolio;

import dev.dhanfolio.Ledger.Entry;
import dev.dhanfolio.Ledger.Kind;
import dev.dhanfolio.Ledger.Unit;
import dev.dhanfolio.Ledger.Totals;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Local lesson only. A book ID is a namespace for fictional data, never an authentication credential. */
@RestController
@RequestMapping("/api/demo")
@CrossOrigin(origins = {"http://localhost:8081", "http://127.0.0.1:8081"})
public class DemoController {
    private final JdbcTemplate db;
    public DemoController(JdbcTemplate db) { this.db = db; }

    public record Snapshot(Collection<Entry> entries, Map<Unit, Totals> totals) {}

    @PostMapping("/{book}/sync")
    @Transactional
    public Snapshot sync(@PathVariable UUID book, @RequestBody List<Entry> changes) {
        long now = System.currentTimeMillis();
        if (changes.size() > 1000 || changes.stream().anyMatch(e -> e == null || !e.valid(now))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Check your entry");
        }
        String key = book.toString();
        // An upsert acquires the book row lock before we compare device edits.
        db.update("INSERT INTO demo_book(book_id) VALUES (?) ON DUPLICATE KEY UPDATE book_id=?", key, key);
        Map<UUID, Entry> latest = new LinkedHashMap<>();
        db.query("SELECT * FROM demo_entry WHERE book_id=? FOR UPDATE", rs -> {
            UUID id = UUID.fromString(rs.getString("entry_id"));
            latest.put(id, new Entry(id, UUID.fromString(rs.getString("revision_id")),
                rs.getLong("edited_ms"), rs.getLong("created_ms"), Kind.valueOf(rs.getString("kind")),
                Unit.valueOf(rs.getString("currency")), rs.getLong("amount_minor"),
                rs.getString("title"), rs.getBoolean("removed")));
        }, key);
        for (Entry e : changes) {
            Entry old = latest.get(e.id());
            if (old != null && !e.newerThan(old)) continue;
            if (old == null) {
                db.update("""
                    INSERT INTO demo_entry (revision_id, edited_ms, created_ms, kind, currency,
                      amount_minor, title, removed, book_id, entry_id) VALUES (?,?,?,?,?,?,?,?,?,?)
                    """, fields(e, key));
            } else {
                db.update("""
                    UPDATE demo_entry SET revision_id=?, edited_ms=?, created_ms=?, kind=?, currency=?,
                      amount_minor=?, title=?, removed=? WHERE book_id=? AND entry_id=?
                    """, fields(e, key));
            }
            latest.put(e.id(), e);
        }
        Map<Unit, Totals> totals = new EnumMap<>(Unit.class);
        for (Unit unit : Unit.values()) totals.put(unit, Ledger.summarize(unit, latest.values()));
        return new Snapshot(latest.values(), totals);
    }

    private Object[] fields(Entry e, String key) {
        return new Object[]{e.revision().toString(), e.edited(), e.created(), e.kind().name(),
            e.currency().name(), e.amount(), e.title(), e.removed(), key, e.id().toString()};
    }
}
