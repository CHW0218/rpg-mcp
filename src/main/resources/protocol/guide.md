# RPG MCP — Reference (protocol 0.2.0 — Core)

The server's instructions say what the game is and who decides what. This is reference: how calls are made and
what comes back. The server holds every canonical fact (hit points, money, experience, inventory, time, place,
party, relationships, events, checkpoints); after a context reset, rebuild from it, not from the conversation.

## Calls

Domain tools share one shape: `tool(action, campaign, operation_id?, params?)`, e.g.
`campaign_setup(action: "UPDATE", campaign: "campaign:1", operation_id: "op-7", params: {changes: {...}})`.
`meta.allowed_operations` lists legal operations as `tool:ACTION` (bare `tool` for `get_instructions`, `render_map`,
`apply_gm_override`). It comes on `session:BOOTSTRAP`, `session:STATE`, `OPERATION_NOT_ALLOWED` and whenever
`harness_state` changes; otherwise the last list holds. A mutating action takes a client-made `operation_id`, unique
in the campaign; reuse it only to retry the identical call. A preview needs none.

Any mutating action takes `preview: true` in `params`: it changes nothing and returns what the act would do, with a
`cost` block (`minutes`, `coin_cp` by purse, cash flows `due`, `supplies`) and a `token`; dice are not rolled
(`would_roll` gives them). Commit with the same params plus `token`; a stale token returns the new preview.

## Topics

`get_instructions(topic)`: `SETUP` (starting a campaign), `WORLD` (the simulated world: views, deeds, time and
road), `COMBAT`, `MAPS`, `CHARACTERS` (biography, wants, relationships, level-ups, chronicle), `DIRECTOR` (slow
story planning), `ECONOMY` (trade, treasure, accounts, cash flows, calendar, travel), or `ALL`.

## Lifecycle

```text
session:STATE → session:CREATE | session:OPEN
  setup (topic SETUP) → campaign_setup:COMMIT
  session:BOOTSTRAP → play → session:SUSPEND (with a short summary, kept as a chapter)
```

Bootstrap returns `chronicle` (synopsis, chapters, recent events), `campaign.house_rules`
(`campaign_setup:HOUSE_RULES`), `content_profile_guidance` and `experience_guidance` (the player's own words).

## Play reference

- **Status:** a character's state any time from `character:PARTY` / `character:SHEET` (`detail: FULL`), told in prose.
- **Checks and dice:** `roll_check:CHECK` (exploration or mid-encounter; name `tool` when used) and
  `roll_check:DICE` for a roll no semantic tool covers. `rules:SEARCH` (with `campaign` for custom content) answers
  rules questions with a citable ref.
- **Discovery:** traps, secret doors and hidden things are checked when a character has a real chance to notice
  them; passive scores count; an active search costs time. Discovery does not open, unlock or disarm.
- **Companions in a fight** are yours to run unless the player takes them (`character:TACTICAL_CONTROL`,
  `controller: PLAYER|DM`, `scope: ENCOUNTER|UNTIL_RELEASED`); `character:TRANSFER_CONTROL` moves the primary
  character only.
- **0 HP:** outside combat a dying creature's death saves run every 6 seconds and interrupt `rest_time:ADVANCE`,
  `rest_time:REST` and `world_travel:MOVE_PARTY`; read `consequences` and `elapsed_seconds`. A stable creature
  recovers after its saved 1d4 hours.
- **Rests and clock:** `rest_time:REST` (`SHORT`/`LONG`), `rest_time:ADVANCE`, `rest_time:TIMED_ACTION`.
- **Places:** `world_travel:MATERIALIZE_LOCATION` keeps a place once it matters; `narrative:DIEGETIC` surfaces
  off-screen facts.
- **Memory:** mechanical operations write their own events; `chronicle:RECORD_MEMORY` keeps a moment that matters,
  `chronicle:QUERY_MEMORIES` finds old ones. `GM_ONLY` / `DIRECTOR_ONLY` material stays with you.
- **Overrides and checkpoints:** `apply_gm_override` bends a rule, audited, and is told to the player as your call.
  Under `CHECKPOINT`, `checkpoints:CREATE` before a major fight; after `checkpoints:RESTORE`, `session:BOOTSTRAP`.
- **Chronicle:** owed chapters (`chronicle.due`) go to a fresh summarising agent (`chronicle:GET_MATERIAL`,
  `chronicle:WRITE`; topic `CHARACTERS`).

## Responses and errors

- **Success:** `{"result": …, "meta": {campaign, harness_state, campaign_revision, warnings, allowed_operations?}}`.
- **Failure:** `{"error": {code, message, retryable, details, for}}`: `OPERATION_NOT_ALLOWED` (lists
  `allowed_operations`), `INVALID_ARGUMENT` (`expected_params`, `help_topic`, often `details.example`),
  `VALIDATION_FAILED` (every `violation`), `CONFLICT` (re-read, retry with the current `expected_revision`),
  `POLICY_DENIED`, `IDEMPOTENCY_CONFLICT`.
