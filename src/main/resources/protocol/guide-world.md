# World (topic WORLD)

Behind the campaign stands a simulated world: provinces, realms, rulers, armies and two hundred
years of history. It exists before the party arrives and moves without them, a month at a time as
the clock passes. You do not decide what happens in it; you tell what the party meets of it.

## Setup

- `world:GENERATE {seed?}` creates the world during setup. Its `summary` lists the peoples, the
  living realms, the deep wild and six candidate starting towns, each with its situation.
- Offer the player the candidates. Set `opening_location` to the chosen town's exact name: the
  opening location then becomes that town, inside its province. To open somewhere else (an inn, a
  camp), set `adventure.region` to the town it lies in, or a deep-wild province by name; it is
  placed there. Once a world exists, setup will not validate an opening location outside it.
- If no world was generated, one is created when the setup is committed.
- On a generated world, `adventure.factions`, `world_events`, `locations` and `world_map` are refused:
  the world's living realms become the factions (rewritten as they change), its provinces and
  places the locations, its map the region map. Premise, goal, tone, notes and seeds are yours.
- The campaign opens on the world the summary described: Day 1 is the first day of the summary's
  month, and the world's next month runs when the clock crosses that month's end. `here` gives the
  world's `date` (`Y200 M12 D1`). At commit the engine's calendar is set so that Day 1 falls on
  that date; the world's months are 30 days and the engine's have their usual lengths, so the two
  part by a day or so each month. The world's `date` is the one that counts for the world.
- Companions: setup makes none. For each, `rules:SEARCH {query, kind: CREATURE}` for a stat block
  (guard, scout, veteran, ...), `character:MATERIALIZE {source, name}`, then
  `character:MEMBERSHIP {character, change: JOIN}`.
- When the player asks for a sandbox, that wish outranks the default tone: offer the world's
  leads and let the player choose; do not steer toward a plot.

## Play

- The province is a region location ("Lands of {name}"; deep-wild regions keep the plain name) and each town, fort, ruin, battlefield, lair or vault in it is
  a child location; roads join the towns. All start SEMANTIC: fill them in when the party
  approaches, in agreement with the view.
- The context packet's `world` entry is the party's province as it stands: owner and ruler, the
  realm's state, war, prosperity, devastation and unrest, the armies present and the latest news.
- Read `world:VIEW` before you describe a place, a ruler, an army or news:
  - `here` (default): the party's province, its places with location refs, the armies present,
    the neighbouring provinces with road days, and the events of the last two years.
  - `province` with a name or location ref: the same for another province.
  - `map`: every province and every realm in one line.
  - `realm` with a name or `realm:N`: its ruler, house and kin, wars, truces, alliances,
    provinces and recent events.
  - `history` with a realm, province or location ref: the chronicle lines naming it.
- Numbers come in words with the number beside them, e.g. `scarred (23)`.
- Events of the world reach the engine as world events on the RUMOR channel, tied to the regions
  they name. Rumours come from `here` (`news`), not from `narrative:DIEGETIC`.
- `place` with a location ref: what a place holds. For a ruin, vault, battlefield or other site:
  its age, what made it, what happened there since, `dwellers` and their `strength`, its `worth`
  in words and coin, and whether it has been emptied. For a town or fort: who holds it, the
  garrison, the troubles of the province and the houses known there. Fill a place from this view.
- `road` with a town, province or location ref: the provinces on the shortest road, the days of
  each leg, and for each its owner, state, armies, troubles and lair. An interruption on the road
  is drawn from this list.

## News, leads and deeds

- News travels by road. `here` carries `news`: what has reached the party's province from
  elsewhere in the last year, newest first; `days_ago` is how long ago it arrived. Events naming
  the province or its ruler are in `events` at once.
- `realm`, `province` and `map` are the truth, not what the party knows: `news_days` is the road
  days from the party, and the party knows that place only as it was that many days ago.
- `world:VIEW {of: leads, days?}` lists work the world offers within that many road days (default
  12): lairs, troubles (bandits, beasts, feuds), escorts, the town watch, realms hiring, sieges,
  civil wars, unrest, uneasy courts, old sites to delve and the deep wild next door. Paid work
  says `who` pays, `pay` in coin and the `terms` (`bounty`, `wage per day`); a site to delve says
  its `worth`; each has an `id`. A lead is an offer, not a quest the party must take.
- Work is taken, done and reported; doing it and being paid are two facts:
  - `take {lead}` (a lair, trouble, site to delve, escort or the watch) makes the engine quest and
    binds it; its notes say where to report.
  - `resolve {quest, how}` once the engine has resolved the work (`how`: fought, driven off,
    bought off, ...): the lair is beaten back, the trouble ends, the site is emptied; no coin
    moves. Work done untaken: `resolve {lead, how}`.
  - `claim {quest}` (or `{lead}`) where the payer is: a realm's bounty at the province's town or
    the realm's capital, a town's pay at that town, an escort at the town it went to, the watch
    at its town (the days since it was taken). The coin enters the party's purse; a payer short
    of coin pays what it has; a fallen realm pays nothing. The quest is then completed.
  - A bound quest cannot be set COMPLETED by hand. Work ended by others first is overtaken; a
    bounty taken and dropped lowers the payer's opinion when the party next comes there.
- `meet {person}` (name or person:N) makes the engine character of a ruler, general, captain or
  kin of the world, once; if that character dies in the engine, the person dies in the world, and
  the reverse at the month's turn. Do not make such a character by hand.
- `world:ACT {deed, ...}` records the party's other acts: `slay {person}`, `pay {realm, coin}`,
  `rob {realm, coin}`, `stir {province, amount}`, `siege {province, months}`,
  `standing {realm, delta, reason}`. Record a deed only after the engine has resolved what the
  party did, once, with the smallest deed that fits. A deed out of bounds is refused with the bound.
- Standing with a realm is the sum of its deeds; a claimed bounty or wage adds to it. It shows in
  `realm` and in that realm's leads.
- Every deed but `standing` is written into the world's chronicle ("A band led by {name} ..."): it
  is in the local events at once and travels as news like any event.
- Nothing the party does reaches the world except through a deed, a claim or a bound character.
- A time advance's `consequences` carry what the party learns at once: local events of the months
  run, news that arrived, quests overtaken. `world:VIEW {of: audit}` lists engine facts the world
  does not know.

## Rules

- Factions, world events, regions and towns are the world's: writing them is refused.
- Never invent a realm, ruler, war, army or town that the view does not show. Never change who
  holds a province, who rules or who is at war: the world decides that.
- Fill in a place only in agreement with the view: a wasted province looks wasted, a besieged town
  has a camp outside it, a realm at war is recruiting.
- What the party cannot yet know is not told as fact. The view is what is true, not what the party
  has heard: far news reaches them late, as rumour.
