---
name: dk2-m10-campaign
description: Walkthrough of Dungeon Keeper 2 campaign level 10 (M10, start argument level10, Woodsong, "Smash") as OpenKeeper runs it: one timed plan with gold and calls, coordinates of the Hearts, Portals, gems and Hero Gates, when each hero raid comes and how to end it, what sets off the big hero army, and the race against Keeper Asmodeus. Use it to steer an M10 playtest. For general gameplay see dk2-gameplay; for the MCP calls see openkeeper-playtest.
---

# M10 (level10)

Coordinates [x, y], map 58x100, times in game seconds (4 ticks each). **[C]** read in the level data or the code, **[O]** seen in a game, **[G]** guess. The times come from the won games (23:04, 28:12, 28:40, 29:19, 31:35, 34:48).

## Goal
- Destroy the Heart of Keeper Asmodeus, middle (27,11). If **heroes** strike the last blow, you lose. **[C]**
- Your Heart is at (28,85). It falls: lost. **[C]**
- 45 minutes (2700 s). At 2695 to 2700 s every hero on the map marches. **[C]** Games that never attacked ended as a draw. **[O]**
- **The first step into his dungeon starts a race: his Heart against yours.** Everything before it is preparation, and nothing of yours may go in there early, not even an imp.

## The plan in one table
The sections below say how. "Spent / own": what the winners had spent by then and still had. **[O]**

| Time | Do | Spent / own | Calls so far |
|---|---|---|---|
| 0:00 | Tag (28,89..90) to Portal 1, (28,70..81) to Portal 2, gold (27..34,70..74). Order with `dig=true`: Lair (21..25,82..86), Hatchery (31..35,82..86), Library (21..25,76..80), Training Room (31..35,76..80) | | |
| to 5:00 | Four Mistresses are yours by 1:00. Imps up to 8 or so. Treasury (21..25,88..91), Work Shop (37..40,80..84), second Lair (15..19,82..86), Portal 2 claimed. Tunnel to the gems. Dig row 82 toward gate C | 30000 to 40000 / 1000 to 10000 | 30 to 40 |
| 7:30 | Dig and claim (29,58..59), **leave (29,57)**. Barricade on (29,59), two or three Trolls dropped into the Work Shop until it **stands** | | |
| 7:00 to 12:00 | Gate C, before 13:10 | 77000 to 85000 / 33000 to 45000 at 10:00 | 80 to 100 at 10:00 |
| 10:08 | First pay day, about 11000; 20:08 and 30:08 about 15000 each | | |
| 11:30 to 16:00 | With **20 fighters or more**: gap, archers, home to heal and eat, then the patrol | 88000 to 115000 / 43000 to 65000 at 15:00 | 160 to 200 at 15:00 |
| 15:00 to 20:00 | Bridge, cave. Everybody eats, sleeps, trains | 94000 to 135000 / 43000 to 83000 at 20:00 | 260 to 350 at 20:00 |
| 20:00 to 26:00 | Army at (17,10..12), wall, race | | 360 to 580 at the end |

- **Gold is short only until about minute 7:** 16000 at the start, and the Heart holds no more than that until a Treasury stands. A dear room gets built as soon as it can be paid, so don't order the Library (15000) before Lair and Hatchery are paid. After minute 10 gold is no problem if the gems run. Without them it runs out on pay days. **[O]**
- **Calls:** every answer shows them, `calls: 123/1500`. Three games that were ahead ended because 1500 calls were used up. **[O]** Look at every pay day. If you are over the column, wait longer and stop carrying creatures one by one: one `level_gather_fighters` moves them all. Keep 100 for the race.
- **Late** (no bridge at minute 25): leave out gate D, Prison and training, build the bridge, and begin the race before 2400 s. **[G]**

## Map
| What | Where |
|---|---|
| Portal 1 (south) | (27..29,93..95). Four neutral Mistresses, level 3, stand at (24..26,92..93) and **join by themselves** once the way there is dug **[O]** |
| Portal 2 (north) | (27..29,62..64) |
| Gems, east (47,76) | From the wall of the Training Room tag (36..45,77), then (45,76), (46,76), (47,76). **(46,77) can't be dug, (45,76) is the only way**, and without (36..39,77) no imp gets there |
| Gems, west (8,75) | From the wall of the Library tag (15..20,77), (14,77), (11..13,77), (9..11,76), (9,75), (8,75) |
| Gold | (27..34,70..74); (36..40,88..92); (16..19,88..92); (35,74..75) |
| **The gap** | rock at (29,57..59), between the lake and your base |
| Lake with archer posts | y 28 to 58; the hero bridge runs along y 44 from (18,44) to (38,44) |
| **West cave (side door)** | shore (16..17,28), floor (16..17,26..27), dig (17,24..25), floor (18,22..24), (16..18,18..21), (16,17), dig (17,10..17). Then only the reinforced wall (18,10..12) stands before his Lair (19..23,9..13), and from there the doorway (24,11), one Sentry Trap, to his Heart |
| Asmodeus | Heart (25..29,9..13), front Guard Room (26..28,27..29), traps on the front way (24..30,11..24): don't go in there |

Room places that work **[C]**: the ones in the plan, and Training Room (31..35,71..75), Treasury (15..19,88..92) once its gold is dug. **Two have impenetrable tiles:** the Treasury (21..25,88..91) gets 12 of 20 tiles, the second Lair (15..19,82..86) 16 of 25. `room_incomplete` for them is no fault, don't order again. (15..19,76..80) is all rock and free.

## What you have
From the start **[C]**: Create Imp, Thunderbolt, Heal, Possession, Sight of Evil, **Call to Arms (10000 mana)**. **Tremor** (30000 mana a cast, breaks reinforced walls) is the only new spell the Library finds here, between 300 and 475 s. After it the Warlocks upgrade the spells you have (Thunderbolt 150 to 200 damage), so they are not needed at the books in a fight. **[O]** No room has to be researched. Creatures: Bile Demon, Mistress, Warlock, Dark Elf, Troll.

Asmodeus may build nothing **[C]**: 2 Goblins, 1 Warlock, 3 Dark Elves, 4 imps, and few more later. **The heroes are the danger, not he.**

- **Fighters:** the winners had 18 to 20 at minute 10, 22 to 24 at minute 15, and attacked with 20 to 25 of level 3 on average. **[O]** Few go training by themselves: `level_gather_fighters` on a tile of the Training Room with `guard=0 researchers=true`, after a meal in the Hatchery the same way. The cap there is level 4. **[C]** The Warlocks got their levels on the lake.
- **Mana is left over from minute 12.** Never let it stand at 200000: imps, a Heal for everybody after each fight, Thunderbolts on whatever stands on your land. Keep 40000 or more for the race (winners had 37000 to 190000). **[O]**
- **Optional: Prison (21..25,70..74) and Torture Chamber (16..19,71..74).** Pick a prisoner up, drop it on a chamber tile: an archer joins after about 2 minutes, a Wizard after 4. **[O]** Most winners did without.

## Raids and gates
Nine parties from the four outer 2x2 gates, to the second in every game, then no more. **[C]** **[O]**

| From (s) | Gate | Party (levels) |
|---|---|---|
| 280 | A (6,52) | Dwarf, Wizard, Giant (1 to 2) |
| 440 | B (49,51) | Dwarf, 2 Guards (1 to 2) |
| 600 | C and D | C: Dwarf, Archer (1). D: Giant, Dwarf (1) |
| 790 | A and C | A: 2 Archers, Wizard. C: 3 Guards, Dwarf (1 to 2) |
| 1040 | D | 2 Giants, 2 Archers (2 to 3) |
| 1400 | B and C | B: Archer, 2 Giants, Thief (1 to 3). C: 2 Giants, Wizard, Archer, 2 Guards (2 to 4) |

At home 20 fighters and a few bolts beat each of them. C and D are there after a minute; D's party goes for the Work Shop. **A party with a Dwarf digs its way in:** the first of A is at your west rooms (21..27,70..77) after 100 s, that of B at (33..38,73) after 80 s. **[O]** Without one it waits for an open way. The three of A at 790 s never leave their gate, their leader is ordered against his own side. **[C]** In the race late ones, and the guards of gates still open, come in from the sides, past all your Barricades. **[O]**

**Shut gate C, before 790 s if you can and before 1400 s at the latest.** Gate D only if its ring can be yours before 1040 s (one of 15 games managed it). Leave A and B: rock and water cost more than their parties. **[O]**

A gate is shut when **all 12 tiles of the ring round it are yours**: it collapses, and its ruin shows you as owner in `level_status.rooms`. A gate that still stands can't be taken. **[C]**

| Gate | Ring | Way in | Guards |
|---|---|---|---|
| C (9,95) | (8..11,94..97) | **dig** (13..24,82); **bridge** (10..11,82), refused until (12..13,82) is yours; **claim** (7..9,82), (7,82..85), (7..10,85..86), (9,87); door (9,88), Treasury, door (9,93) | 2 Thieves level 2, Sentry Trap (11,91) |
| D (46,95) | (45..48,94..97) | **dig** (32..39,85); **bridge** (42..43,85); **claim** (44..47,85), (46..47,86..87); door (47,88), Treasury, door (47,93) | Giant level 2, Fear Trap (48,89) |

1. When the way is claimed up to the first door: `level_call_to_arms` on the tile of the Treasury beside the trap, (9,90). **Imps run away until the trap is gone**, so wait for that.
2. Banner on (9,94), three or four imps to (9,87..88). They claim ring and Treasury.
3. Take the banner down as soon as the guards lie; the fighters go home, two stay until the ring is yours. From banner to shut: 70 to 100 s in the quick games. **[O]**

The gates of the two castles send nothing: leave them alone.

## The gap (29,57): the step where most games broke
**Behind it stand 11 to 13 Elven Archers and a level 5 Wizard. They come at once.** Before you tag it:

- **20 fighters or more**, healed and fed, and 60000 mana for Heals and bolts. With 20 to 24 seven games got through, with 16 and 19 the army was lost. **[O]**
- They go **together, in one call.** Six or thirteen dropped piece by piece were all lost, and so were armies of 24 that went one by one or followed a banner over the water. **[O]**
- **The Barricade on (29,59) stands.** While `level_tile` says `blueprint: true` it is only ordered and stops nobody. Armies of 24 also got through without it, so the fighters come first and the door second.

Then drop four imps on (29,58), tag (29,57), and fight in one of two ways **[O]**:

- **On your side (no loss at the gap):** all fighters at (28,65..66). The archers walk in, the Mistresses and Trolls meet them, about 12 bolts help.
- **In the hole (45 s, four knocked out and saved):** as soon as it is open `level_gather_fighters x=29 y=57 guard=0 researchers=true`, banner (29,56), then (29,54), Heal whoever falls below half.

**Never put the banner more than three tiles beyond your own land, and never on the water:** creatures wade, and one that is knocked out in the water can't be saved. Then everybody home: heal, eat, new imps.

**Barricades.** 400 gold, 25 s of a Troll's work, in practice two to five minutes. Trolls leave the bench for Call to Arms, food and sleep; `except=["Troll"]` keeps `level_gather_fighters` off them, and `workshop` in `level_summary` says why nobody works. **A Barricade that stands stops your own creatures too [C]:** from beyond (29,59) nobody walks home to eat or sleep, and no imp gets there. Carry them: fighters with `level_gather_fighters` onto Hatchery or Lair, imps with `level_pick_up ids=[..]` and `level_drop`. Archers shoot over it.

## Lake and bridge
1. (29,45..52), one order. Whole army onto it with `level_gather_fighters`, banner no farther than (29,47).
2. **The patrol** walks the hero bridge along y 44: 3 Giants, 2 Wizards, a Guard, a level 7 Dwarf. **[C]** They come to you one by one. Gather again every 10 to 15 s, Heals, up to 14 bolts on those who step on your bridge: 70 to 125 s, no more than a few knocked out. **[O]**
3. Four imps on (29,45): they claim the hero bridge tile (29,44).
4. (29,42..43), (27..28,42), (27,31..41), (17..26,31), (16..17,29..30). **A piece is refused until the one before it stands.** 37 tiles of Wooden Bridge, 7400 gold. A piece takes 5 to 35 s, all of them 50 to 145 s: the fights take the time, not the bridge. **[O]**

Stay off (28..30,37..38), hero doors and an archer post. `army_coming` leaves out the patrol and the castles on their rounds: when it comes, it means you. **[C]**

## What sets off the big army **[C]**
Two castles wait beside the lake. West (10..13,41..47): 23 heroes, level 3 to 7. East (40..46,41..47): 25 heroes, level 3 to 8.

- **The east castle marches on YOUR Heart**, the west one on Asmodeus, as soon as **one creature of yours, an imp is enough,** steps into (25..29,25..30) or (20..34,7..25); or four of yours stand in one castle, (9..18,37..51) or (38..47,37..51); or at 2700 s.
- One of yours in (22..32,24..27) or (11..43,11..21), so also in the cave, wakes 11 of the west castle. They go for Asmodeus and may come through the cave behind you. From there on don't wait.
- By accident: imps who claim along the hero bridge into a castle (one winner sold (22..23,44) and (33..34,44) against that), a tag beyond the wall, `level_push` before you are ready.

## Cave
Four imps on (17,26), tag (17,24..25), then (17,10..17). `level_dig_path` names another way that works too, by (18,25..26). Stop at (17,10..12): the wall comes last. When the cave is claimed and nobody is left to come, you can order Barricades on (28,66), (28,67), (28,68), in this order. **They shut Portal 2 off from your base**: who comes out of it after that has to be carried. **[C]**

## The race
Ready when: 20 fighters or more, all healed, fed and paid, and 40000 mana. **Don't wait for the Barricades:** in set-up tests your Heart fell 160 s after the first step into his Lair with none, 196 s with four; the winners had none, one, two and four. **[O]**

The winners needed 115 to 160 s from the open wall. With 20 at it his Heart falls 55 to 110 s after the first blow.

1. Whole army to (17,10..12) with `level_gather_fighters guard=0 researchers=true`. Everybody comes: two guards at home change nothing.
2. Four or more imps on the wall (18,11): 32 to 44 s, with two imps 59 s. Tremor on it is the other way.
3. Open: `level_push x=27 y=11 guard=0 researchers=0 keepGoing=true`. It puts the banner first on those in the Lair, then on (26,11), 1 tile from his Heart. **While anyone defends the Lair don't set the banner on the Heart yourself:** nobody fights farther than 5 tiles from it, and 13 fighters fell like that without a blow. **[O]**
4. **Without `keepGoing=true` the push ends and takes the banner down when your Heart is hit. [C]** **[O]** If a push has ended or says "no open way seen", at once `level_call_to_arms x=26 y=11`.
5. Short waits (10 s), both Hearts each time. Heal the most hurt of yours, bolt the heroes at your Heart if mana is left. The box Increase Level (see below), opened now, healed all. **[O]**
6. **Nobody goes home.** One player carried 11 fighters back and lost with his Heart at 8708. If they queue at the hole, take your imps away from it and tag (18,10) and (18,12) as well. **[G]**

## Boxes
`level_open_box` works once the tile is yours. Imps also carry a box from your land into your Library; `level_status.boxes` says where it lies. **[C]** **[O]**

- Easy: Mana Boost (25,62), one bridge tile (26,62) from Portal 2. Make Safe (31,96).
- Increase Level (9,79): bridge (11,79..81), dig (10,79). Keep it for the race.
- With gate C: Make Happy (7,92). With gate D: Mana Boost (49,91), and Heal All (46,79) by the bridge (48,79..81), dig (47,79).
- With gates A and B: Heal All (8,57), Increase Level (48,56). Secret level: (11,30).

## What lost games teach
- Never attacked, 145000 to 200000 mana unused: five draws. Go when the table says so.
- Attacked with 11 or 15 fighters: lost. By his front door: the army died on the traps.
- Fighters held together for minutes go hungry and unpaid. Between two fights let them go home.
