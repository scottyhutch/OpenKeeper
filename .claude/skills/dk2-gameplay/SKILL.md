---
name: dk2-gameplay
description: Gameplay cheat sheet for Dungeon Keeper 2 as OpenKeeper plays it: digging, gold, mana, rooms, creatures, combat, prisoners and winning. Use it to understand what a playtest should do and why, not how to drive the MCP (that is openkeeper-playtest).
---

# Dungeon Keeper 2: gameplay cheat sheet

How the game plays. MCP calls and waiting: `openkeeper-playtest`. **Every tool with its arguments: [MCP cheat sheet](../openkeeper-playtest/mcp-cheatsheet.md)**; read it before the first move. Level walkthroughs: `dk2-m1-campaign` to `dk2-m12-campaign`.

Tags: **[C]** read in the game code, **[O]** seen in playtests or in games a human played, **[G]** general DK2 knowledge or a guess (not verified here), **[?]** unverified. **(house rule)** is a playing rule that has proven itself.

These notes were written against a development build of OpenKeeper. The current game can differ in details: what you observe wins.

## Basic loop

1. **Dig.** Tag solid tiles (rock, gold, walls); imps do the work. Our own reinforced walls must be dug too. **[O]**
2. **Claim.** Digging next to your land claims the freed tiles. Rooms need claimed floor.
3. **Gold** is dug from gold seams and carried home by imps.
4. **Rooms** need claimed floor and gold; imps build them. Start: Treasury if needed, Lair, Hatchery.
5. **Creatures.** Imps are workers. Fighters come through the Portal. Dwarves and the Lord of the Land are enemies.
6. **The hand** picks up creatures and drops them: fighters only on your own claimed land, imps also on unclaimed floor (never rock, water, lava or a door). **[C]** A pick-up and drop also wakes an idle imp. Never drop an imp on the middle tile of your own Dungeon Heart: it is destroyed and turned back into mana. **[C]**

Read every speech and message as it comes (`level_events`) and act on it before the next step; a missed hint costs more time than checking.

**Unknown level, in short** (a guide for the level or a speech wins over this; steps overlap):

- **First:** read the speeches for the goal, look at `level_status` and the map, then claim the Portal and build Lair and Hatchery. Plan the room layout now.
- **Then:** gold and a Treasury, Training Room and Library early (training and research take long), more fighters, save mana, scout where the enemy sits and which way leads there.
- **Last:** compare strength, claim toward the target, heal, gather the army and attack; then check `level_status.result`.

**Often forgotten (house rules), check these before every bigger step:**

- **Call to Arms** to push through, alone or after a drop ("Defence and combat", 4).
- **Several troops of the right size** instead of the whole army everywhere (3).
- **Strong enemies into the Prison and Torture Chamber**: your army grows past the Portal limit ("Converting prisoners").
- **Doors, barricades and Sentry Traps** where attacks keep coming ("Doors, traps, training and guards").
- **Tremor** against reinforced walls ("Casting spells").
- **Damaged rooms:** regularly, and after every raid, compare the tile counts in `level_summary.rooms` with what you ordered and order the missing tiles again. Tiles are also skipped silently when gold runs out. **[O]**

## Digging

- **Every target needs an open path.** A tagged tile is worked only if imps can walk to it over open or dug tiles. Read its neighbours and tag the whole chain from our side first. `level_dig_path` and `level_can_dig` tell. **[O]**
- **Impenetrable Rock** can't be dug: find another route. **[O]**
- **Tag a whole area in one call**, not tile by tile. For flashing targets take the area from `level_status.flashedTiles` (house rule). If no tile of it touches our land, tag the way there in the same go. **[O]**
- **Nothing named?** Targets usually sit next to what we own or just dug; search with `level_map` filters.
- **Idle imps** can stand for minutes while tagged tiles are reachable: check the path, then pick one up and drop it on our floor next to the work, imp by imp. **[O]** Imps flee when an enemy is near.
- **Shuttling imps** look busy but get nothing done: the same imps keep walking with gold while the Treasury is nearly full, and each delivers only a few coins. Compare two `level_creatures` lists some 100 ticks apart. Remedy: enlarge the Treasury early or spend gold. **[O]**
- **Gold:** `level_map {"has":"gold","near":[x,y]}`. Enemy-owned gold can be dug too. Dig near gold first, in small batches. Digging far into enemy land opens ways for their creatures. **[G]**

## Claiming floor

- Imps claim by themselves, but only floor they can walk to that touches your land, so your border grows tile by tile. To steer it, pick up an imp and drop it on the floor just outside your border where you want to go. **[C]**
- **Time for one new imp and one tile, without walking:** nobody's floor about 2 s (8 ticks), enemy or hero floor about 8 s (32 ticks), because it is worn down first. Higher imps are faster, several imps share the tiles. **[C]**
- So a body 4 tiles off your land is about 10 s of claiming away on nobody's floor, but about 40 s on enemy floor, and it dies after 60 s: send 2 or 3 imps at once.

## Casting spells

- **One tool for every spell but one:** `level_cast_spell {"spell":"<name>", ...}` with `"id"` for a spell on a creature (Heal, Thunderbolt) or `"x"`, `"y"` for a spell on a tile (Create Imp), not both. **Call to Arms** has its own tools, `level_call_to_arms {x, y}` and `level_cancel_call_to_arms`. **[C]**
  - `level_cast_spell {"spell":"Thunderbolt","id":123}`
  - `level_cast_spell {"spell":"Create Imp","x":20,"y":30}` (a tile of your claimed land; a refusal says why)
  - `level_cast_spell {"spell":"Heal","id":123}`
- **What you can cast now:** `level_available` lists the spells with their mana cost and `affordable`; recharge is not told. A refused cast says why (not researched, mana, recharge, wrong ground or target). The effect comes with the next ticks. **[C]**
- Possession has its own tools: `level_possess {id}` takes a creature over, `level_possessed_walk`, `level_possessed_attack` and `level_possessed_cast` steer it, `level_release` lets it go. It costs mana while it lasts. **[C]**
- **Tremor breaks reinforced walls:** `level_cast_spell {"spell":"Tremor","x":…,"y":…}`. **[C]** **[O]**
  - For some time it shakes random spots up to 5 tiles around the target and damages the claimed walls there, of every keeper, **yours too**. A broken wall is plain rock again and must still be dug. Plain rock and neutral walls stay as they are.
  - It does no damage to creatures, so it is no weapon in a fight. Never cast it near your own rooms.
  - The target need not be your land: use it from afar on an enemy keeper's walls, then dig in where nobody expects you. There must be open floor near the walls.
  - It has to be researched, and it is refused while the Library is broken or missing.
- **Repeated Thunderbolt:** one `level_cast_spell {"spell":"Thunderbolt","id":…}` is one bolt (6000 mana) and takes 150 health (200 once the spell is upgraded), twice that from a target in water. **[C]** Cast again and again in quick succession to finish a weak or important target; to hold a strong one down while our fighters hit it, one bolt about every 8 ticks (2 game seconds) was enough for the Lord. The target must stand on our land. **[O]**
- **Heal several:** there is no tool that heals all at once. Read health and `maxHealth` in `level_creatures` and cast Heal on the most hurt fighters first. **[C]**

## Defence first: Portal, Lair, Hatchery (house rule)

- **No Portal, no fighters: claim the Portal first.** You must always be able to defend yourself: imps do not fight.
- **All three are essential:** a claimed **Portal** to enter, a **Lair** to sleep, a **Hatchery** to eat, else fighters do not come or stay.
- **Rooms must be big enough (house rule):** each creature type needs its room, with a free place or a minimum number of tiles: see "Which creature needs which room". **[C]** If the Portal brings nothing, ask `level_portal_creatures`.
- **Secure all three early**, before digging far for gold or toward the enemy. **[O]** A level was lost with no Portal and no Hatchery when four Dwarves reached the Heart.

## Defence and combat

**1. Wake on attack.** Never wait blind: wait only with `level_wait` in short chunks (about 60 ticks). It ends by itself with `reason: "attack"` when we are attacked at home (details in `openkeeper-playtest`, "Waiting"). Then `level_pause`, read and decide, **`level_resume` before you act** (actions are refused while paused). **[C]** Also watch `level_attacks {"targetOwner":3}`, `level_status.heartHealth` and enemies near the Heart.

**2. Imps are workers.** Never drop them into a fight: they get pulled in, flee and stop working. When enemies reach the Heart, move them to a safe work site. The imp count must never reach 0. **[O]**

**3. Gather strength before engaging.** Lone fighters die (single Goblins fell within seconds to 2–4 Dwarves). **[O]** Do not send everyone either: a lone Dwarf is no reason to move the whole army. **Always ask `level_compare_strength` first, before anyone is picked up,** for each enemy group on its own (the enemy's place, no `ids`), and drop only the `group` it proposes; the rest keeps training, sleeping or guarding. One Dwarf or Thief takes one or two fighters. No `group` because all are not enough: wait and grow. Send more only for Lords, groups of Giants or castles with traps (the tool leaves out abilities, traps and unseen enemies), and keep mana for Heal and Thunderbolt. If the fight turns, add one or two at a time.

| Creature | Fights | Note |
| --- | --- | --- |
| Dwarf (enemy) | melee | weak to middling, groups of about four **[O]** |
| Goblin (ours) | melee | weak alone, fair in a group **[O]** |
| Warlock (ours) | ranged | fragile, keep behind **[G]** |
| enemy lord | melee | very strong: needs a big troop or Thunderbolts **[O]** |

**4. Placement.**
- A dropped creature lies stunned for its type's stun time (Goblin 1 s, Warlock and Troll 2 s, Mistress and Salamander 3 s, Giant and Dark Angel 4 s, Bile Demon 5 s; Imp, Firefly, Dwarf and Fairy not at all), and each hit by a fighter while it lies there makes that longer. **[C]** So drop melee about 2 tiles from the attacker, not adjacent; ranged 3–4 tiles away with a free line of sight (`level_line_of_sight`). **[O]**
- **Call to Arms** (`level_call_to_arms`; needs the spell researched and mana, and costs mana while the banner stands). It needs no own land, so it is the way to **push through (house rule)**:
  - Creatures keep going for the banner and break an enemy door on the way. Without it they often turn round and walk home as soon as the door is broken. **Put the banner where you want the army to end up (house rule)**, for example at the enemy Heart or Lord, not at the door or obstacle on the way. At the banner they walk about on the tiles within 2 of it that can be reached from it, so round the end of a wall beside it too: it need not stand in sight of the Heart, but beside it is quickest. **[C]**
  - **But nobody begins a fight farther than 5 tiles from your banner, not even when hit, and a chase ends there too. [C]** With enemies on the way the army walks past them and dies: 20 fighters of level 4 with the banner straight on the enemy Heart fell to 8 creatures in the Lair before it, without one blow. The same 20 with the banner on those 8 first, and on the Heart when they lay, won in 172 s. **[O]** So: empty way, banner on the target; enemies on the way, banner on **them**, then on. `level_push` does it by itself. `level_status.callToArms.heldBack` and a `todo` line tell when it goes wrong.
  - **Drop and call together:** drop the troop on the claimed tile nearest to the target, then put the banner at the target (or on the enemies before it). It saves the long walk from home and keeps them going.
  - `level_push` puts the banner up and leads the army with it by itself, and `guard=N` leaves N fighters at home. **[C]**
  - It calls **every** free creature, **the home guard too**, so the Heart stands empty. **[O]** Before you cast it, decide what protects home meanwhile (traps, a locked door, bridge not yet built), and pick up and drop the guard back home if a raid comes. Your Heart is no help then: it calls those within 7 tiles that are idle, working or eating, imps too, to an enemy within 4 tiles of it, but **with your banner up nobody answers it. [C]** For a small troop use drops, and cancel the banner (`level_cancel_call_to_arms`) when the target is reached: under it nobody eats or sleeps. **[C]**
- Drop the group on one area in one go (`level_drop_all`, `level_gather_fighters`), not one by one over a minute. `level_push` keeps doing it at the front until the enemy Heart falls.
- **No fighters on the middle 3x3 of the Heart**; use the floor around it. **[O]**
- **The hand is last in, first out:** only the last picked-up creature can be dropped, so most refused drops are the order, not the tile. `level_status.hand` shows it. A refusal names a tile that works. **[O]**
- **Never drop a creature on the middle tile of your own Portal:** it leaves the dungeon for good. **[C]** `level_drop` refuses that tile, for imps too, and names the nearest one that works; `level_drop_all` and `level_gather_fighters` use that by themselves. To lose a creature on purpose there is `level_dismiss` (never an imp). The middle of a Temple is just as final, see "Which room for what".

**Heal before the next fight.** A heal costs 5000 mana and fills a creature, unused mana heals nobody: cast Heal on all hurt fighters before marching on, one call: `level_cast_spell {"spell":"Heal","ids":[…]}`. Thunderbolts go the same way: those who are not on your land cost nothing. **[O]**

**5. During the fight.** `level_slap` slaps a fighter (hurts and angers it a little). Pull fighters below about 30 % health into the Lair before they fall unconscious. **[O]**
- **The Dungeon Heart heals by itself,** also while it is being hit: usually 25 health per game second of 100 000, about 1.5 % per game minute (a level can change both). Scratches don't matter, but a badly hurt Heart stays weak for a long time, so does an enemy keeper's Heart if you pull back briefly; a destroyed Heart does not come back. **[C]**
- **Spend mana in an emergency and keep casting:** at the latest when the Heart is attacked or fighters are falling, Thunderbolt the strongest attacker again and again. One game was lost with 109 000 mana because casting started when all fighters were already down. **[O]**
- **Several strong heroes hit the same fighter,** so it goes from healthy to down between two heal calls even when `level_compare_strength` looked fine. Heal early and often: check health every 24 to 40 ticks, cast Heal on whoever is hurt, and pull the one being hit out. Attack before the heroes gather, and leave low-level fighters at home: they fall first. Nine fighters fell this way in one M8 fight. **[O]** **[G]**

**Knocked-out creatures: get an imp to them, high levels first (house rule).** At 0 health a creature lies unconscious and dies after about 240 ticks. You cannot pick it up, Heal does nothing; only an imp saves it. **[C]** **[O]**
- **Ours:** an imp carries it to a Lair. It must lie on **your land** and have a bed or room for one; the countdown stops while carried. **[C]**
- **Enemies:** imps carry them to your **Prison**; they must lie on your land and the Prison needs room. **[C]** **Go for the high-level ones on purpose**: fight them on your land, drop an imp beside the body, then see "Converting prisoners".
- Imps often come too late by themselves (digging counts more), so **pick up an imp and drop it within 2 tiles of the body**, one imp per body, with no tagged tile closer. **[C]**
- Check during and after every fight: `level_creatures {"state":"unconscious"}`. Order: your high-level creatures, your other fighters, then strong enemies for the Prison. If a body lies off your land, have that floor claimed; better fight on your own land. **[O]**

**Prison, Skeletons and Fear Traps (house rule: Skeletons beat Fear Traps).** A Fear Trap scares creatures away; **Skeletons are fearless** and walk in. **[C]** **[O]**
- **Skeletons** never come through a Portal. Build a Prison early, knock enemies out on your land, let imps carry them in. Prisoners lose health there; one that dies of it rises as your Skeleton. **[C]**
- **How many:** the Prison holds one prisoner per inner (cage) tile plus one, and you can own only as many Skeletons as your Prisons hold; above that prisoners just die. Build it at least 4x4. A closed Prison takes nobody in. **[C]**
- **It takes time:** in a human player's M5 win the first Skeleton came 230 s after the Prison was captured. **[O]**
- **Against a Fear Trap:** carry the Skeletons to the front, drop them first and alone, let them break it, then send the rest; drop them again if they stop. **[O]** None yet? Wait or go round; do not send the army in. **[G]**

**6. Guard when you attack.** Keep some fighters at home. If the Heart is attacked, bring the troop back: the Heart has priority. **[G]** Not when your army already stands at the Heart of the enemy keeper and his falls sooner than they are home: then stay (`level_push` with `keepGoing=true`). **[O]**

**Troops, not one army (house rule).** Work out yourself which troops the situation needs, how many and how strong, **but do split up**, and change it when the situation changes. A home guard, a front troop and one that answers raids are examples, not a fixed set. `level_compare_strength` (3) helps with the size; the rest trains, eats and sleeps. Everyone in one place means that the base is open, all are hungry at the same time, and one lost fight costs the whole army. Level 10 was lost like this: all fighters were sent to the enemy keeper, with Call to Arms, and heroes destroyed the empty base within about 90 game seconds. **[O]**

## Hero Gates (where raids come from)

Heroes keep arriving through Hero Gates. Beating raids at home does not end them, so look for the source early:

- **Find them:** `level_map {"room":"Hero Gate [2x2]"}` and the same with `[3x1]`; the size belongs to the name. Note where each raid comes from.
- **Often you can switch a gate off:** many level scripts stop its raids once the floor **around** the gate is yours, for example all 12 tiles around a 2x2 gate. The ring around a 3x1 gate has 12 tiles too, but the number that counts is in the level script. **[C]** Seen on level 10: three gates were shut in two games and none of their later parties came, while the open gates sent theirs to the second. **[O]**
- **How:** open a way that joins your land, clear the guards with a small troop, then bring 2 or 3 imps to claim every tile around the gate. That floor often belongs to the heroes; imps take it over tile by tile. Keep the troop there until all tiles are yours: a new group can step out at any time. **[G]**
- **When:** only while more raids are to come, and nearest gate first. Heroes already on the map stay. **[C]**
- **The gate collapses** at that moment when the script says so (most levels with such a gate do). You can't claim, sell or attack it yourself: the floor around it is what counts. The ruin stays on the map; that it now shows you as its owner is the sign. **[C]** **[O]**

## Script triggers (what your moves set off)

Levels react to what you do: a creature enters an area, tiles become yours, time runs out. If the brief names such a trigger, plan around it:

- **"A creature enters the area" counts imps too**, unless the script names a type. **[C]** So don't tag, claim or build a bridge into that area before you want the fight: imps walk in by themselves.
- **Set it off on purpose, when you are ready:** army healed, fed and gathered, home guard placed, mana saved. Scout without walking in, for example with Sight of Evil. **[G]**
- **Look for another way in** that does not touch the area, and for a narrow spot to meet the answer.
- **A time limit is a trigger as well.** Work back from it: when must the army leave, when must it be trained?
- Something sudden happened (many heroes at once)? Note tick, place and your last move in the log: that is how unknown triggers are found.

## Converting prisoners (Torture Chamber)

Prisoners in your Prison can be picked up and dropped in the Torture Chamber.

- **What you get:** an enemy that has been tortured long enough joins you, heroes too; you get that same creature. The time depends on its type and level. A level variable sets a chance that it dies instead. No torturer is needed for the clock. **[C]**
- **Why it pays (house rule):** only creatures that came through a Portal count for the Portal limit. Converted enemies and Skeletons come on top, so this is how the army grows once the limit is reached. **[C]** **Choose per prisoner (house rule):** torture it to get that same creature with its level, or let it die in the Prison when Skeletons are better or needed, for example against Fear Traps or when there is no Torture Chamber. Usually the strong ones are worth converting and the weak ones become Skeletons. Decide early, since prisoners lose health all the time, and mind that you can only own as many Skeletons as your Prisons hold.
- **Plan it early:** Prison and Torture Chamber as soon as strong heroes attack you, close to where the fights happen.
- **Who:** the chamber takes any creature except your own imps, but only enemies are converted. **[C]**
- **One victim per torture device.** Drop the prisoner right on the tile of a free device: `level_drop` refuses the others and names the nearest that works. **[C]**
- **Build it so that devices appear:** the room places them itself (torture wheels on floor and walls, Electric Chairs and others), a small room has none. Every kind of device converts. **But an Electric Chair kills at once** any creature type that can't be electrocuted (a flag in the level data); the coals and water troughs under a wall wheel are no device. **[C]**
- **Mistresses are there for fun, not for levels.** They whip a victim if there is one, otherwise they lie on a free device themselves. They gain no experience from it and don't make the conversion faster. While one lies on a device, her anger about hunger, sleep and the like does not grow, so it keeps her content. **But that device is taken** and holds no prisoner: have more devices than Mistresses who use them. **[C]**
- **A prisoner put down anywhere else is free again** and an enemy in your base: that includes a full chamber, a chamber tile without a device, and the Prison outside its cage. **[C]**
- **It can die of it.** Torture changes its health every second by a value of its type; at 0 it dies, with no Skeleton. Watch it (a Heal spell works on a captive **[O]**). An enemy that dies tells one secret or reveals one of its keeper's rooms. **[C]**
- **Keep converted heroes apart from your evil creatures (house rule), else there is trouble.** Prepare a **second, separate Lair** for them and drop them there right after the conversion: a creature without a bed takes one in the nearest Lair. **[C]** Keep them apart at work too: each time a hero and an evil creature work in the same Guard Room, Library, Training Room or Workshop, both get angrier. **[C]** For the Lair the code has no such anger, it counts only at work.
- **Through the MCP:** `level_pick_up` the prisoner, `level_drop` it on a device. Elven Archers joined after about 2 minutes, a Wizard after 4. **[O]**

## Fighting on enemy land

Your claimed land is what keeps an army going far from home:

- **Claim toward the fight.** Fighters can only be dropped, knocked-out ones only rescued and Thunderbolt only cast on your own land. Take a few imps along, keep dropping the army on the claimed tile nearest to the target, and it moves forward as they claim. **[C]** M6 was won like this **[O]**.
- **Reinforce** by picking fighters up at home and dropping them on the front tile (`level_gather_fighters`, `level_drop_all`), or by Call to Arms once researched; `level_push` does it for you as one standing order. New imps can be cast right there with Create Imp (house rule).
- **Food, beds, pay.** Creatures walk back to eat, sleep and get paid if there is a way (see "Satisfaction"). **[C]** For a long siege, build forward rooms on the claimed floor:
  - a **Hatchery**: a hungry creature walks to the nearest reachable chicken **[C]**;
  - a **Treasury**: gold that imps dig beyond a gap they can't walk back over needs it (house rule); fighters fetch their pay there while it holds gold **[C]**;
  - a **Lair**: gives imps a place to carry your knocked-out fighters to **[C]**; a creature that already has a bed is not known to move to it **[?]**.
- In M7 a small Hatchery fed the front; a forward Treasury or Lair has not been used in a playtest. **[O]**

**The Lord flees.** Not seen in a playtest yet; from the code: **[C]**

- A hero who may retreat (a flag of its type) leaves the fight below a sixth of its health, walks to a hero lair and stays on its own land until it is healthy again. Any fighter who is alone and clearly outmatched runs a few tiles.
- Your fighters let go of a fleeing creature, so don't wait for them to chase it. Find it with `level_creatures` for the hero side, drop the army on the claimed tile nearest to it (or use Call to Arms), and attack **before it has healed**. **[G]**
- Not reachable? Claim toward it first. Cast Thunderbolt if it stands on your land. **[G]**

## Gold, pay day and mana

**Gold** pays for rooms, doors, traps and wages. Dug gold counts only once imps have carried it home, so expect a delay. **[O]** The Heart holds 16 000, Treasuries hold more. **[O]**

**Pay day** **[C]**
- The first comes 600 game seconds after you own your first non-worker creature, then every 600 (level variables; these are the usual values). `level_summary.payDay` shows `in` (seconds) and `cost`.
- Fighters are paid; imps cost no wage, prisoners and tortured get none, and a creature that joined less than 30 s before pay day is skipped. Higher levels cost more. In M5: Warlock and Dark Elf 600, Troll 500 at level 1, plus 5 % per level. **[O]**
- **Without gold** a creature stays owed, and its anger grows as long as it is. It tries twice to collect; the next pay day lets it try again.
- Keep at least the next cost in reserve before building. About 15 fighters meant 7500–9500 per pay day in M5. **[O]**

**Gems** are seams that never run out: each blow gives a small fixed amount of gold and the tile stays. **[C]** Find them with `level_map {"has":"gems"}` and tag them like gold **[G]**. A wait with `untilUntagged` on a gem tile never reaches its condition **[C]**; untag it when the imps are needed elsewhere **[G]**.

**When gold runs short:** look for more seams (`level_map {"has":"gold"}`, gems, enemy land), sell what you don't need, or cast Create Gold if the level gives it (it has not been used in a playtest **[?]**).

**Selling** (`level_sell`) **[C]**
- `level_sell {"x1":…,"y1":…}` sells one thing on that tile: a trap, else a door (also a blueprint), else the room tile. With `x2`, `y2` it sells every room tile of yours in the rectangle, never traps or doors. The Heart and the Portal can't be sold.
- You get back a share of the price, usually 50 % (level values; a door uses the room share). Gold that fits in no Heart or Treasury lies on the floor.
- Room tiles are sold by imps when time runs (then `level_wait`), traps and doors at once.
- Selling Lair tiles can take beds away, selling Treasury tiles takes storage away.

**Mana** **[C]**
- Comes from your land (each owned tile gives what its terrain type gives; a bridge tile 1) and from the Dungeon Heart (usually 30 per game second).
- **Early on it buys imps and nothing else**, until the Library has brought the first spell (a level 1 Warlock needs about 4 minutes for each): from 4 to 10 imps costs 31 500. On the skirmish map Small 8 000 to 10 000 mana a minute are left over from about minute 9 on.
- Goes to imps (7 per second each), some traps (upkeep and per shot), a Call to Arms banner while it stands, and spells. `level_summary.manaPerSecond` shows income and expense; the maximum is 200 000.
- The income counted each second has a ceiling: the level's maximum mana gain per second (500 on the first levels) plus what your owned mana sources add to it. More land beyond that gives nothing.
- Low mana costs imps. While your mana is under the level's warning threshold (100) and not growing, the mentor warns you, up to four times, one evaluation period (10 s) apart. After the fourth warning one imp is destroyed every period while the mana stays low, until only the level's minimum number of imps (4) is left. The numbers are level settings; these are level 1's.

**Create Imp** costs mana, not gold: the price depends on how many you own before the cast: with up to 4 it is 1500, with 5 it is 3000, with 6 4500, and so on, 1500 more for each (with 8: 7500). Fewer than 4 imps: the Heart gives new ones for free after a while. **[C]** Cast it as shown under "Casting spells".

**How many imps:** 4 to 6 get a level started (M1 to M3 and M6 start with 4 or 6 **[O]**); in M5 about 5 were enough early and up to 9 helped with heavy digging **[O]**. Add one when work is waiting and `level_tasks` shows `noIdleWorker` again and again; each costs 7 mana per second **[C]**.

## Satisfaction (unhappy creatures)

**House rules:** look at satisfaction regularly and act before creatures leave. Send only as many fighters as needed, so the rest stays home, fed and rested. As the front moves on claimed land, build a small Hatchery (1 to 3 tiles) there when it is needed, not a big one planned before the campaign: it is cheap and losing it doesn't matter. Keep Call to Arms short. Rotate hungry fighters home or drop them in a Hatchery.

**The trigger is `level_summary.satisfaction`** (`close`, `unhappy`, `angry` with counts by reason), no extra polling; `level_creatures {"state":"close"}` (or `unhappy`, `angry`) names them, `anger` in percent of the unhappy threshold. **[C]**

**Stages** **[C]**
- **100 % unhappy:** it only sulks or gambles before its normal jobs.
- **200 % angry:** it leaves through a Portal, or rebels: with no way to a Portal of yours it joins the heroes. After one leaves, your Portals avoid that type for a while.
- From the start of the cause: hunger reaches unhappy in about 2 to 3 minutes and angry in twice that; unpaid wages take about 4.5 and 9.

| Reason (`anger`) | What lowers it **[C]** |
| --- | --- |
| `hunger` | one chicken clears it. A hungry idle fighter walks to the nearest reachable chicken, however far; in a fight, under Call to Arms or on the way to its bed it does not eat. Walking home it sleeps first if it is tired. A hungry one dropped into a Hatchery eats at once. A chicken dropped on it is eaten at once |
| `lair` (no bed) | a bed clears it at once; being away from the bed adds none |
| `pay` (owed) | it walks to a reachable Heart or Treasury holding gold; paid in full clears it. **After two failed tries it waits for the next pay day**, even next to gold. Gold dropped on it, any amount, pays it; gold dropped on a Treasury is only stored |
| `work` (no job) | build its job room so it stops growing; only Temple prayer lowers it |
| `other` (slaps, held in the hand, hated company, torture) | stop doing it (a few slaps make a Warlock unhappy); rest in the Lair calms it, and the hand calms most types |
| `general` (Casino losses) | Temple prayer |

- **The MCP hand holds creatures only:** no chicken or gold drops through it. **[C]**
- **Call to Arms:** while the banner is up no hunger or pay anger grows and no wage is due, but the called ones don't eat or sleep, so it comes right after. **[C]**
- **Beyond lava or a burnt bridge** fighters that can't cross can neither eat, sleep nor collect pay by themselves: carry them home or build there. In one M7 game this made Warlocks and Dark Elves defect. **[O]** Fighters that can walk home need the time to get there: don't pick them up again on the way.
- **Front Hatchery:** 1 to 3 tiles give one chicken every 15 s and hold one per tile, enough for about 8 to 10 mixed fighters (Warlocks eat twice, Trolls three times as much as Dark Elves). **[C]**
- **Front Treasury (optional, harder):** it pays only while it holds gold, so imps must carry gold into it. **[C]** Otherwise carry the unpaid home before the next pay day.

## Mystery boxes (specials, secrets)

Boxes lie on the map from the start, often walled in or off the direct way. Each holds one effect, used once.

**How to use one**
- **What is in it:** hovering a box in the game shows its effect in a tooltip (Transfer Creature has none). With the MCP: `boxes` in `level_status`, a line each in `level_summary`. **[C]**
- **Its tile must be your own claimed land.** Dig or bridge to it and let imps claim the tile. Water and lava can't be claimed: put a bridge under the box **[G]**. **[C]**
- **Then click it** (the normal pick-up click, left hand). It works at once and the box is gone. On land that isn't yours the click does not set it off. **[C]**
- **Two kinds go into the hand** and are dropped on a creature: Kill Creatures and Transfer Creature. A drop on the wrong creature wastes them. **[C]**
- Computer keepers use boxes too, so take those near them early. **[C]**
- **What they are good for:** a box costs no gold and no research, so look at the list (`boxes`) when the base stands, and plan the claiming of the near ones like a room: they are the cheapest level for the whole army (Increase Level), 50,000 mana (as much as many minutes of the Heart's), a full healing in the middle of a fight (Heal All), or base walls that nobody has to reinforce by hand (Make Safe). Claim the tile early, **open late:** a box on your land waits. Mana above the maximum of 200,000 is lost, and Increase Level gives nothing to a creature of level 10. **[C]**
- All boxes look alike. **[C]**
- With the MCP: `level_open_box x y`, the same click. Kill Creatures and Transfer Creature have no tool. **[C]**
- Transfer Creature: the creature leaves the level, and this build does not bring it back in the next one. Don't use it. **[C]**

**What they do [C]**

| Box | Effect | Best moment |
|---|---|---|
| Increase Level | all own creatures +1 level (max 10), and healed to full | with many fighters, before or in the big fight |
| Heal All | all own creatures to full health, **also wakes the unconscious ones** | save it for the big fight |
| Increase Gold | 10,000 gold; what the Treasury can't hold falls on the floor there | when gold is short, with free Treasury space |
| Mana Boost | 50,000 mana | before a fight that needs Heal or Thunderbolt |
| Receive Imps | 10 imps of level 5 around the Dungeon Heart | at once |
| Make Safe | reinforces the claimable walls around all own land, repairs own walls | after digging out the base |
| Destroy Walls | all reinforced walls of the other players on the map become plain rock | before attacking a walled base |
| Reveal Map | removes the fog | at once |
| Make Happy | clears the anger of all own creatures | when creatures are angry |
| Make Unhappy | creatures of all others are angry for 100 ticks (25 game seconds); not Skeletons or Jack | just before an attack |
| Stun Enemy Imps | imps of all other players stand still for a short time | during an attack |
| Kill Creatures | drop on an enemy creature: it dies | the strongest enemy **[G]** |
| Transfer Creature | drop on an own creature: it leaves the map and, in this build, is lost | never **[C]** |
| Locate Hidden Land | unlocks a secret level, saved at once; no effect in the running level | any time before the level ends |

**Secret levels:** Locate Hidden Land unlocks one in campaign levels 5, 7, 10 and 13 (secret levels 1 to 4). **[C]**

## Winning a level

- **Find the goal:** read every speech (`level_events` kind `speech`) and message, and watch `flashedTiles`. If no goal is named (as in M6), the likely goals are the enemy lord (`level_creatures` for the hero or enemy side) or the enemy Dungeon Heart. **[O]** The level script decides the win, so check `level_status.result` after a kill. **[C]**
- **Enemy keeper:** find the Heart with `level_map {"room":"Dungeon Heart"}` and bring your fighters into sight of it; with no enemy fighter around they attack it by themselves. At 0 health that keeper is out: rooms turn neutral, its creatures go. **[C]** On some levels its Heart then leaves a Portal Gem. **[C]** Level 10 was won like this. **[O]**
- **Win through the MCP:** `level_status.result` is `{ended: true, won: true}`, event `end`; with `-level` the game then exits and the connection drops.
- **Loss:** your Heart is destroyed: event `end: lost by player 3`, `heartHealth` null, your rooms turn neutral, your creatures vanish. **[C]** **[O]**

## Which room for what

Behaviour below is what the code does **[C]** unless tagged. Casino, Temple and Graveyard have not been seen in a playtest.

| Need | Room | What happens in OpenKeeper |
| --- | --- | --- |
| sleep, rest, rescued fighters | Lair | one bed per creature |
| food | Hatchery | breeds chickens |
| store gold | Treasury | the Heart stores 16 000 |
| research spells and rooms | Library | Warlocks research |
| traps and doors | Workshop | Trolls manufacture |
| levels | Training Room | costs gold, see below |
| watch the ways in | Guard Room | see below |
| Skeletons | Prison | a prisoner who dies there rises |
| convert enemies | Torture Chamber | see "Converting prisoners" |
| **dead bodies** | Graveyard | Imps carry dead bodies in (not every creature type leaves one). Rotted bodies add up until a **Vampire** rises. Each Vampire takes a place: with none free no more rise and a killed one does not come back, and the mentor says that the Graveyard is too small. **[C]** |
| **happiness, healing** | Temple | A praying creature loses anger of every kind, heals and gives you mana. |
| **happiness** | Casino | Gamblers change their mood by a level value (cheered in DK II **[G]**). By default they win and your gold pays for it. No MCP tool changes the pay out. |
| **sacrifice** | Temple (pool) | **A creature dropped on a tile with Temple on all 8 sides is gone for good.** Certain combinations from the level data give a creature, object, gold or mana; anything else gives nothing. |

So drop a creature on the **edge** of a Temple to make it pray, never in the middle, unless you mean to sacrifice it.

**Is a room or spell missing for good?** `level_available` shows only what you can build or cast **now**. Check in this order:
1. `level_research`: the level's research order. An entry not researched yet can still come (build a Library, wait).
2. Speeches and objectives: the level script gives rooms and spells during a level (not doors or traps). Ask again after each.
3. `level_map`: a neutral or enemy room of that type; some can only be built while you own one.
4. None of these: probably not on this level, but no tool says "never". **[C]**

## Which creature needs which room

Room requirements are the same in the level data of M1–M7; who is offered differs. **[C]** Live answer: `level_portal_creatures`.

| Creature | Needs for the Portal | In the Portal's pool |
| --- | --- | --- |
| Goblin | Lair, no minimum size | M1–M4, M6b |
| Firefly | Lair, no minimum size | M3, M4, M6b (only 1–2 in M4 and M6b) |
| Warlock | Library | M2–M5, M6b, M7 |
| Troll | Workshop | M3–M5, M6b, M7 |
| Dark Elf | Guard Room | M4, M5, M6b, M7 |
| Mistress | Torture Chamber | M6b, M7 |
| Salamander | Training Room | M7 |
| Rogue | Casino | M6b (no Casino among its start rooms) |
| Bile Demon | Workshop **and Hatchery of 25 tiles** (5x5) | none of M1–M7 |
| Black Knight | Combat Pit | none of M1–M7 |
| Dark Angel | Temple | none of M1–M7 |
| Maiden of the Nest | Library **and Temple of 9 tiles** | none of M1–M7 |

- **A tile number counts all your rooms of that type together.** **[C]**
- **The room also needs a free place** (not for Goblin, Firefly): each creature you have of that type takes one. Guard Room: one place per tile. Library, Training Room, Workshop, Casino: by furniture, so at least 3x3; Torture Chamber: by its devices; Temple: two, once furnished; Combat Pit: its inner tiles. Too few? Build bigger. The rule of at least 4x4 still holds. **[C]**
- **No creature comes while one of yours lacks a Lair bed.** **[C]**
- **Never through the Portal:** Imp (Create Imp, Heart), Skeleton (Prison), Vampire (Graveyard), heroes (only by Torture Chamber or script). Unique creatures: only skirmish and multiplayer. **[C]**
- M6a has no pool: its Portals bring nothing. A level script can also send creatures. **[C]**

## Room prices

Gold per tile, the same in M1–M7. **[C]** `level_available` shows what you can build now and its `goldPerTile`.

| Gold | Rooms |
| --- | --- |
| 200 | Treasury, Wooden Bridge |
| 300 | Lair, Hatchery |
| 500 | Training Room, Stone Bridge |
| 600 | Library, Workshop, Guard Room |
| 750 | Casino, Prison, Combat Pit |
| 1500 | Torture Chamber |
| 2000 | Graveyard |
| 3000 | Temple |

**Not buildable:** Dungeon Heart, Portal, Mercenary Portal, hero gates and hero bridge, Crypt. **[C]**

## How big Lair and Hatchery must be

- **Lair: one tile per creature that sleeps** (imps do not). **[C]** A Portal brings at most 15 creatures, two Portals 20 **[O]**, so 20 to 25 tiles (5x5) covers an army. M2's 15 tiles were full with 11 fighters and more on the way. **[O]**
- **Hatchery: bigger breeds faster.** One chicken every 15 s at 1–3 tiles, every 9 s at 12, every 5 s at 16, every 3 s from 20 tiles; it stores one chicken per tile, and a new room's first one has its own delay. **[C]** Rule of thumb: 4x4 for up to about 10 fighters, 5x5 for a full army **[G]** (M4 was won with 5x5 for both **[O]**).

## Where things may go

- **Spells only on your own land (house rule).** Thunderbolt needs its target on claimed land; a cast elsewhere is refused (OWN_LAND). Before each cast check the target's `tile` and that tile's `owner`. If it is off your land, do not repeat: wait for it on your land, or claim floor up to where you want to fight. **[O]**
- **Expanding needs a continuous land path (house rule).** You only claim what is walkable from your land.
  - **Water** can't be claimed or built on, but every creature except the Vampire wades through it, enemies too: a river protects nobody. **[C]** One that is knocked out in the water can't be fetched. **[O]** To claim beyond it build a Wooden Bridge (`level_build_room` with `type` `"Wooden Bridge"`; the other one is `"Stone Bridge"`). If the water is too wide, dig round through rock.
  - **Planning:** `level_dig_path` names what to dig and claim, and the water, lava and rock in the way. It plans no bridges: order those yourself.
  - **Order each straight part of a bridge at once (house rule):** one `level_build_room` rectangle over the whole straight part, never tile by tile with a wait after each. One order is always a rectangle, so a bridge round a corner needs one order per straight part: order the first, wait until it is built, then the next one from its end. A rectangle over the whole corner would fill all the water in it and cost more. Each part has to touch your land or your bridge at one end, and you need the gold for all its tiles. **[C]**
  - **Lava** can't be claimed either, and only Salamanders, Fireflies, Giants, Fairies and the Horned Reaper cross it. **[C]** A Stone Bridge lasts. Over lava a Wooden Bridge tile burns away 35 to 40 s after it was laid, but that is enough to cross and claim floor on the other side.
  - **After the bridge has burnt:** the claimed floor over there stays yours. Imps already there keep working, and you can use the hand and Create Imp there. Imps cannot walk back, so their gold needs a Treasury over there.
- **Room size (house rule):** at least 4x4, bigger if in doubt. The only exception is an extra mini Hatchery (1 to 3 tiles) at a Guard Room or at the front.
- **Room shape (house rule):** square preferred (walls matter), otherwise a rectangle; no dents, notches or odd shapes. Lair, Hatchery, Guard Room and Treasury may be irregular. That is about shape only, the size rule still holds.
- Leave granite out of a room. The code enforces none of this, but creature attraction counts room tiles. These are recommendations, not hard limits: the level sometimes forces a compromise; look for the better solution first.
- **Plan the layout early (house rule).** Placing the first three rooms, leave space for Library, Workshop, Training Room, Treasury and more Lair, and do not box the Heart in.
- **Training, research and manufacturing take time, so start early (house rule).** Training takes the longest: a Training Room built just before the big fight leaves you with level 1 fighters. As soon as Lair, Hatchery and income stand, build the Training Room, then Library and Workshop, if the level offers them (the Library first if you need a spell, the Workshop first if you need traps or doors). Do not wait for full gold, but keep enough for pay day and training. Between fights keep the creatures working there. In one level 5 game the Training Room came at about 925 s, after 4 to 5 minutes the Dark Elves were still level 1, and the army was wiped out. **[O]**
- **Walls are important (house rule),** for mana and for how much a room holds: wall rooms in and leave walls between them. Keep to this rule, although the code shows a wall bonus only for wall furniture in some rooms.

## Doors, traps, training and guards

Costs, damage and level caps are game data: see `level_available` and `level_creatures`.

**Doors** (`level_place_door`) **[C]**
- On your claimed floor outside rooms, solid walls on two opposite sides (a barricade needs none). Gold at once; the Workshop makes a crate and imps install it.
- Your creatures walk through an unlocked door, enemies must break it (or slip through while open). `level_lock_door`: **nobody** passes, not even your own. A barricade has no lock and never opens: it stops your own creatures too, so one between a Portal or your fighters and their beds cuts them off. Carry them over it by hand (`level_gather_fighters`; `cutOff` in its answer warns you), or sell it. Shots fly over it. **A door or trap that is only ordered stops nobody:** `level_tile` shows it with `blueprint: true`. For its work it holds longest: 3000 health for 25 s of a Troll, a Braced Door 6000 for 100 s. On level 10 four Barricades held an army of 38 for 36 s, four locked Braced Doors for 6. **[O]** Under Call to Arms nobody works in the Workshop. **[C]**
- A door has health and is not repaired; digging away a side wall removes it. Never lock your side off from work, food, Lair or Portal; **unlock before the army marches out.**
- Use at chokepoints; check `level_map` for a second way, since enemies walk round a short detour.
- **Buy time where attacks keep coming (house rule).** Find the **hotspots** yourself: every place that is attacked often or matters a lot, a narrow spot or not, for example a way in, a bridge end, a room at the edge or the front. Look at the map and at where attacks came from (`level_attacks`, your log), and decide what each one needs. **But do build something**, before the next attack and not only after the base has suffered. Possible means: a locked door or a barricade where the way is narrow, Sentry Traps in sight of the place (they work in the open too), a Guard Room or mini Hatchery nearby. Check again when the enemy takes another way or you expand. The enemy stands there under fire while you gather the right troop. Doors and traps need a Workshop, so build it before you need them. A door can't stand on a bridge, so put it on the land at the bridge's end. **[O]** Doors alone did not save a home with too few fighters: in scripted games against the computer player a door at every narrow place won no more often than none. **[O]**
- **Breaking an enemy door:** your fighters attack it only from the tile straight north, east, south or west of it, or when their way leads through it. Diagonal or two tiles away: they ignore it. Locked or not makes no difference; with a free detour they take that. Imps, working or training creatures and hidden secret doors: no attack. **[C]**
- So drop fighters **straight beside** the door, on your claimed land; they then hit it until it is gone. With Call to Arms put the banner on the real target, they break the door on the way. After the door breaks, fighters without a banner are idle and may walk home: call them to the target, or drop them again further in. **[C]**
- **Not certain [?]:** a note in our code says idle creatures in the original also check only the four straight neighbour tiles, so ignoring a door diagonally would be true to the original; not verified against the original. Dropping by the real hand beside a door was not tested on its own either.

**Traps** (`level_place_trap`)
- Needs a Workshop, your claimed floor outside rooms (rooms are refused), a free tile and gold; an imp arms the crate. **[C]** **[O]**
- Some take mana per second, per shot or both; an unpaid shot is not fired. They fire when stepped on, on sight (`level_line_of_sight` from the tile) or by a trigger trap beside them; not on your own creatures. They reload, except a boulder is used up. Enemy fighters attack traps they see. **[C]**
- Put a sight trap on the enemy's side of a door, beside the way. **[G]**
- Place at chokepoints and beside Guard Rooms. **[G]**

**Training Room** **[C]**
- Trainees gain levels up to a data cap: more health, damage, attack speed and pay. Costs gold every second per trainee.
- One trainee per dummy or wall target, plus one; a room too small for any trains nobody: **build early, at least 4x4.** Idle fighters go training on their own (some types refuse), but few at a time, and hungry ones eat first, above all after a Call to Arms: put them in with `level_gather_fighters` on a tile of the room. **[O]**

**Guard Room** **[C]**
- One guard per tile. No extra senses: put it **at the ways into the base**. An imp that enemy fighters are after runs to a Guard Room near them, if your side there is too weak, and sends the guards on duty. **[C]**
- Guards leave to eat, sleep and get pay; a guard does not train by itself.
- **The Guard Post** (in the trap list) reports: when it sees an enemy within 7 tiles and your side there is too weak, the guards on duty in your nearest Guard Room go to it, one after another. Without a Guard Room it does nothing. **[C]**

**Guard tactics (house rules)**
- **A mini Hatchery (1 to 3 tiles) near the Guard Room,** extra to the main one, which stays large. It gets one chicken about every 15 s and holds one per tile; a hungry creature walks to the nearest reachable chicken. It must not touch another Hatchery, or they merge. **[C]**
- **Traps as helpers** beside the Guard Room.

## Not known yet

- The imp priority order between digging, claiming and gold.
- What the Temple or Casino look like in a playtest.

## Rules for this skill

- Never add game data, screenshots or converted assets here; describe what was seen.
- Don't present a [G] item as a fact about this build.
