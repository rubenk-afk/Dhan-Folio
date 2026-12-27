CREATE TABLE demo_book (
    book_id CHAR(36) PRIMARY KEY
);

CREATE TABLE demo_entry (
    book_id CHAR(36) NOT NULL,
    entry_id CHAR(36) NOT NULL,
    revision_id CHAR(36) NOT NULL,
    edited_ms BIGINT NOT NULL,
    created_ms BIGINT NOT NULL,
    kind VARCHAR(12) NOT NULL,
    currency CHAR(3) NOT NULL,
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    title VARCHAR(80) NOT NULL,
    removed BOOLEAN NOT NULL,
    PRIMARY KEY (book_id, entry_id),
    FOREIGN KEY (book_id) REFERENCES demo_book(book_id)
);
