-- What the game master wrote of a person, place or people (code design nature, section 4): subject is person:N, a
-- local's key, a place key or people:N; fields_json its fields, each written once.
CREATE TABLE lore_flesh
(
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    campaign_id INTEGER NOT NULL REFERENCES campaign (id),
    revision    INTEGER NOT NULL DEFAULT 0,
    subject     TEXT    NOT NULL,
    fields_json TEXT    NOT NULL,
    UNIQUE (campaign_id, subject)
);
