---
name: dk2-m10-campaign
description: Walkthrough of Dungeon Keeper 2 campaign level 10 (M10, start argument level10, Woodsong, "Smash") as OpenKeeper runs it: coordinates of the Hearts, Portals, gems and Hero Gates, when each hero raid comes and how to end it, what sets off the big hero army, and the way to Keeper Asmodeus. Use it to steer an M10 playtest. For general gameplay see dk2-gameplay; for the MCP calls see openkeeper-playtest.
---

# M10 (level10)

Coordinates [x, y], map 58x100, times in game seconds (4 ticks each). **[C]** read in the level data or the code, **[O]** seen in a game, **[G]** guess.

## Goal
- Destroy the Heart of Keeper Asmodeus, middle (27,11). **[C]** The last hit counts: if **heroes** destroy it, you lose. **[C]**
- Your Heart is at (28,85). It falls: lost. **[C]**
- 45 minutes (2700 s). The clock itself ends nothing, but at 2695 to 2700 s every hero on the map marches (see "The big army"). **[C]**

## Map
| What | Where |
|---|---|
| Portal 1 (south) | (27..29,93..95): dig (28,89..90), nothing else in the way. **Four neutral Mistresses, level 3, stand beside it at (24..26,92..93)** |
| Portal 2 (north) | (27..29,62..64): dig (28,70..81), then floor |
| Portal 3 | (26..28,4..6), behind Asmodeus's Heart |
| Gold | (27..34,70..74) beside the way to Portal 2; (36..40,88..92) and (16..19,88..92) |
| Gems (endless) | east (47,76): dig (40,77), (41..45,77), (46,76). West (8,75): dig (14,77), (11..13,77), (9..11,76), (9,75) |
| North way out | rock at (29,57..59). While it stands, nobody walks from the lake into your base |
| Lake with archer posts | y 28 to 58; the hero bridge runs along y 44 from (18,44) to (38,44) |
| Asmodeus | Heart (25..29,9..13), front Guard Room (26..28,27..29), traps on the front way (24..30,11..24) |

Everything between x 14 and x 40, y 66 and y 90 is diggable rock: room for all rooms. The outer sides are impenetrable.

## What you have
All of it from the start, nothing to research first **[C]**: Create Imp, Thunderbolt, Heal, Possession, Sight of Evil, **Call to Arms (10000 mana)**. Tremor comes with research **[O]**; the other spells never. Rooms: Lair, Hatchery, Library, Training Room, Treasury, Work Shop, Casino, Guard Room, Prison, Torture Chamber, both bridges. Doors: Wooden, Braced, Barricade. Traps: Gas, Sentry, Alarm, Fear, Spike, Guard Post. Creatures: Bile Demon, Mistress, Warlock, Dark Elf, Troll.

Asmodeus may build no room, door or trap **[C]**: he keeps what he has at the start (2 Goblins, 1 Warlock, 3 Dark Elves, all level 2 to 3, 4 imps) and gets few more. **The heroes are the danger, not he.**

## The raids: nine parties, then no more **[C]**
They come from the four outer 2x2 Hero Gates. "Rooms" and "creatures" is what you must own before the party comes; the fallback time brings it without that.

| From (s) | Gate | Party (levels) | Needs | Stopped by |
|---|---|---|---|---|
| 280 | A (6,52) | Dwarf, Wizard, Giant (1 to 2) | 4 rooms, 5 creatures | A |
| 440 (760) | B (49,51) | Dwarf, 2 Guards (1 to 2) | 5 rooms, 6 creatures | B |
| 600 | D (46,95) | Giant, Dwarf (1) | - | D |
| 600 | C (9,95) | Dwarf, Elven Archer (1) | - | C |
| 790 (1040) | A | 2 Archers, Wizard (1 to 2) | 6 rooms, 7 creatures | A |
| 790 (1040) | C | 3 Guards, Dwarf (1 to 2) | 6 rooms, 7 creatures | C |
| 1040 (1240) | D | 2 Giants, 2 Archers (2 to 3) | 7 rooms, 8 creatures | D |
| 1400 | B | Archer, 2 Giants, Thief (1 to 3) | - | B |
| 1400 | C | 2 Giants, Wizard, Archer, 2 Guards (2 to 4) | - | C |

After 1400 s no gate sends anything. In game 1 every party came to the second at these times. **[O]** They need time on the way: C and D 1 minute, A and B, who dig, 5 to 10 minutes **[O]**; at home 20 fighters and a few bolts beat each of them without a loss. The Dwarves dig their way in: aim points of the parties are (14,71) for A, (12,81) for C, (40,85) for D, (41,73) then (32,75) for B, all then your Heart.

**Shutting a gate:** own all 12 tiles of the ring round it. The gate then collapses and its raids stop for good. **[C]** The ruin stays on the map and in `level_status.rooms`; **that it now belongs to you is the sign that it has collapsed** (a standing gate can't be taken). In game 1 C was shut at 1065 s and its party of 1400 s, the strongest of all, did not come. **[O]** Shut C first: it has the most to send. D after 1040 s, A after 790 s and B after 1400 s are not worth it any more.

| Gate | Ring (4x4 without the gate) | Way in | Guards |
|---|---|---|---|
| C | (8..11,94..97) | row 82 west: dig (13..24,82), bridge (10..11,82), (7..9,82), (7,82..85), (7..10,85..86), (9,87), door (9,88), Treasury, door (9,93) | 2 Thieves level 2, Sentry Trap (11,91) |
| D | (45..48,94..97) | row 85 east: dig (32..39,85), bridge (42..43,85), (44..47,85), (46..47,86..87), door (47,88), Treasury, door (47,93) | Giant level 2, Fear Trap (48,89) |
| B | (48..51,50..53) | no water: dig (31..39,83), (39,74..82), (40,74), then floor (41..48,73), (48..49,60..72), door (49,59), Treasury, door (49,54) | Wizard level 2, Archer level 1 |
| A | (5..8,51..54) | from (14,71) over the water to (7,61), door (7,60), Treasury, door (7,55) | Thief level 2, Dwarf level 1 |

The four 2x2 gates of the two castles, (16,38), (39,38), (16,49), (39,49), collapse in the same way but send no raid, and the two 3x1 gates (9,43..45), (47,43..45) never collapse: leave them alone. **[C]**

## The big army (what loses this level) **[C]**
Two castles stand beside the lake and wait. West (10..13,41..47): 23 heroes, level 3 to 7. East (40..46,41..47): 25 heroes, level 3 to 8.

- **The east castle marches on YOUR Heart** (and the west one on Asmodeus) as soon as **one creature of yours, an imp is enough,** steps into (25..29,25..30) or (20..34,7..25), that is Asmodeus's front door or his dungeon; or four of yours stand in one castle, (9..18,37..51) or (38..47,37..51); or at 2700 s.
- A creature of yours in (22..32,24..27) or (11..43,11..21) wakes 11 heroes of the west castle; they go for **Asmodeus**. That helps you, but he must not fall by their hand.
- **A patrol walks the hero bridge** along y 44 between x 16 and x 40 all the time: 3 Giants, 2 Wizards, a Guard (level 2 to 3) and a level 7 Dwarf. **[C]** Your bridge over the lake crosses its way: they come down it to your Heart. In game 1 all fighters at the narrow place (29,58) with bolts beat them. **[O]**
- The archers on the lake (eleven posts, level 2) come for you when one of them is hit.

So the first step into his dungeon starts a race: his Heart against yours. It is also why a base that everybody has left falls within about 90 s.

## Plan
1. **0 to 5 min:** Portal 1 and the Mistresses, Lair, Hatchery, gold at (27..34,70..74), Portal 2, imps. Then Training Room, Treasury, Library.
2. **Before 600 s:** 4 to 6 fighters and 3 imps to gate C or D, then the other one: two raids and later two bigger ones each fall away. Then B (no bridge needed), A last.
3. **Meanwhile at home:** always 3 or more fighters. The raids are small (2 to 6): meet them on your own floor, Prison ready.
4. Train to level 4 or more. Leave the rock (29,57..59) shut until the army is ready.
5. **The way:** dig (29,57..59), bridge north over the lake. **Stop the bridge and all claiming at y 31** and untag what lies beyond it, else an imp starts the race.
6. **The race:** everybody healed, fed and paid, mana 40000 or more, a guard and Thunderbolt mana for home. Then all at once: army on the last own tile, Call to Arms on his Heart (27,11), Heal under way. Nobody chases heroes. If the east castle reaches your Heart first, bring back only what can hold it. **[G]**

`level_push` drops the army at the foremost own tile and lets imps claim on: use it for step 6, not before, because its imps start the race. **[C]**

## Boxes
No tool opens one; it takes a click on your own land. Make Safe (31,96), Mana Boost (25,62) and (49,91), Increase Level (9,79) and (48,56), Heal All (46,79) and (8,57), Make Happy (7,92), secret level (11,30). **[C]**

## Seen so far
- Game 1 (30 fighters at 28 minutes, own Heart never hit): not finished. All raids beaten, gates C and D shut, bridge along x 29 to y 45 and x 31 to y 31, only the wall (27,30) left before the front Guard Room. The 500 calls were used up on single bolts, imps carried by hand and looks at the map. **So keep calls for the end: bolts only when fighters fall, no imp by hand, and begin the race at minute 20 to 22.** The bridge north can start at minute 15. **[O]**
- Fighters who were gathered for minutes went hungry and unpaid (13 unpaid, 8 hungry): let them go home between fights. **[O]**
- One loss in another playtest: the whole army went to Asmodeus with Call to Arms, few doors and traps at home, and heroes destroyed the base within about 90 s. **[O]**
