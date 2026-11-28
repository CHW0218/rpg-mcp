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
  they name. `narrative:DIEGETIC` serves them where the party is.

## Rules

- Never invent a realm, ruler, war, army or town that the view does not show. Never change who
  holds a province, who rules or who is at war: the world decides that.
- Fill in a place only in agreement with the view: a wasted province looks wasted, a besieged town
  has a camp outside it, a realm at war is recruiting.
- What the party cannot yet know is not told as fact. The view is what is true, not what the party
  has heard: far news reaches them late, as rumour.
