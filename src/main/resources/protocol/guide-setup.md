# RPG MCP — Setup Reference (topic: SETUP)

```text
session:CREATE                       → decisions: tone, player_character, opening
  campaign_setup:UPDATE {experience: {tone, excluded_themes}, content_profile}
  character_draft:CREATE {initial}   → proposed; (ROLL_4D6_DROP_LOWEST: character_draft:GENERATE_ABILITIES)
  character_draft:UPDATE (amendments) → character_draft:COMMIT
  world:GENERATE → campaign_setup:UPDATE {adventure: {opening_location, premise, immediate_goal}}
  campaign_setup:COMMIT → session:BOOTSTRAP
```

## What is set at creation

`session:CREATE` sets every rule to its default (`rules`: standard array, experience points, hit points, shared
experience, the player levels companions, audited overrides), `content_profile` PEGI_16, `continuation`
ENCOUNTER_RETRY, and companions met in play (`party`). `campaign_setup:GET` shows them; `campaign_setup:UPDATE`
changes any when the player asks (`rules.ability_generation: POINT_BUY | ROLL_4D6_DROP_LOWEST`, `continuation:
CHECKPOINT | IRONMAN`, `player_age` for a content cap that only stores the cap).

## The character

`character_draft:CREATE` takes `initial` (`player_controlled: true` for the player's character): `name`,
`species`, `class`, `background`, `personality`, `backstory`, `appearance`, `goals`, `age`, `presentation`,
`alignment`, and any choice the player made. The engine answers every other choice and returns it as `proposed`:
the rules' own recommendation (a fighter's Defense), the weapons in the kit for mastery, skills and scores by the
abilities the class puts first, the first kit option. `character_draft:UPDATE` accepts any of `ability_scores`,
`background_ability_scores`, `skills`, `species_skill`, `species_choice`, `origin_feat`, `feat_choices`,
`background_tool`, `starting_equipment`, `background_equipment`, `cantrips`, `spells`, `fighting_style`,
`weapon_mastery`, `expertise`; a change of class or species proposes again what depends on it. The sheet is in
every result; `character_draft:COMMIT` locks it in.

## The opening

`world:GENERATE {seed?}` makes the world and offers its starting towns. Set `adventure.opening_location` to the
chosen town, or `adventure.region` to it to open nearby, with a `premise` and an `immediate_goal` of your own from
what the world is there. Realms, rulers, events, places and the map are the world's; companions are hired in play.
`campaign_setup:VALIDATE` lists anything missing; `campaign_setup:COMMIT` starts the campaign.
