---
name: dk2-m11-campaign
description: Walkthrough of Dungeon Keeper 2 campaign level 11, north start (M11C, start argument level11C, Sparklydell, "Siege") as OpenKeeper runs it: coordinates of the five Hearts, Portals, boxes and lava crossings, the opening that takes Keeper Morgana at 4 minutes and Belial at 13, the neutral level 10 Salamander, and what the rivals do. Use it to steer an M11 playtest. For general gameplay see dk2-gameplay; for the MCP calls see openkeeper-playtest.
---

# M11, north start (level11C)

Coordinates [x, y], times in game seconds (4 ticks each). **[C]** read in the level data or the code, **[O]** seen in a game or a scripted run, **[G]** guess. After level 10 the campaign map offers three starts: south = 11A, middle = 11B, north = 11C. This is 11C; the Hearts are in the same places in all three, only your own changes. **[C]**

## Goal
- All four rival Hearts destroyed, no matter by whom. **[C]** Yours destroyed: lost. **[C]**
- When any two rivals are dead, the last two become allies and each gets two strong creatures: Belial two (level 3 and 4), Kronos (5 and 6), Morgana (1 and 2), Raksha two Mistresses (4 and 2). Two creatures of yours within (59..63,21..25), Raksha's Heart, bring Raksha two more (3 and 2). **[C]**

## The Hearts
| Keeper | Heart | At the start |
|---|---|---|
| **You** (3) | (57,43) | Salamanders level 2, 3 and 4, Mistresses 2 and 3, 4 imps, 15000 gold, **no Portal** |
| Morgana (6) | (65,35) | 4 imps, no fighter: first |
| Belial (4) | (38,34) | 4 imps, no Treasury or Hatchery of his own to build; 5 Salamanders of level 1 at 300 s |
| Raksha (7) | (61,23) | 2 Warlocks, builds only bridges, but 24 traps and 23 doors; about 10 fighters of level 1 to 2 at 350 s, 15 at 670 s |
| Kronos (5) | (14,24) | nothing; about 6 fighters of level 1 at 350 s, 12 of level 2 to 3 at 900 s |

You have from the start every room but Combat Pit, Graveyard and Temple; Create Imp, Thunderbolt (6000 mana), **Heal (5000)**, Possession, Sight of Evil (5000), **Call to Arms (10000)**, Tremor (30000). **[C]** Mana grows to 40000 by itself, gold stops at 16000, the room in your Heart: spend it, or order a Treasury. **[O]**

## Map
| What | Where |
|---|---|
| Portals | Morgana's (72..74,34..36), Belial's (34..36,40..42), Kronos' (13..15,18..20), Raksha's (43..45,13..15); neutral (72..74,15..17) and (29..31,8..10) |
| **Neutral Salamander, level 10** | (81,18), on the lava east of the neutral Portal |
| Gold | (58..62,31), (59..61,32), (51..53,31..33), (67..72,28..31), (75..77,20..26), (43..45,43) |
| Gems | (85,30): from (79,28) dig (79,25..27), (80..84,25), (84,26..29) |
| Boxes | Mana Boost (80,29) and Receive Imps (77,30): lava, bridge (77,29..30) or (79..80,29) from the tunnel along y 28. Increase Level (51,35): dig (54,35), bridge (51..53,35) |

Between you and everybody lies lava. Stone Bridge 500 gold a tile. A bridge is only taken when it begins beside land that is yours already.
- **To Morgana:** dig (60,43)..(64,43) and (64,41..42), bridge (64,39..40), wall (64,38).
- **To Belial:** dig (48,43), bridge (46..47,43), gold (43..45,43), floor (43,41..42), (42,40..41), (41,40), rock (40,40); his corridor (39,37..40) leads to his Heart.
- **To the neutral Portal and the Salamander, from Morgana's land:** (67..68,32), (68..70,31), (70,28..30), (71..75,28), (75,18..27), 23 tiles, no lava.
- **To Raksha:** from Morgana's land dig (61,31..32), bridge (61,27..30), wall (61,26): **her Heart is 3 open steps behind it. [O]** It is open both ways: at 670 s her army came over it and destroyed the base, at 1450 s it won the level. Bridge early if you like, **the wall only when you attack.** The other way, over her bridge (69..70,16) at the neutral Portal, ends at a door (64,23) with 8000 health.
- **To Kronos:** from Belial's land (23..28,33), (23,26..32), (17..22,26), no lava.

## Opening (scripted, seeds 1 and 2) [O]
Do these and nothing else for the first 100 s: every other tag takes imps from the wall.
1. **0 s:** `level_tag_tiles` (60,43,64,43) and (64,41,64,42).
2. **When (64,41) is yours, about 50 s:** `level_build_room type="Stone Bridge" x1=64 y1=39 x2=64 y2=40`, as soon as (64,39) is yours tag (64,38). The wall takes four imps 45 s.
3. **When (64,38) is open, about 100 s:** `level_push x=65 y=35 guard=0`. Her Heart falls at 240 to 290 s, nobody dies. **Order the Lair of step 4 in the same minute:** the Mistresses are unhappy without a bed from 160 to 195 s on, and in game 3 (Lair only at 382 s) one deserted at 325 s and knocked out two Salamanders. **[O]**
4. **Then at once:** Lair (62,42,65,45) `dig=true`, Hatchery (49,41,51,45) `dig=true`, two Create Imps. The imps claim the ruin (until about 335 s), then her Lair, Training Room, Library and **her Portal by about 380 s**: from then on creatures come. Does the claiming stop at (68..71,35), drop two or three imps on (68,35). **[O]**
5. **As soon as the ruin is yours (337 s):** tag the way to the neutral Portal, all five pieces. **The level 10 Salamander joins you at 440 to 480 s**, as soon as the imps are in the upper part of the tunnel, no bridge needed. The Portal is yours at 500 to 525 s. At the same time (48,43), the bridge (46..47,43), the gold (43..45,43).
6. **When the Salamander is there:** tag (40,40), `level_push x=38 y=34 guard=0` with all six, mana for Heal: one on each fighter below half its health, that is what decides it. In scripted runs his Heart fell at 769, 909, 1065 and 1097 s and twice it still stood at the end (900 and 1080 s): when the push ends, heal, feed and go again at once, he has only imps left.
   - **Before the push:** all healed and fed, 15000 mana or more (three Heals), (43..45,43) and (43,41..42), (42,40..41), (41,40) claimed, so that it needs 30 s and not two minutes.
   - **Never set the banner on his Heart by hand** while his fighters live: game 2 did it at 625 s with 7000 mana left, the eight walked into his Lair without hitting back and all fell, the level 10 Salamander too (9000 health in 30 s). `level_push` alone goes from enemy to enemy. **[O]**
   - Belial grows fastest when he is left alone: 16 fighters at 2300 s that beat 15 of level 1 to 7 twice in the one-tile corridor (39,37..40). **He falls before 900 s or he costs the level. [O]**

Without the Salamander the five were beaten at Belial's twice in three runs (push at 295 to 320 s).

Attacking Morgana and Belial at the same time held up the wall to 213 s and lost the game. **[O]**

## Afterwards
**After Belial wait and build up, this is where game 3 lost a won game.** 3 to 4 minutes of food, bed and Training Room, two Training Rooms, new ones of level 1 stay in them. Kronos' army comes to Belial's Heart while it falls: fight it there with Heals, all in one place. Then the next Heart with **18 or more fit fighters of level 2 and up in one group**, never five at a time.
- **Rooms:** Training Room (69..73,41..45), all rock, joined by (67..68,43), and the ground round Morgana's Portal need no bridge; (62,47,66,51) lies behind the lava y 46. A second Hatchery before 20 creatures.
- Create Imp is refused on the inner tiles of your Heart, (55,41) takes it. **[O]**
- **Raksha gets the strongest** (level 3 to 4 at 900 s) and sends imps and Skeletons over her bridge (69..70,16) to the neutral Portal: that Portal and the bridge changed hands every minute from 770 s on and cost about 10 imps. A Barricade or door on (71,16) and two fighters there. **[O]**
- **Kronos attacks Belial by himself** from about 760 s, with Call to Arms. **[O]** The rivals wear each other down.
- **Then Kronos over land** with 18 or more: he fell 170 s after the push began. **Raksha last:** gather everybody on Morgana's land, let her army come and beat it there, then open the wall (61,26) and set the banner on (61,25) or `level_push x=61 y=23` once the wall is open: 90 s. **[O]**

- **Raksha is open when her army lies knocked out at (69,22)** after a raid on the neutral Portal: at 1060 s one imp was at home, and she fell to 10 fighters of level 1 to 3 with the bridge (61,27..30). Look there after each raid. **[O]**
- To Kronos from Raksha's land: along y 23 to (23,25), one Reinforced Wall (17,24). **[O]**
- Keep Lair, Hatchery and Training Room close together: after a fight 20 of 22 walked to food and bed for two minutes, only then did they train. **[O]**
- Mana above 40000 is Thunderbolts not cast: bring his fighters down on your own land first.

- Kronos and Raksha take prisoners: who falls on their land is lost. **[O]**

## Seen so far
- **Game 3: LOST at 1678 s [O]**, 417 calls: Morgana 290 s, push on Belial 538 with the level 10 Salamander and four more, his fighters all down by 705, his Heart 1040; then small groups at Kronos 1215 to 1450 (about 10 lost), the wall (61,26) opened at 1545 with five weak fighters: Raksha's 19 came over the bridge and our Heart fell. 14000 gold and 73000 mana idle.
- **Game 2: not won, 45 minutes used up [O]**, 917 calls: Morgana 237 s, all lost at Belial's 625 to 660 s, Raksha 1380, Kronos 2277, Belial never.
- **Game 1: WON at 1566 s [O]**, 313 calls, own Heart never hit. Morgana 241 s, Salamander 450, push on Belial 595 with 9 fighters, down 885; three boxes 1035 to 1055; push on Kronos 1055 with 18 to 22, down 1231; push on Raksha 1405 with 23, her army beaten at (69..70,16) by 1440, wall (61,26) open 1445, her Heart hit from 1490, down 1566. 64000 gold and 60000 mana were left over: it can go faster.
- Where time went: 145 s between the Salamander and the push on Belial, because (43..45,43) and (40,40) were not dug yet; 170 s between Belial and Kronos, 175 s between Kronos and Raksha for training.
