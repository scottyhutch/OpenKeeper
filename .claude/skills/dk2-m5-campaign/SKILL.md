---
name: dk2-m5-campaign
description: Strategy blueprint for Dungeon Keeper 2 campaign level 5 (M5, start argument level5) from a game a human player won: where Heart, Portal and rooms went, bridges, Sentry Traps and door, how Skeletons were used against the Fear Traps, and the win (killing the Portal Gem carrier). Big picture to adapt, not a click script. For general gameplay see dk2-gameplay; for the MCP calls see openkeeper-playtest.
---

# M5 blueprint (level5), from a winning run of a human player

Recorded in playtests of a development build of OpenKeeper; the current game can differ in details, so check the live state.

**[O]** observed in that run unless tagged; **[O-failed]** from a failed agent run. Coordinates `[x, y]`, game seconds. The run took 1375 s. Adapt it, check the live state first.

## Map

- Our Heart x 14–18, y 23–27. Portal x 15–17, y 19–21 (entrance [16,20]), neutral, ours by about 400 s at the latest (first creature at 264 s).
- We are player 3, the enemy player 1. Open ground needs bridges (water or lava not recorded **[?]**). Corridors run from the base north (to [21,14]), east (row y 14 toward x 30–39) and south (x 17, y 39–47).
- Enemy side: Hero Gate rooms at [4,19–21], [35,31–33], [29,41–43], a room at [38–39,12–13], two doors at [39,48], [42,48]. **Fear Traps** at [30,14], [31,14] (on the route east), [30,11], [31,11]; other traps at [34,14], [34,11], [24,34], [25,36].
- Enemy-owned at the start: a Prison x 22–26, y 41–43 and wooden bridge pieces at [17,39–40], [19–21,42]; claiming their tiles (about 440–460 s) makes them ours.
- Hero waves from about 380 s.
- Available: all basic rooms incl. Guard Room, Wooden Bridge, Prison; Sentry Trap, Wooden Door, Create Imp. A second research (Thunderbolt-like) never finished **[?]**.

## Room layout

Rooms sit tight around the Heart on the west and south, away from the enemy in the north-east.

| Room | Tiles | Built |
|---|---|---|
| Lair | x 10–12, y 23–27 (+ [10,24–27]) | 75–110 s, grown until 874 s |
| Hatchery | x 10–12, y 29–31; later x 17–18, y 37–38 and x 20–21, y 22–23 | 108–155 s; 533 s; 640 s |
| Training Room | x 14–18, y 29–32 | 166 s, grown until 867 s |
| Library | x 11–14, y 34–36 | 237 s |
| Workshop | x 5–8, y 29–32 | 362–383 s |
| Guard Room east | x 20–21, y 19–21 | 504 s |
| Guard Room north | x 20–21, y 14–15 | 742 s |
| Wooden Bridge | x 21, y 16–18; x 17, y 44–45 and [18,45]; row 14, x 23–28; [15,47] | 650–1145 s |
| Prison | x 22–26, y 41–43 (captured) | ~450 s |

Guard Rooms sit where the corridors enter the base, so enemies meet guards and traps first. No Treasury was built and gold sat at the Heart cap of 16 000 from about 714 s: build one. **[G]** Several rooms in the table are smaller than 4x4 (Lair, Hatcheries, Library, Guard Rooms): that is what was built in that game, not advice. Build rooms of at least 4x4 (house rule).

## Phases

1. **0–250 s:** claim the Portal. Do **not** dig a ring around the Heart, tag only the room rectangles and paths. Lair, Hatchery, Training Room, Library. Create Imp once early (193 s).
2. **250–450 s:** Workshop (needed for traps and doors). Warlock first at 264 s, Troll 384 s, Dark Elf 534 s. Gold 12 900 at 234 s, 1000 after the builds.
3. **450–750 s:** capture the Prison and the southern bridge pieces; five Create Imp at 663 s (9 imps); Guard Rooms; north bridge. Army: 3 Warlocks, 3 Trolls, 1–2 Dark Elves.
4. **750–1000 s:** Wooden Door [18,20] (764 s); Sentry Traps [19,14], [20,16], later [16,38]. More Hatchery and Lair. Explore north-east (tag [26–29,2–5]).
5. **940–1375 s:** bridge along row 14, tag [30–33,12–15] (1220 s), push to the enemy room [32–34,12–13]. Traps ordered at [28,14], [29,14] were never built: check the crates.
6. **Win:** the Portal Gem carrier "Sotto" (10 500 HP, out to kill us) at [33,13] had 664 HP at 1365 s; the game was won at 1375 s. **Aim the army at him, not at the gates.**

## Skeletons as assault group

- From the Prison: enemy heroes knocked out at home rose as Skeletons at 684, 794 and 1235 s (3 = the capacity). No prisoners, no Skeletons.
- Picked up and dropped ahead of the army: [22,14] 935 s, [28,14] 1038 s, [31,14] 1267 s, [32,13] 1309 and 1340 s, re-placed every 30–100 s. Not used for defence.
- **They break the Fear Traps:** after the drop at [28,14] the traps at [30,14] and [31,14] fell at 1055 and 1065 s; other creatures flee. Without Skeletons, wait and imprison more heroes.

## Army, gold, imps

- **Winning troop (15):** 3 Warlocks (levels 3–5), 6 Dark Elves (1–3), 3 Trolls (2–3), 3 Skeletons (1–2), dropped at [32,13], Skeletons first, and dropped there again during the fight.
- **Failed troop (15, similar levels, no Skeletons, each dropped once):** all unconscious within 65 s, the carrier still above 5000 HP. **[O-failed]** Which difference decided is open **[?]**.
- **Wages** (per pay day, level 1): Warlock and Dark Elf 600, Troll 500, +5 % per level; the bill grew from 5360 (~860 s) to about 7600. Building cost about 50 000 in total. The failed run hit 0 gold when a pay day and a 6900 build came together. Keep the next pay day in reserve and keep imps mining (15 creatures need 13–16 gold per second).
- **Imps** cost mana, not gold, and draw no wage. About 5 early, up to 9 for heavy digging; late about 5 were left and it was still won. Imps and creatures were moved by hand constantly (about 100 pick-ups after 600 s): check idle workers every minute.
