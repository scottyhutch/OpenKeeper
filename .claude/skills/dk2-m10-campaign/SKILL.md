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
| **West cave (side door)** | shore (16..17,28), floor (16..17,26..27), dig (17,24..25), floor (18,22..24), (16..18,18..21), (16,17), dig (17,10..17). Then only the reinforced wall (18,10..12) stands before his Lair (19..23,9..13), and from there the doorway (24,11), one Sentry Trap, to his Heart. In the cave 2 Goblins, 1 Warlock near (13,15) |
| East cave | the same mirrored: shore (35..36,28), dig (36,25..26), cave to (38,11), dig (37,11), wall (36,11), Hatchery, doorway (30,11) |
| Asmodeus | Heart (25..29,9..13), front Guard Room (26..28,27..29), traps on the front way (24..30,11..24) |

Everything between x 14 and x 40, y 66 and y 90 is diggable rock: room for all rooms. The outer sides are impenetrable.

## What you have
All of it from the start, nothing to research first **[C]**: Create Imp, Thunderbolt, Heal, Possession, Sight of Evil, **Call to Arms (10000 mana)**. **Tremor is the first thing your Library finds** (1000 points; 30000 mana a cast): it breaks reinforced walls. **[C]** The other spells never come. Rooms: Lair, Hatchery, Library, Training Room, Treasury, Work Shop, Casino, Guard Room, Prison, Torture Chamber, both bridges. Doors: Wooden, Braced, Barricade. Traps: Gas, Sentry, Alarm, Fear, Spike, Guard Post. Creatures: Bile Demon, Mistress, Warlock, Dark Elf, Troll.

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

**Shutting a gate:** own all 12 tiles of the ring round it. The gate then collapses and its raids stop for good. **[C]** The ruin stays on the map and in `level_status.rooms`; **that it now belongs to you is the sign that it has collapsed** (a standing gate can't be taken). Seen twice **[O]**: C shut at 1065 s, its party of 1400 s (the strongest of all) did not come; in game 2 C shut at 645 s and neither 790 nor 1400 came, D shut at 1030 s and the 1040 party did not come, while open B sent its party at 1400 to the second. Shut C first: it has the most to send. D after 1040 s, A after 790 s and B after 1400 s are not worth it any more.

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

The caves west (x up to 19) and east (x from 35) lie outside the first area. **[C]** So the race begins only with the first step into his Lair, 10 tiles from his Heart.

So the first step into his dungeon starts a race: his Heart against yours. In game 2 it began at about 1800 s; 34 heroes stood at our Heart 75 s later and it fell 70 s after that. **[O]** **They wade: water stops nobody, and selling the bridge did not hold them. [O]**

**The lock:** the only way from the lake to your base is the gap (29,57..59); (29,58) has impenetrable rock on both sides, not even a Dwarf gets round it. **[C]** **Barricades, not Braced Doors [O]:** measured from the first step into his Lair to the fall of your Heart, with nobody at home:

| In the way | Your Heart is hit | It falls |
|---|---|---|
| nothing | 64 s | 160 s |
| 4 Braced Doors, locked | 104 s | 166 s |
| **4 Barricades** | 146 s | **196 s** |
| 10 / 18 Barricades | 148 / 134 s | 204 / 214 s |

A Barricade (400 gold) takes a Troll 25 s to make, a Braced Door 100 s. **[C]** In games 4 and 5 the Braced Doors at the gap were ordered and never finished: the Trolls were with the army, and **under Call to Arms nobody works at the bench.** **[O]** So two or three Trolls stay in the Work Shop until all stand. Nobody passes a Barricade, yours neither: imps and fighters go beyond it by hand. The Dwarves of the raids dig into the west side of the base as well (19,78). **[O]**

## Plan
1. **0 to 5 min:** Portal 1 and the Mistresses, Lair, Hatchery, gold at (27..34,70..74), Portal 2, imps, **Library** (Tremor), Training Room, Treasury. Then the **Work Shop by minute 8 with two or three Trolls dropped into it**. 20 creatures by minute 15 were normal. **[O]**
2. **By 645 s, seen, so begin by 550 s** (nobody can be dropped on the heroes' floor round a gate, imps have to walk in and claim for minutes): Call to Arms on the Treasury of gate C to break its doors, imps behind to claim the ring. D the same way before 1040 s. Leave A and B: their parties fall at home.
3. **From minute 9 or 10, the gap without ever opening the base [O, set-up test]:** dig and claim (29,58) and (29,59), **leave the rock (29,57)**. Barricade on (29,59), wait until it stands (`level_tile` shows its health). Then drop four imps on (29,58) and tag (29,57): the rock falls within seconds and they claim out to (29,55), there the archers shoot them: bolts on those first, then new imps, on to (29,53). Whoever opens the gap first has 8 to 12 archers and a Wizard in the base within seconds. **[O]** The archers shoot over the water, where melee does not get at them: don't stand around at (29,50..56). **[O]**
4. **Bridge**, each piece one order, fighters dropped beside the imps first where heroes stand: (29,45..52); then the hero bridge (29,44) has to be claimed by imps, so beat the patrol there (easiest from your own finished bridge piece: whole army, banner on it, ten bolts, they come one by one **[O]**); (29,42..43); (27..28,42); (27,31..41); (17..26,31); (16..17,29..30). About 40 tiles, 8000 gold; a piece is refused until the one before it stands. Stay off (28..30,37..38), hero doors and an archer post, where game 2 lost five minutes. The lake took both games 10 minutes: **begin early, and bring 10 or more fighters and bolts for the patrol and the archers.** **[O]**
5. **Cave:** dig (17,24..25), then (17,10..17). North of y 22 the 11 of the west castle wake and march on Asmodeus: from here on do not stop.
   **When the cave is claimed: three more Barricades on (28,66), (28,67), (28,68)** (not earlier, they shut Portal 2 off from your rooms).
6. **The race: you have about 160 s from the first step into his Lair, 195 s with four Barricades.** Game 4 needed 115, game 5 would have needed 230 with 21 fighters of level 2 to 3, half of them hungry: 72 s until the first blow on his Heart instead of 34. Everybody healed, fed and paid, mana 60000 or more, all Barricades up. A few guards at home change nothing, take everybody. Gather the whole army at (17,10..12) **before** the wall opens. Then imps on the wall (18,11) (25 s in game 3) or Tremor, and `level_push x=27 y=11 guard=0`: it leads the army with the Call to Arms banner, first into the Lair, then to his Heart, and claims behind it. **Never set the banner on his Heart yourself while anyone defends the Lair:** nobody fights farther than 5 tiles from it, and the Heart is 7 tiles from the Lair. In game 3 the 15 fighters stood in the Lair like that, and 13 fell there without hitting back. Without `level_push`: banner on (21,10) until all there lie, then on (27,11). **[C]** **[O]** Heal under way. Nobody chases heroes.
   - **What it takes, from set-up tests [O]:** 12 fighters of level 2 from (17,11) with the banner on (27,11): the Heart fell after 180 to 190 s, first hit after 45 s. 12 of level 4 already standing in the Lair: 120 to 130 s. That was with the few defenders of the level's start. With 8 more of level 5 in the Lair, 20 of level 4 win in 172 s (banner Lair, then Heart) or 182 s (`level_push`), and 12 of level 4 do not win at all: **bring 20.** The big army needs 75 to 125 s to your Heart and 65 to 70 s to destroy it. So with 20 of level 4 and doors that hold it should be won. **[G]**
 In game 2 the army went in by his front door, unhealed, and died on the traps there: don't. **[O]**

`level_push` drops the army at the foremost own tile and lets imps claim on: use it for step 6, not before, because its imps start the race. **[C]**

## Boxes
`level_open_box`, once the tile is your own. Make Safe (31,96), The imps carry a box on your land into your Library, `level_status.boxes` says where it lies then; Mana Boost (49,91) and Make Happy (7,92) come with the gates D and C. **[O]** Mana Boost (25,62) and (49,91), Increase Level (9,79) (behind water: rock on three sides, bridge (11,79..81) and claim (10,79)) and (48,56), Heal All (46,79) and (8,57), Make Happy (7,92), secret level (11,30). **[C]**

## Seen so far
- **Game 6: WON at 1720 s, safely [O]:** his Heart fell 130 s after the wall opened, ours still had 99313 with 45 heroes on the way, two of four Barricades standing. 579 calls. 23 fighters of level 3.1 on average (11 Warlocks 2 to 5, 3 Mistresses 4, 5 Trolls 2, 3 Bile Demons 1). Rooms as in game 4.
  - Times: Barricade (29,59) ordered 665, up 740, before the gap was opened; gate C shut only 1085, D never (both parties beaten); patrol beaten on the bridge 1225 to 1305; bridge done 1375; cave claimed 1505; the other three Barricades up 1565; army at (17,13) 1570, wall open 1590, `level_push`, Lair clear about 1630, first blow about 1645.
  - 11 Warlocks stood idle at (19..20,11) for 30 s because the banner had been moved to (27,11) by hand: **leave it at (26,11), where the push puts it, or set it on (25,10).**
- **Game 5: 1000 calls used up at 1996 s, the race nearly lost** (his Heart 37438, ours 26860). C shut 800, D 875, gap opened before the doors stood, 4 minutes and several fighters lost to the archers, cave 1776, wall open 1836, first blow 1908. **[O]**
- **Game 4: WON at 1895 s [O]**, with 20 fighters, mostly level 3 and 9 of level 4 (Mistresses, Warlocks, Trolls, Bile Demons), against 9 defenders in the Lair.
  - Rooms, all with `dig=true`: Lair (21..25,82..86) and (15..19,82..86), Hatchery (31..35,82..86), Library (21..25,76..80), Training Room (31..35,76..80) and (31..35,71..75), Treasury (21..25,88..91), Work Shop (37..40,80..84). The first four, the Portals and the gold were ordered in the first minute.
  - Times: C shut 780, D 1000, bridge 1040 to 1420, patrol beaten 1150 to 1250 with 24 fighters and 10 bolts, cave claimed 1500, army healed and gathered at (17,12..14) 1760, wall open 1780 with six imps on it, `level_push x=27 y=11 guard=4`, Lair clear 1810, first hit on his Heart 1815, down 1895.
  - It was close: 28 heroes stood at our Heart in that second. Only two doors were up and 4 minutes were lost after the cave was ready. **Better: Barricades, and go as soon as cave and army are ready.**
- Game 3: lost at 1390 s, the closest: bridge 660 to 900 s, cave claimed at 1016 s, wall open at 1190 s, his Heart down to 71715 when ours fell. 15 fighters of level 1 to 6, two doors, three guards; gates C and D left open. His Heart began to fall only when the banner was taken down and the last fighters were free to fight. **[O]**
- Game 2: lost at 1946 s. C and D shut in time, 34 creatures at 880 s, but the lake took until 1660 s, then the front door. No guard stayed at home, mana was spent. **[O]**
- Game 1 (30 fighters at 28 minutes, own Heart never hit): not finished. All raids beaten, gates C and D shut, bridge along x 29 to y 45 and x 31 to y 31, only the wall (27,30) left before the front Guard Room. The 500 calls were used up on single bolts, imps carried by hand and looks at the map. **So keep calls for the end: bolts only when fighters fall, no imp by hand, and begin the race at minute 20 to 22.** The bridge north can start at minute 15. **[O]**
- **They do not train by themselves:** the Training Room stood empty for long, fighters had to be dropped into it, in rounds from minute 12 on. **One call does it for all: `level_gather_fighters` with a tile of the Training Room, `guard=0`** (a room of 5x5 has only 10 places: two rooms), and the same with a tile of the Hatchery before it: hungry ones walk off to eat at once, 17 of 21 did in game 5. Level 1 to 2 takes about 3 minutes with a meal between, so the levels come from many rounds and from the raids. **[O]**
- Fighters who were gathered for minutes went hungry and unpaid (13 unpaid, 8 hungry): let them go home between fights. **[O]**
- One loss in another playtest: the whole army went to Asmodeus with Call to Arms, few doors and traps at home, and heroes destroyed the base within about 90 s. **[O]**
