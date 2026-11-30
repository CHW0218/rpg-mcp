# World (topic WORLD)

Behind the campaign stands a simulated world of provinces, realms, rulers, armies and two hundred years
of history. It moves a month at a time as the clock passes. This is reference for its views and deeds.

## The state on every result
`meta.now` comes whole on a session's first result and whenever the place, the day or what is open changed;
otherwise it is one line, the date and the place. Whole, it has `date`; `season`; `at` (the place, its realm and the band's name there; or the
road); `here` (people of note, met, who asks for the band, armies, companies and captains; on a journey, the road);
`open` (what the band is promised and owed, what it owes, terms that hold, things it carries and whose they are);
`changed` (learned since the last call: tell it next frame); `roads` (the roads out, with their days).

## Ask the world
- `world:VIEW {of: who, role, place?}`: reeve (steward in a capital), innkeeper, captain (with a fort or garrison),
  smith, priest, elder, healer, merchant (in a prosperous town); `sellsword`: hands for hire, with what they `ask`.
- `market {place?}`: prices, wages, a day's keep. `place {ref: location:N}`: at the site its `nature`, `in_it`,
  `holds`; away from it only `said_of_it`, what people say.
- `leads {days?}`: what a band can do: `holder`, `cause`, `paid`, `from`, `if_unmet`, `den` (as the holder tells it,
  once the band has met them; exact once the band is there). A find's worth is what a buyer offers: ask the buyer, or `give` it with `preview: true`.
- `here` and `road` are the truth. `province`, `realm {ref}`, `map`, `history` of elsewhere are what is known
  where the party stands. Tell a far thing as heard, with its age: "heard forty days ago". All money is gp.
- What is under `unseen` the party has not found out: run the scene by it; it is told when they find it.

Anyone who carries a fact or is spoken to twice: `world:ACT {deed: meet, to: Name}` or `{deed: meet, role}`
makes them a character with a panel (`VIEW person {who}` shows it; with `about`: a realm, town or person, what they
can know of it): `nature`, `written`, `wants`, `regard`, `calls_you`, a captain's `between_us`, `common` (known to
all), `talk` (on people's minds), `private` (closed to all but them and their court), each marked `saw`, `told` or
`heard`. What the place knows is what this person can know; whether they do is yours to judge from who they are.
What is closed is known only to those it is closed to. Nameless passers-by are yours to colour.
Every `about` and far view that knows nothing has an `answer`, which kind of not knowing:
`hearsay` (heard how long ago), `ask` (whom here), `go` (the nearest town that has it, and the days), `dead` (when,
who followed), `none` (nobody knows: leave it unknown). Say it in the person's voice and point where it points.

A `nature` says why someone or something is as it is: what made it, what it lived through, its `mark` (what
sets it apart), its people's ways, a person's `temper`, and `rules`: honour every rule. Call people by `known_as`.
Before a person of the world first speaks, describe them from their nature, against no line of it:
`{deed: describe, of: Name or location:N or a people, topic, text}`, one topic a call, in a few words of your
choosing (looks, voice, a line they say, past, the well); then play them as `written`. Writing a topic again replaces
it, and the result says what it replaced: correct it that way. A place shows
its town's notes too; a person, their town's and their people's.

## Time and the road
`rest_time:ADVANCE` returns what the time held: who `came`, pay and keep a line each with their totals, what touches
people met, news `heard_near` and `heard_from_afar`. It stops when someone comes to the band: one wronged, owed or
with a bargain broken asks amends, or sends word. `world_travel:MOVE_PARTY {to}` goes the whole way, or stops at the
first thing on the road that needs a decision; then `RESOLVE_OPPORTUNITY`, and `MOVE_PARTY` to the same place goes
on. A fight: `encounter:ACTION {turns: [{actor, action}, ...]}` runs a side's round in one call.

## Work and deeds
Five deeds, one shape: `world:ACT {deed, to, what?, coin? (money: '1 gp 5 sp'), by?, seen?, known_as?, how?,
preview?}`. Coin or a thing passed by the engine's own tools to or from someone of the world is the same give or take.
- `give` passes coin or a thing to someone who takes it: paying, returning an advance or a wage owed, bringing a
  thing home to the one who wants it (they give what their want gives), selling to one who buys such things.
- `take` passes coin or a thing without its owner's consent, `by` stealth or force; what a site holds is anyone's.
  A thing held by one who does not own it is stolen, and a buyer who knows that gives less.
- `harm` hurts a person, a host at a siege, or the peace of a town (`amount`, how far). A den is not ended by
  saying so: met (`meet {to: the den}`), its foes are characters, and a fight that leaves none standing (dead or
  fled) ends it; a feud ends when each of its two heads has promised peace (`terms: peace`).
- `promise` offers terms to someone: work for one of their wants (`what`: its id; `terms` advance, rate or
  retainer), service or leave, a hand's wage (`days` in hand), silence for coin, peace; `terms: break` breaks it.
  The result's `terms` is the sentence the one who promised says, and what the engine pays by.
- `tell` says what the band knows to a person or the town; `truth: false` is a lie the hearer weighs (the engine
  rolls Deception; believed, it is news). Whoever owes the band
pays once they know the work done (told by the band, or heard by the road as the band's) and the band is there. A deed needing consent returns what it touches of their wants, their nature,
their attitude, its limits and how they lean; say how they take it with `judged`, and a hesitant one is a check.
What no rule covers is recorded as done, in your words (`how`), seen by whom you say.
