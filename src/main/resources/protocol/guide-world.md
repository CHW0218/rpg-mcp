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
  its `worth`. A lead is an offer, not a quest the party must take. When the party takes one up,
  write it as a quest in the engine with the real names and pay.
- Work is paid through deeds. `settle {province, trouble, how?}` ends a trouble (`how` names the
  side taken in a feud); `wage {realm, coin, for?}` pays the party from a realm's treasury, at
  most 60 coin a month. `clear_lair` pays its bounty when the lair is gone. The result's
  `pay: {coin, from}` is what the payer hands over: grant that coin in the engine. Merchants and
  towns pay from no treasury: grant their coin without a deed.
- `world:ACT {deed, ...}` records what the party did to the world: `clear_lair {province}`,
  `slay {person}` (name or person:N), `pay {realm, coin}`, `rob {realm, coin}`,
  `stir {province, amount}`, `siege {province, months}`, `empty_site {place}`,
  `standing {realm, delta, reason}`, `settle` and `wage` as above. Record a deed only after the engine has resolved what the
  party did (the fight won, the gate opened), once, with the smallest deed that fits. A deed out
  of bounds is refused with the bound.
- Standing with a realm is the sum of its deeds; clearing a lair on its land and paying it add
  to it. It shows in `realm` and in that realm's leads.
- Every deed but `standing` is written into the world's chronicle ("A band led by {name} ..."): it
  is in the local events at once and travels as news like any event.
- Nothing the party does reaches the world except through a deed.

## Rules

- Never invent a realm, ruler, war, army or town that the view does not show. Never change who
  holds a province, who rules or who is at war: the world decides that.
- Fill in a place only in agreement with the view: a wasted province looks wasted, a besieged town
  has a camp outside it, a realm at war is recruiting.
- What the party cannot yet know is not told as fact. The view is what is true, not what the party
  has heard: far news reaches them late, as rumour.
