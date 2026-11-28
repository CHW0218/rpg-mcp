-- Lore: a campaign's strategic world, stored as its cause (seed, years of history, months played).
-- The world itself is rebuilt from these values by running the simulation; log_hash detects rule changes.
CREATE TABLE lore_world
(
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    campaign_id   INTEGER NOT NULL UNIQUE REFERENCES campaign (id),
    revision      INTEGER NOT NULL DEFAULT 0,
    seed          INTEGER NOT NULL,
    history_years INTEGER NOT NULL,
    months        INTEGER NOT NULL,
    log_hash      TEXT    NOT NULL,
    -- Set once a rebuild under changed rules no longer gave log_hash; never cleared.
    drifted       INTEGER NOT NULL DEFAULT 0
);

-- Which location is which place of the world: p{n} for a province's region, p{n}/town, p{n}/fort, p{n}/site{e}.
CREATE TABLE lore_place
(
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    campaign_id INTEGER NOT NULL REFERENCES campaign (id),
    revision    INTEGER NOT NULL DEFAULT 0,
    place_key   TEXT    NOT NULL,
    location_id INTEGER NOT NULL REFERENCES location (id),
    UNIQUE (campaign_id, place_key)
);

-- A deed of the party, applied to the world once its month has run, in seq order (code design stage 3, section 3).
CREATE TABLE lore_deed
(
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    campaign_id  INTEGER NOT NULL REFERENCES campaign (id),
    revision     INTEGER NOT NULL DEFAULT 0,
    month        INTEGER NOT NULL,
    seq          INTEGER NOT NULL,
    kind         TEXT    NOT NULL,
    payload_json TEXT    NOT NULL
);

-- A thing of the world bound to its engine counterpart (code design stage 5a): WORK a lead (world_ref, its id) to its
-- quest (engine_ref, null for work done unasked), PERSON a person to a character, REALM a realm to a faction.
-- state: a work's TAKEN, RESOLVED, OVERTAKEN, DROPPED or DONE; a person's office line; a realm's faction line.
CREATE TABLE lore_bind
(
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    campaign_id INTEGER NOT NULL REFERENCES campaign (id),
    revision    INTEGER NOT NULL DEFAULT 0,
    kind        TEXT    NOT NULL,
    engine_ref  TEXT,
    world_ref   TEXT    NOT NULL,
    state       TEXT    NOT NULL
);
