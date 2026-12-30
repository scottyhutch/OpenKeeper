# MCP world server

`openkeeper-world` is a small [Model Context Protocol](https://modelcontextprotocol.io) server. With it an AI agent
can drive a headless OpenKeeper game world: create a world, place creatures and rooms, let time run and look at
the state.

The world runs the real game code: `GameController`, the map and room controllers, `CreatureController`, the
`TaskManager` and the game logic systems (movement, AI, mood, sleep, pay day, health, death and others). It runs
on a small synthetic level that is built in code, so it needs no Dungeon Keeper II files and no display. Time only
moves when the agent calls `step`.

Besides the synthetic world, the server can load a real campaign level from your Dungeon Keeper II files, with its
map, scripts and triggers, and play it as the keeper (see [Real levels](#real-levels)). That needs your DK2 folder
and the converted assets of the game.

The server uses the official Java MCP SDK (`io.modelcontextprotocol.sdk:mcp` 2.2.0) over the stdio transport.
stdout carries only protocol messages. Logs go to stderr.

## Build and run

The server lives in its own Gradle source set (`src/mcp`, tests in `src/mcpTest`). The game build and its `test`
task are unchanged.

Build a runnable jar. Its libraries go next to it in `build/mcp-world/lib`:

```
./gradlew mcpWorldJar
java -jar build/mcp-world/openkeeper-mcp-world.jar
```

Or run it through Gradle. Use `-q` so that Gradle prints nothing on stdout:

```
./gradlew -q runMcpWorld
```

The server needs Java 25. It waits for JSON-RPC messages on stdin, one per line. When stdin closes, it answers
the requests it has already read and exits. Add `-DmcpWorld.verbose=true` to the `java` command to see the
game's INFO logging on stderr.

Tests and coverage:

```
./gradlew mcpTest                      # also part of ./gradlew check
./gradlew mcpTest jacocoMcpTestReport  # when the jacoco plugin is applied, e.g. by an init script
```

The tests with a real level (`RealLevelTest`) run only when `OPENKEEPER_DK2` (or `-DmcpWorld.dk2`) and
`OPENKEEPER_ASSETS` (or `-DmcpWorld.assets`) are set, and are reported as skipped with the missing path otherwise.
These variables and properties are inputs of the `mcpTest` task, so changing them runs the tests again.


## Use it from Claude Code

Build the jar first, then add the server with an absolute path:

```
claude mcp add openkeeper-world -- java -jar /path/to/OpenKeeper/build/mcp-world/openkeeper-mcp-world.jar
```

Or put it in the project's `.mcp.json`:

```json
{
  "mcpServers": {
    "openkeeper-world": {
      "command": "java",
      "args": ["-jar", "/path/to/OpenKeeper/build/mcp-world/openkeeper-mcp-world.jar"]
    }
  }
}
```

If `java` on the PATH is not Java 25, put the full path of a Java 25 `java` in `command`.

## The world

`new_world` builds a map, 32x24 tiles by default, surrounded by earth (solid, diggable). A wall of earth splits
it in the middle:

- The keeper, player id **3**, owns the left half. It has one 3x3 room of each type: Treasury, Lair, Hatchery,
  Library, Training Room, Work Shop, Prison, Torture Chamber, Graveyard and Casino (on a small map only the ones
  that fit). It has 4 imps, a Goblin, a Warlock and a Troll, and 5000 gold in its treasury.
- The rival, player id **4**, owns the right half, with a 2x2 Treasury (4000 gold), a 2x2 Lair, 2 imps and a
  Goblin.

The game runs at 4 ticks a second. Tiles are `[x, y]`, with `x` the column and `y` the row. Creatures, rooms and
other things are identified by their entity id.

## Tools

Every tool answers with compact JSON in one text content. A wrong argument, an unknown id or a move the game does
not allow gives a tool error (`isError: true`) with the reason, never a crash.

### The tool registry

All tools are declared once, in the `ToolRegistry` of the `mcp` source set. A declaration has the name, the
description, the arguments, the servers (*surfaces*) that serve the tool and how it binds to a game. The tool lists of
the three servers, their order, the tests that go through every tool and this table are taken from it:

- `headless`: the stdio server `McpWorldServer` (`new WorldTools(json)`), the synthetic world and the levels of
  `load_level`.
- `game`: the bridge into the running game (`WorldTools.forGame`), see [The running game](#the-running-game-the-bridge).
- `read only`: the read tools of a game and nothing else (`WorldTools.forSource`).

<!-- tools:begin -->
| Tool | Served by | Arguments |
|---|---|---|
| `new_world` | headless | `height`, `seed`, `width` |
| `reset` | headless | none |
| `step` | headless | `seconds`, `ticks` |
| `world_summary` | headless | none |
| `list_creatures` | headless | `owner` |
| `creature_info` | headless | `id` |
| `tile_info` | headless | `x`, `y` |
| `spawn_creature` | headless | `owner`, `type`, `x`, `y` |
| `drop_creature` | headless | `id`, `x`, `y` |
| `build_room` | headless | `owner`, `type`, `x1`, `x2`, `y1`, `y2` |
| `load_level` | headless | `computer`, `computerPlayer`, `level`, `personality`, `players`, `seed`, `substeps`, `unfinishedExtras` |
| `level_step` | headless | `seconds`, `ticks` |
| `level_run` | headless | `every`, `minutes`, `out` |
| `level_errors` | headless | `clear`, `full`, `kind` |
| `level_hash` | headless | `detail`, `limit`, `part` |
| `level_status` | headless, game, read only | none |
| `level_summary` | headless, game, read only | none |
| `level_creatures` | headless, game, read only | `dead`, `idle`, `owner`, `short`, `state`, `type`, `x1`, `x2`, `y1`, `y2` |
| `level_map` | headless, game, read only | `buildable`, `claimable`, `countOnly`, `damaged`, `details`, `diggable`, `flashed`, `has`, `limit`, `near`, `owner`, `radius`, `room`, `tagged`, `terrain`, `x1`, `x2`, `y1`, `y2` |
| `level_tile` | headless, game, read only | `x`, `y` |
| `level_attacks` | headless, game, read only | `targetOwner` |
| `level_research` | headless, game, read only | none |
| `level_tasks` | headless, game, read only | `kind`, `limit`, `player` |
| `level_compare_strength` | headless, game, read only | `ids`, `radius`, `x`, `y` |
| `level_can_dig` | headless, game, read only | `x1`, `x2`, `y1`, `y2` |
| `level_dig_path` | headless, game, read only | `toX`, `toY`, `x`, `y` |
| `level_line_of_sight` | headless, game, read only | `id`, `toX`, `toY`, `x`, `y` |
| `level_portal_creatures` | headless, game, read only | none |
| `level_available` | headless, game, read only | none |
| `level_tag_tiles` | headless, game | `tag`, `x1`, `x2`, `y1`, `y2` |
| `level_build_room` | headless, game | `dig`, `type`, `x1`, `x2`, `y1`, `y2` |
| `level_pick_up` | headless, game | `id`, `ids` |
| `level_drop` | headless, game | `id`, `ids`, `x`, `y` |
| `level_drop_gold` | headless, game | `all`, `amount`, `id`, `x`, `y` |
| `level_drop_chicken` | headless, game | `all`, `count`, `id`, `x`, `y` |
| `level_drop_all` | headless, game | `fighters`, `x`, `y` |
| `level_gather_fighters` | headless, game | `except`, `guard`, `minHealth`, `researchers`, `x`, `y` |
| `level_push` | headless, game | `guard`, `imps`, `keepGoing`, `researchers`, `stop`, `x`, `y` |
| `level_dismiss` | headless, game | `id`, `where` |
| `level_slap` | headless, game | `id` |
| `level_camera` | headless, game | `auto`, `dx`, `dy`, `follow`, `height`, `view`, `x`, `y`, `zoom` |
| `level_pause` | headless, game | none |
| `level_resume` | headless, game | none |
| `level_call_to_arms` | headless, game | `cancel`, `x`, `y` |
| `level_cancel_call_to_arms` | headless, game | none |
| `level_cast_spell` | headless, game | `id`, `ids`, `spell`, `x`, `y` |
| `level_place_door` | headless, game | `door`, `x`, `y` |
| `level_place_trap` | headless, game | `trap`, `x`, `y` |
| `level_sell` | headless, game | `x1`, `x2`, `y1`, `y2` |
| `level_lock_door` | headless, game | `locked`, `x`, `y` |
| `level_open_box` | headless, game | `id`, `x`, `y` |
| `level_wait` | game | `heartDistance`, `seconds`, `ticks`, `timeoutSeconds`, `untilBuildable`, `untilEnemyNearHeart`, `untilEvent`, `untilGold`, `untilUntagged`, `waitForGold`, `wakeOnAttack`, `x1`, `x2`, `y1`, `y2` |
| `level_events` | headless, game, read only | `after`, `fromTick`, `kind`, `limit`, `toTick` |
| `level_possess` | headless, game | `id`, `idleSeconds`, `minHealth`, `waitSeconds` |
| `level_possessed` | headless, game | `id`, `waitSeconds` |
| `level_release` | headless, game | `id` |
| `level_possessed_walk` | headless, game | `id`, `idleSeconds`, `minHealth`, `path`, `speed`, `waitSeconds`, `x`, `y` |
| `level_possessed_attack` | headless, game | `id`, `idleSeconds`, `maxSeconds`, `minHealth`, `target`, `waitSeconds` |
| `level_possessed_cast` | headless, game | `id`, `idleSeconds`, `minHealth`, `spell`, `target`, `waitSeconds`, `x`, `y` |
<!-- tools:end -->

The level tools (`level_*`) are written once against `WorldSource`, the headless `LevelWorld` and the running game
(`RunningGameSource`) are two thin implementations of it, so both serve the same tools with the same names,
arguments and answers. Their actions go through `KeeperActions`, which asks the game's own validators before it sends
a click (`RoomPlacementValidator`, `KeeperSpellCastValidator`, the drop rules of `GameWorldController`) and returns
the reason when they refuse, because the game drops a failing action without a word. `Rejections` words what a
validator says. A tool never rebuilds a check of the game: if a check is not reachable from the `mcp` source set,
that is an open question for the game code, not a copy in a tool.

### Adding a tool

1. Pick the group the tool belongs to and add one `r.tool(...)` call to its `register` method, at the place in the
   order where it should appear in the lists: `SyntheticTools` (the synthetic world), `LevelTools` (load and step of
   the headless level), `LevelReadTools` (reads of a game), `LevelActionTools` (actions, camera, pause, wait) or
   `LevelPossessionTools`.
   The call takes the name, the description, the argument schemas, the names of the required arguments, the
   surfaces (`ToolRegistry.LEVEL` for a tool that both the headless level and the running game serve,
   `LEVEL_READ` for a read tool that is also served read only, `GAME_ONLY`, `HEADLESS_ONLY`) and a binder, for
   example `env -> env.actions()::slap`, which gives the method that handles the checked `ToolArgs`.
2. Write the handler as a method of that group. An action asks `KeeperActions` (add a method there if the game has a
   validator for it), throws a `ToolException` with the reason on a refusal, and answers with a `Map`.
3. Add the row to the tool table above (the test `ToolRegistryTest` prints the expected table when it differs), a
   section with the arguments and the answer in this document, and a line in
   `.claude/skills/openkeeper-playtest/mcp-cheatsheet.md`.
4. Add the tool to the written out lists in `ToolRegistryTest`, `WorldToolsTest` and `LevelToolsTest`, and a test in
   a contract (`ActionToolsContract`, `CallToArmsContract`, `AttacksContract`) so it runs on both worlds. The registry
   tests (schema, unknown arguments, "no game" answer, server lists, documentation) already cover the new tool.
   Every argument needs a `type` and a `description` in its schema (that is what an agent sees in `tools/list`, and
   what `.claude/skills/openkeeper-playtest/mcp.py --list` prints), and a handler may only read arguments that its
   schema declares: `ToolArgs` refuses others, and `ToolRegistryTest` checks both. A problem with an argument
   names the tool's arguments in its message.

### new_world

Creates a new world and makes it the current one. Arguments, all optional: `seed` (the seed of the game's shared
random, default 1), `width` and `height` (9 to 64, default 32 and 24).

```json
{"name": "new_world", "arguments": {"seed": 7}}
```
```json
{"seed":7,"map":{"width":32,"height":24},"ticksPerSecond":4,
 "keepers":[{"id":3,"role":"keeper","gold":5000,"mana":0,"creatures":7},{"id":4,"role":"rival","gold":4000,"mana":0,"creatures":3}],
 "rooms":[{"id":768,"type":"Treasury","owner":3,"tiles":9,"bounds":[2,2,4,4],"use":{"gold":"5000/9000"}}, ...],
 "creatureTypes":["Goblin","Imp","Troll","Warlock"],
 "roomTypes":["Treasury","Lair","Hatchery","Library","Training Room","Work Shop","Prison","Torture Chamber","Graveyard","Casino"]}
```

The tools work on a default world (seed 1, 32x24) when `new_world` was not called.

### reset

Recreates the current world from scratch, with its seed and size. Same answer as `new_world`.

```json
{"name": "reset", "arguments": {}}
```

### step

Lets the game time run: `ticks` or `seconds` (not both, 1 tick when neither is given). One call runs at most 2400
ticks (10 game minutes). More is capped, and the answer says `"capped": true`. The answer has the game time, the
game events of the step counted by type, and the errors of the game logic, if any.

```json
{"name": "step", "arguments": {"ticks": 100}}
```
```json
{"ticks":100,"elapsed":25.0,"time":25.0,"events":{"CREATURE_LAND":1}}
```

### world_summary

The game time and ticks, each keeper's gold, mana and creature count, and the rooms with id, type, owner, tile
count, bounds `[x1, y1, x2, y2]` and use (stored or used / capacity, by kind).

```json
{"name": "world_summary", "arguments": {}}
```
```json
{"time":25.0,"ticks":100,"keepers":[...],"rooms":[{"id":774,"type":"Lair","owner":3,"tiles":9,"bounds":[6,2,8,4],"use":{"lair":"0/9"}}, ...]}
```

### list_creatures

All creatures, or only those of `owner`: id, type, owner, tile, state, health, gold and task.

```json
{"name": "list_creatures", "arguments": {"owner": 4}}
```
```json
{"count":3,"creatures":[{"id":839,"type":"Imp","owner":4,"tile":[17,21],"state":"WORK","health":100,"gold":0,"task":"CLAIM_WALL@16,21"}, ...]}
```

### creature_info

One creature in more detail: also worker, exact position, target state, maximum health and gold, level,
experience, task target, whether it is in the hand, and the room it stands in.

```json
{"name": "creature_info", "arguments": {"id": 836}}
```
```json
{"id":836,"type":"Goblin","owner":3,"tile":[7,3],"state":"IDLE","health":100,"gold":0,"task":null,"worker":false,
 "position":[7.0,3.0],"targetState":null,"maxHealth":100,"maxGold":1000,"level":1,"experience":0,"taskTarget":null,
 "inHand":false,"room":"Lair"}
```

### tile_info

The terrain, owner, health, room and the things on a tile. The things are known as of the last tick.

```json
{"name": "tile_info", "arguments": {"x": 3, "y": 3}}
```
```json
{"tile":[3,3],"terrain":"Treasury","terrainId":4,"solid":false,"owner":3,"health":0,
 "room":{"id":768,"type":"Treasury","owner":3,"tiles":9,"bounds":[2,2,4,4],"use":{"gold":"5000/9000"}},
 "entities":[{"id":827,"kind":"object","type":"gold","gold":1000,"owner":3}]}
```

### spawn_creature

Places a new level 1 creature of a keeper on a tile that is not solid, like a level script does. `type` is a name
from `creatureTypes` (any case), `owner` is 3 or 4.

```json
{"name": "spawn_creature", "arguments": {"type": "Goblin", "owner": 3, "x": 12, "y": 20}}
```

The answer is the new creature, as `creature_info` gives it.

### drop_creature

Picks a creature up with its keeper's hand and drops it on a tile, through the game's own `pickUp` and `drop`. The
rules of the hand apply: only the keeper's own creatures, dropped on its own claimed land (workers also on
unclaimed floor), never on solid ground, water, lava or a door.

```json
{"name": "drop_creature", "arguments": {"id": 836, "x": 7, "y": 3}}
```

The answer is the creature after the drop.

### build_room

Builds a room on a rectangle of a keeper's own claimed floor, through the game's own `build`. The corners are
inclusive. The room costs its price a tile (100 gold on this level) from the keeper's gold.

```json
{"name": "build_room", "arguments": {"type": "Lair", "owner": 3, "x1": 10, "y1": 16, "x2": 11, "y2": 17}}
```
```json
{"cost":400,"gold":4600,"room":{"id":857,"type":"Lair","owner":3,"tiles":4,"bounds":[10,16,11,17],"use":{"lair":"0/4"}}}
```

## Real levels

`load_level` starts a campaign level of your Dungeon Keeper II installation on the real game code: the level's
map, objects, creatures, and its scripts (the triggers). The game logic systems are those of the game's own
`GameLoopManager`. You play the keeper, player id **3**. Time moves only when `level_step` is called. The synthetic
world and its ten tools stay as they are, and keep their own state next to the level.

The files are not part of the repository, and the server never copies them. It needs:

- The DK2 folder: the system property `mcpWorld.dk2`, else the environment variable `OPENKEEPER_DK2`, else the
  `DungeonKeeperIIFolder` of the game's `openkeeper.properties` in the working directory.
- The converted assets (the game's `assets/Converted`, made when you start the game once): the system property
  `mcpWorld.assets`, else the environment variable `OPENKEEPER_ASSETS`, else `assets/Converted` in the working
  directory. The server reads the interface texts from them, to give messages and speech their text.

If something is missing, `load_level` answers with a tool error that says what to set, for example `no Dungeon
Keeper II folder is configured: set the system property mcpWorld.dk2 or the environment variable OPENKEEPER_DK2 ...`.
The server keeps running and the other tools keep working. A level file that can't be read is an error as well.

```
OPENKEEPER_DK2=/path/to/dk2 OPENKEEPER_ASSETS=/path/to/OpenKeeper/assets/Converted \
  java -jar build/mcp-world/openkeeper-mcp-world.jar
```

With Claude Code, put both in the `env` of the server in `.mcp.json`.

The tools of a loaded level all start with `level_` (except `load_level`). They give a tool error `no level is
loaded, call load_level first` before the first `load_level`. Tiles are `[x, y]`, creatures are identified by their
entity id, as in the synthetic world.

### What the tools tell: open, fog and test mode

A server is started in one of three modes, with `-DmcpWorld.mode=open|fog|test`. No call can change the mode.

| Mode | What the keeper is told |
|---|---|
| `open` (default) | Everything, as before: the whole map, every creature, every player's gold and mana. |
| `fog` | As `open`, but `level_map`, `level_dig_path` and the Portal advice leave out what the keeper has not explored. The older switch `-DmcpWorld.fog=true` is the same. |
| `test` | No tool tells more than a player sees on the screen. For matches between agents, or against the computer player. |

A tile counts as seen by the game's own fog of war rules for player 3 (the same code the game's screen uses): once explored it shows what is on it; Sight of Evil and the level's script reveals count for as long as they last. In test mode:

- `level_status`: of another player only `id` and `creaturesSeen`; only the rooms that are the keeper's or have a seen tile (of another player's room the seen tiles, `partly: true` when that is not all, and never `use`); `flags` is empty and `errors` is left out.
- `level_creatures`: the keeper's own, and others only on a seen tile, without `gold`, `task`, `satisfaction` and `anger`.
- `level_tile`: an unseen tile is `{tile, seen: false, tagged}`. `tagged` is the keeper's own tag.
- Another keeper's Dungeon Heart has `looks` instead of `health` and `maxHealth`: `81-100%`, `61-80%`, `41-60%`, `21-40%` or `0-20%`, wherever it is described. Dungeon Keeper II shows no number for it, only a Heart that looks more decayed for every fifth of its health it has lost. Another keeper's doors, traps, floor and walls have no health at all, only that they are there; a creature's health is over its head for all to see.
- `level_attacks`: only pairs of which the keeper sees both. In the `attack` events an attacker that is not seen is `{kind: "unseen"}`.
- `level_tasks`: only the keeper's, only tasks on seen tiles, without the task `id` (the game numbers the tasks of all players in one row).
- `level_events`: the flag changes of the level's scripts are not logged, nor the sounds for other players, nor sounds for everybody on a tile the keeper does not see. Such an event takes no number either.
- `level_tag_tiles` answers `tagged` for the tiles the keeper sees and `blind` for the others. A blind tile looks tagged to the keeper whatever is there, and the imps dig what turns out to be diggable. That is how the game's own screen treats a drag into the dark.
- Every other action is refused on a tile that is not seen (`not explored`), without saying what is there. Only Sight of Evil can be cast into the dark. A creature that is not seen is `no creature with id`, as if it did not exist.
- `level_step` leaves `errors` and `problems` out.
- `level_run`, `level_errors`, `level_hash` and the set-up tools are not served at all: they look behind the game. A referee's server gets them back with `-DmcpWorld.referee=true`. The switch only adds those tools, the answers of the others stay as a player's. A match script that hands the server to a player must not pass those tools on.

**A call costs game time.** In test mode the headless level runs on before a call is carried out: 1 game second before a read (`level_status`, `level_map`, ...), 2 before an action of the keeper (`level_tag_tiles`, `level_build_room`, ...). A player has no pause to think in either. The same calls still give the same game. `load_level`, `level_step`, `level_run` and the referee's tools cost nothing. `-DmcpWorld.callCost=look,action` sets other numbers in any mode (`0` for none; the default outside test mode). The files of `level_run` are kept up while a call is paid for. `load_level`, `level_status` and `level_summary` answer `mode: "test"`. `level_hash` is of the whole game in every mode. With `-DmcpWorld.referee=true` every tool has the argument `_referee` in its schema, in every mode, and a call with `_referee: true` costs nothing: it is for the looks of a harness (the events after a wait, say), which must not pass that argument on from a player.

Two things test mode does not hide: the entity ids are the game's own, so a new id of the keeper's tells roughly how many things the whole game has made; and `reachableBy` of the keeper's own tasks is the game's own path finding, which knows the real map.

`TestModeLeakTest` proves it: two games of the skirmish map Small are run the same way, in one of them things are put where keeper 3 does not see (creatures, a room, land, gold, mana, a trap, a door, loose gold, tags, an attack, dug out rock), and every tool of the headless server is called in both. Every answer must be the same. The same calls in open mode do differ, which shows that the test can tell. A tool that is added must be put into that test (or on the referee's list), a check fails otherwise.

### load_level

Loads a level and makes it the current one (a level that was loaded before is stopped). `level` is a number such as
`1` or `6a`, or the name of a map file such as `level1` (any case; `Level 1` works too). Optional: `seed` (of all the
randoms of the game logic, default 1: the same level, seed and calls give the same run, see `level_hash`) and `substeps` (1 to 8, default 1,
**experimental**): the whole logic manager runs this many times per logic tick, each with a smaller time step. Leave it
at 1: the game moves the creatures in its logic tick, once a tick. Systems that count their calls rather than time
(movement, triggers, the keeper AI) run `substeps` times as often per game second with more, so what you see then is an
artifact of this harness.

Without `players` and `computer` the level is played as in the campaign: all its players are in the game, and the
computer plays the keepers that the level itself gives to it (the rival keepers of the campaign levels; nobody on a
skirmish map). To set up a skirmish game:

- `players`: the keepers that play, such as `[3, 4]`. As in a skirmish game the last keeper standing wins, and the
  other keepers of the map are left out.
- `computer`: the keepers that the computer plays, such as `[3, 4]`. Keeper 3, the keeper of the tools, can be one of
  them: then the computer plays and the tools watch (they can still act for keeper 3).
- `personality`: the computer player type of the keepers in `computer`, as the skirmish lobby offers them:
  `MASTER_KEEPER`, `CONQUEROR`, `PSYCHOTIC`, `STALWART`, `GREYMAN`, `IDIOT`, `GUARDIAN`, `THICK_SKINNED` or `PARANOID`.
  Without it each of those keepers plays with the settings that the level file has for it.

Two settings of the game change the rules, and the server takes them from the user settings of this machine
(`openkeeper.properties` in `.OpenKeeper` of the user's home): `computerPlayer` (the computer plays at all, default on)
and `unfinishedExtras` (what Dungeon Keeper II has but never uses, default off). Both can be given as arguments, for
this server process and without saving them; `computerPlayer` is turned on when `computer` is given. The answer shows
what holds under `settings`, so that two runs can be told apart, and `campaign` says whether the level is played with
what only a campaign level has (a level whose name is `level` and its number).

```json
{"name": "load_level", "arguments": {"level": "Small", "computer": [3, 4]}}
```
```json
{"level":"Small","seed":1,"substeps":1,"map":{"width":48,"height":48},"ticksPerSecond":4.0,"keeper":3,"campaign":false,
 "players":[{"id":1,...}, {"id":2,...}, {"id":3,"gold":3000,"mana":0,"creatures":4,"computer":"level"},
            {"id":4,"gold":3000,"mana":0,"creatures":4,"computer":"level"}],
 "settings":{"computerPlayer":true,"unfinishedExtras":false,"animationInterpolation":true},
 "roomTypes":["Treasury","Lair","Hatchery", ...]}
```

### level_step

Like `step`: `ticks` or `seconds`, at most 2400 ticks a call. The answer has the game time, `newEvents` (how many
events the step caused) and the first 50 of them, and the errors of the game logic, if any. The scripts of the level
run as time passes: speech, messages, flags, new creatures, the end of the level.

`problems` is there when something went wrong in this step: how many `exceptions`, `errors` and `warnings` the game
threw or logged. `level_errors` says what they were.

### level_run

Lets the level run for `minutes` game minutes in one call (at most 600), for a run that nobody steers in between: a
computer player against another, an idle keeper, a soak run. What happened is written as numbers to two files in the
folder `out` (default `mcp-runs/<level>-seed<seed>` in the working directory of the server), and the answer stays
short: the game time, `speed` (game seconds per real second), the folder, the number of rows, each player's last
`gold`, `mana`, `cr_total` (creatures), `tiles_owned` and `heart_hp`, the `result` and, if there were any, how many
`problems` the game logged (see `level_errors`). A further call with the same folder goes on with the same files, a
call with another folder starts new ones. Files that are in the folder are replaced.

- `samples.csv`: `tick,player,metric,value`, a sample at tick 3, then every `every` ticks (default a game minute)
  and at the end of the call. The metrics, for each player: `gold`, `mana`, `cr_total`, `cr_<creature id>`,
  `tiles_owned`, `tile_<terrain id>` (the tiles of the player by terrain, the rooms are terrains), `heart_hp`, and
  counted from the first recorded tick: `gold_in`, `gold_out`, `mana_in`, `mana_out` (the sums of the rises and drops
  per tick), `arrivals`, `gone`, and the creature ticks by state, `st_<state>` for the creatures and `sti_<state>` for
  the imps (`WORK_MOVING` is a creature in `WORK` that still walks to it).
- `events.csv`: `tick,player,event,id,detail`: `arrive`, `gone` and `owner_change` of a creature (`id`: the creature
  type; `detail`: the entity, or the owner before), `gold_drop` and `mana_drop` (`detail`: the amount) and `defeat`.

Ticks of the level that pass outside `level_run` (`level_step`) are not counted in the sums.

```json
{"name": "level_run", "arguments": {"minutes": 30, "out": "runs/small-seed1"}}
```
```json
{"level":"Small","seed":1,"fromTick":0,"ticks":7200,"time":1800.0,"realSeconds":41.3,"speed":44,
 "folder":"/home/me/runs/small-seed1","rows":{"samples":3120,"events":412},
 "players":[{"id":3,"gold":21050,"mana":48211,"cr_total":23,"tiles_owned":402,"heart_hp":100000}, ...],
 "result":{"ended":false,"won":false}}
```

### level_errors

What went wrong in the loaded level since `load_level`. The game logs and swallows what its systems throw and goes on,
so a run can look fine and still be broken. This lists every exception of the game logic and every WARNING and ERROR
line that the game wrote to its log. The same problem is listed once, with its `count` and the game time of the
`first` and the `last` time: an exception is the same when its class and the top of its stack are, a log line when
its logger and its text without the numbers are.

Optional: `full` (true: all problems, and each exception with its whole `stack`; by default the first 20, an exception
with `at`, the top frame of its stack), `kind` (`exception`, `error` or `warning`) and `clear` (true: forget the
problems after this answer). At most 200 different problems are kept, the rest is only counted (`notKept`).

```json
{"name": "level_errors", "arguments": {}}
```
```json
{"exceptions":412,"errors":0,"warnings":3,"different":2,
 "problems":[{"kind":"exception","source":"CreatureAiSystem","text":"java.lang.NullPointerException: ...","count":412,
              "first":61.25,"last":164.0,"at":"toniarts.openkeeper.game.controller.creature.CreatureController.x(CreatureController.java:1)"},
             {"kind":"warning","source":"TaskManager","text":"...","count":3,"first":12.5,"last":90.0}]}
```

### level_hash

A fingerprint of the whole state of the loaded level: every component of every entity, the players and the flags of
the level. Two runs of the same level with the same `seed` and the same calls at the same ticks have the same hash, so
the hash proves that a run was repeated, and two hashes that differ show that something changed the game: another
seed, another build, another setting.

Optional: `detail` (true: `parts`, the hash of each part of the state: `time`, `players`, `flags` and one part for each
component type that an entity has, such as `Position`), `part` (the name of a part: also its content as `lines`, one
line an entity with its id and the component) and `limit` (the most lines, default 100). To find where two runs part,
step both and compare `parts`, then read the part that differs first.

```json
{"name": "level_hash", "arguments": {}}
```
```json
{"level":"level1","seed":1,"ticks":2400,"time":600.0,"hash":"455fe6085872f84e"}
```

### level_status

The game time, each player's gold, mana and creature count, `result` (`ended`, `won`), the `flags` of the level that
are not 0, the rooms (as in `world_summary`) and the errors of the game logic, if any. `callToArms` is the keeper's
Call to Arms banner, `{tile: [x, y], calls, fightsWithin}` while one is up (`calls`: how often it has called its creatures;
`fightsWithin`: how many tiles round it the keeper's creatures begin a fight; `heldBack: {n, at}` only when fighters farther
out have an enemy beside them and do not hit back, `level_summary` has a `todo` line for it), `null` when there is none (see `level_call_to_arms`).

A room with `collapsed: true` (and a `note`) is the ruin of a Hero Gate that the level's script has shut: no hero comes
out of it any more. The game lets the imps claim a ruin like floor, never a gate that stands, so a Hero Gate that has
become the keeper's own is a shut one too. `level_tile` says the same of the room on its tile, and `level_tasks` marks
the claim of a ruin with `collapsedGate: true`.

Each player also has `manaIncome` and `manaExpense`, what the game adds to and takes from the mana each game second
(see `manaPerSecond` of `level_summary`). A keeper whose game has ended has `defeated` (`true`: its Dungeon Heart is gone;
`false`: it has won), and a keeper that is out is also logged as a `defeated` event, see `level_events`.

`portal` is the creature limit of the keeper's portals, from the game's own `PortalCreatureLimit`: `attracted` (living
creatures that came through a portal; imps and creatures present from the level start do not count), `capacity` (what
the portals support, 0 without a portal) and `full` (`attracted >= capacity`: no new creature arrives). Use it to
answer "why do no more fighters come?". Without the component all three are `0`/`0`/`true`.

`heartHealth` and `heartMaxHealth` are the health of the keeper's Dungeon Heart *object*, the thing the enemy creatures
attack (the same as the heart icon of the game, there in percent), `null` when the keeper has no heart any more (it was
destroyed: the level is lost). **This is not the `health` of `level_tile` on a heart tile**: that is the health of the
*tile* (10000, the wall strength), it stays at 10000 while the heart is dying. Read the heart HP here, or from the
heart entity in `level_tile` (below).

`flashedTiles` lists the tiles the level lets flash for the keeper right now (the tutorial hints, such as "dig here"),
as `[[x, y], ...]` row by row, `flashedCount` is their number. The key is always there, `[]` and `0` when nothing
flashes. They are the tiles for which `level_tile` says `flashed: true`; a tile that flashes for another player is
not listed. At most 200 tiles are listed, `flashedCount` tells the whole number (the levels never flash more at once,
the limit is only a safeguard). A flash that is switched off or timed out is gone from the list. No scan with
`level_tile` is needed. The time a timed flash has left is not reported.

### level_summary

The situation in one call, a few hundred tokens: use it for orientation instead of several reads. No arguments. Fields
that are empty or zero are left out, apart from `gold`, `mana` and `heart`.

| Field | Meaning |
| --- | --- |
| `time`, `paused` | Game seconds; `paused` only when it is |
| `gold`, `mana`, `heart` | `heart` is `health/max` or `destroyed` |
| `enemyHearts` | The Dungeon Hearts of other keepers that the keeper has seen: `owner`, `tile` and `health` (`health/max`), in test mode `looks` instead |
| `manaPerSecond` | `income` and `expense`: what the game adds and takes each game second (the two figures of the HUD: the heart and the keeper's tiles and rooms against upkeep). A part that is 0 is left out. A cast is not in it, and at the mana maximum the income is lost |
| `recharging` | The keeper's spells that recharge, with the game seconds until they can be cast again. Of the original spells only Inferno, Turncoat and Chicken have a recharge time |
| `payDay` | `in` (game seconds, left out before the clock starts) and `cost` |
| `creatures`, `imps` | Per type: `n`, `levels` (`1x2 3x1`: two of level 1, one of level 3) and how many are `idle`, `working` (every other activity, also eating and sleeping), `fighting`, `fleeing`, `unhappy` (counts apart), `unconscious`, `captive`, `hand` |
| `captured` | Own creatures that an enemy holds in its Prison or Torture Chamber, by type. They count nowhere else: not as fighters and not as unhappy |
| `satisfaction` | The fighters that are not content: `angry`, `unhappy` and `close` (not unhappy yet, a reason at 50 % of the unhappy threshold or over), each `{n, and the number of them per reason: hunger, lair, work, pay, other, general}`. A creature with two reasons counts in both. Left out while all are content |
| `unreachableTasks` | Open tasks that no idle imp can get to (of the oldest 100) |
| `rooms` | Type to the tiles of each room |
| `workshop` | Only while an ordered door or trap waits and nobody makes it: why. No Workshop, crates all over it, no creature that likes the work, or what each of them does instead (hungry, asleep, in the hand, under Call to Arms, making its lair) |
| `portal` | `creatures/limit` |
| `portalSearch` | Left out once the keeper has three Portals, or has one and nothing tells where another may lie. `mirrored`: for a keeper with one or two Portals the places `{tile, distance, tag}` where the next one may lie when the map is laid out alike on both sides, as many of the maps for several keepers are: the mirror images of its own ones within 40 tiles of its Heart, not on the enemy's side, nearer than any unclaimed one in sight, not seen and not ordered yet. Only the size of the map and what the keeper has go into it. `tag` has the rectangles of the way for `level_tag_tiles`. `wayOrdered`: the way to the nearest one seen is tagged or open already. `yours` (how many Portals the keeper has), `seen` (the unclaimed ones it has seen, the nearest first: `tile`, `distance` from the Heart) and, only while it has none and has seen none, or the nearest one seen is more than 10 tiles from the Heart, `tunnels`: up to three straight tunnels to dig next, `tag` (`[x1, y1, x2, y2]` for `level_tag_tiles`) and `tiles` (to dig). A Portal is 3 x 3, so it can only lie where such a block was never seen; the tunnels clear the ground near the Heart first and lie so that none can hide between them. Tagged tiles count as dug: `ordered` says how many search already, `far` how many of those lead away while ground near the Heart is unsearched. `sightOfEvil`: where the spell shows the most of what is left, when it can be cast. `searched: true`: the imps can dig to nothing more. It is worked out from what the keeper has seen, it never says what lies in the dark, but it is left out on a level that has no Portal at all |
| `enemies` | `near`: enemies on or within 6 tiles of our land, by type and owner; `elsewhere`: how many others are in sight |
| `strength` | `ourFighters` and `knownEnemies`: `n`, `health` (sum), `meleeDamage` (sum of one hit of each), `levels` (sum). Plain sums, no prediction. Fighters are all but the imps |
| `approaching` | Enemy fighters that come near home: `count`, `types` (`{"Goblin (p4)": 3}`), `tile` of the nearest, its `steps` `to` the `Dungeon Heart` or a room, `fightersAtHome`, and `home`: whether those are `stronger`, `unclear`, `weaker` or `noFighter`. See the `enemies_near` events |
| `attack` | What is attacked now, as `level_wait` tells it. `home` is `false` when all of it goes on away from the keeper's rooms. What the summary showed wakes no wait |
| `events` | The newest 5 messages, speeches, attacks and end since the last summary, `more`: how many older ones are left out |
| `result` | `{won}` once the level is over |

**Fog of war:** enemies count only on tiles the keeper has explored, by the game's own fog rules applied to what the
keeper owns and what its creatures have seen since the MCP began to watch. The other reading tools (`level_creatures`,
`level_attacks`, `level_tile`) read the game without the fog, as before; `level_map` does too unless the game was started
with its fog, so it can show what this summary does not count.

**Numbers a player reads off the screen.** `goldCapacity` is what the Treasuries and the Dungeon Heart hold; gold over it stays on the floor. `roomUse` is `{"Lair lair": "3/9", "Treasury gold": "3000/16000"}`: used and capacity of each kind of room, summed over the keeper's rooms. Those who research are counted from their tasks, on their way or at it: the game's Library only counts those that stand in it. `prison` is only there while the Prison door is closed (it then takes no prisoners; `level_status` and `level_tile` say `open` for a Prison of the keeper). `nextCreatureIn` is the game seconds until each of the keeper's Portals lets its next creature in, the soonest first: the wait is the level's pause plus the square of the creatures that Portal has brought. It is left out when the creature limit is reached, and a creature only comes if one of the pool has what it needs (`level_portal_creatures`).

**`todo`.** At most four lines, only when true, the most urgent first: an attack at home that nobody answers, or that the fighters there are too weak for (fighters that fight elsewhere do not count, one that stands within 4 tiles of the attacker between two blows does); enemies on their way that the fighters at home are not stronger than; fighters that lie knocked out, with the seconds left and what helps (imps carry those on own land to their lairs, the hand can't); six or more fit fighters and a known enemy Dungeon Heart (attack it with `level_push`, or what to tag first), or a tunnel about to break through with fewer; a Call to Arms banner with no enemy in sight of it; angry or unhappy creatures with the reasons; a Library, Training Room or Workshop too small for its furniture, where nobody can work; fewer than three free beds while the Portals still bring creatures (nobody comes while one creature has no bed), with the floor that takes a Lair (floor near enemies in sight is never offered, nor the only way between two own areas); no Portal, with where one is or which tunnels to dig (not while such a tunnel is ordered and imps are on it); three or more tiles of the keeper's land that an enemy claimed in the last 3 minutes, and how to get them back; full Treasuries (and for how long), or 20000 or more of gold or mana unspent, with what they buy: for mana the one best spell now with its price and place; the next room of the order that won the most scripted games (Lair, Hatchery, Combat Pit of 5 x 5, more Lair, Library, Training Room, then more of them; a Treasury first when the room costs more than the Treasuries hold), as a whole `level_build_room` order with `dig` on the ground that takes the least digging, while fewer than two rooms are ordered ahead; fewer than 4 gold tiles tagged, with the next gold to tag; a Library where nobody researches; two or more idle imps with orders they can't reach, or with nothing ordered; a second and third Portal, right after the beds, with where one lies or may lie; 5000 gold or more unspent; three or more fighters and none of them at home; something attacked away from home. It is what a player would see at a glance. It only reads what the keeper sees or has seen, so it gives no knowledge that the screen does not.

### level_creatures

All living creatures. Filters, all optional, they combine: `owner` (a player id, or `me`, `enemy`, `neutral` as in `level_map`), `type` (`Imp`, `Goblin`), `state` (`idle`, `working`,
`fighting`, `fleeing`, `unconscious`, `captive`, `hand`, `unhappy` (angry ones too), `angry`, `close` (content, but a
reason is at 50 % or over) or a state name as listed), `idle: true`, the area
`x1`, `y1`, `x2`, `y2` (all four). `short: true` lists only id, type, owner, tile, level, state and `health` as
`current/max`, plus `satisfaction` and `anger` only for those not content. The keeper's fighters also have
`satisfaction` (`normal`, `unhappy`, `angry`: the game's own mood state) and `anger`, only if a reason is at 50 % of the
unhappy threshold or over: `{hunger, lair, work, pay, other, general}` in percent of that threshold, the biggest first
(100 is unhappy, 200 angry; `other` is slaps, the hand and torture, `general` Casino losses). Each creature has: id, type, owner, tile, whether it is in the hand, worker, level, state, health,
maximum health, gold and task. The dead are left out unless `dead: true` asks for them. A creature that has died (it stays in the game as a corpse for a while) has `health: 0`; its
`maxHealth` and `state` are `null`, because the game removes those components when a creature dies. `health` is a number
for every creature in a level; only `maxHealth`, `state`, `level`, `gold` and `task` can be `null`.

### level_map

The map in one call, read only. Use it instead of asking `level_tile` tile by tile. All arguments are optional.

`x1`, `y1`, `x2`, `y2` (all four) keep a rectangle, default the whole map. What the call answers depends on the rest:

**Overview** (no filter, no `details`): `area`, `map` and `legend`. `map` is a list of rows: first the x ruler (one line per digit, read top down), then one row per y with its number in front and one character per tile. `legend` lists only the characters that occur. Own rooms are upper case, rooms of others lower case; creatures are not drawn (see `level_creatures`).

```json
{"fog": "off", "area": [9, 8, 14, 10], "map": ["    11111", "   901234", " 8 XXXXXX", " 9 ##DDD$", "10 ++DDD:"],
 "legend": {"+": "Claimed Path (mine)", "$": "Gold", "X": "Impenetrable Rock", "#": "Rock", ":": "Dirt Path",
            "D": "room Dungeon Heart (mine)"}}
```

With the fog on the overview also has `explored`, about the whole map and not only the asked area:
`{"tiles": 310, "of": 2304, "area": [5, 5, 22, 21], "darkBeyond": ["east", "south"]}`. `area` is the rectangle around all
the keeper has seen, `darkBeyond` the sides where the map goes on past it: where to tunnel to find more.

**Filtered hits** (at least one filter, all must hold):

| Argument | Tiles |
| --- | --- |
| `terrain` | of this terrain name (`rock`, `dirt path`, `water`, `lava`, ...; case and spaces do not matter) |
| `has` | `gold` (a seam with gold left; loose gold on the floor is not meant), `gems`, `trap`, `door`, `room` |
| `room` | of rooms of this kind (`lair`) |
| `owner` | `me`, `enemy` (other keepers and heroes) or `neutral` (ownable terrain and rooms of nobody's keeper) |
| `tagged`, `flashed` | tagged for digging, flashing for the keeper |
| `damaged` | owned walls, floor and room tiles, or a door on them, below full health |
| `diggable` | the dig tool can tag them (the game's tagging rule). Whether an imp gets there is `level_can_dig` |
| `buildable` | own floor where the game's room placement builds now: claimed, no room, nothing in the way. Gold is not checked, bridges are not meant |
| `claimable` | free floor beside ours that the imps can claim (the game's claim rule, no rooms, no walls) |
| `near` `[x, y]`, `radius` | sorted by distance from the tile (steps, diagonals count 1); `radius` drops the tiles further away |
| `limit`, `countOnly` | at most this many groups (default 20; `cut` says how many were left out), or only `groups`, `tiles`, `gold` |

A boolean filter that is `false` is as if it were not given. The answer has `groups`, `tiles` (all matching tiles), `gold` (in the seams among them) and `hits`. A room instance of the game is one hit (`room`, `id`, `owner`), other tiles are joined with their neighbours of the same terrain and owner (`terrain`, `owner` if the terrain can be owned). Each hit has `tiles`, `rects` (`[x1, y1, x2, y2]`, they cover the hit exactly, ready for `level_tag_tiles` and `level_build_room`), and `gold`, `distance`, `things` (doors and traps) where they apply. Largest first, with `near` the closest first.

```json
{"fog": "off", "groups": 2, "tiles": 25, "hits": [
  {"room": "Lair", "id": 774, "owner": 3, "tiles": 16, "rects": [[17, 42, 20, 45]]},
  {"room": "Lair", "id": 790, "owner": 3, "tiles": 9, "rects": [[30, 12, 33, 13], [30, 14, 30, 14]]}]}
```

**Details** (`details: true` with a rectangle of at most 100 tiles): `groups` of equal tiles with `terrain`, `owner`, `room`, the flags that are true (`tagged`, `flashed`, `damaged`, `buildable`, `claimable`, `diggable`, `blocksBuilding`: something stands there that no room can be built on), `things`, `tiles`, `gold` and `rects`. Filters restrict the tiles; `limit` and `countOnly` do not go with it. Use it when a room is refused or imps do not dig.

**Fog of war.** Every answer says `fog`: `"off"` (the default, the whole map) or `"on"`. Only the start of the game switches it on, no call can: `./gradlew runWithMcp -PmcpFog` (the headless server: `-DmcpWorld.fog=true`). With it, a tile the keeper does not see is `?` in the overview, is in no hit and reads `notExplored` in details; a room of another keeper that is only partly seen shows the seen part with `partlyHidden: true`. `level_summary`, `level_compare_strength`, `level_can_dig` and `level_line_of_sight` always keep their own fog, so with the map's fog off they can contradict the map: they say "not explored" or count no enemy where the map shows everything.

### level_tile

For one single tile; for an area or a search use `level_map`, never a loop. The terrain, owner, health, gold (of a seam), `tagged` (tagged for digging by the keeper), `flashed` (the tile flashes
for the keeper, as a script does with `flashTiles`; it is true until the flash is switched off or its time is over),
the room and the things on a tile, as `tile_info` does. Every thing on the tile that has health (creatures, doors, traps
and the Dungeon Heart object) has `health` and `maxHealth`; the Dungeon Heart object is also marked `heart: true`. The
tile's own `health` is that of the terrain, not of the things on it. The `type` of a door or trap is its name (`Hero Barricade`). A door also has `locked` (see `level_lock_door`).
A door or trap that is only ordered has `blueprint: true`: the Workshop has still to make it and an imp to put it up, and nobody is stopped by it. `level_map` with `details` says `door Barricade blueprint`.

### level_research

`level_research` (no arguments, read only) tells what the keeper researches: `current` (the entry that the Library works on, with
`progress` and `points`, or `null` when nothing is left), `researchedCount` and the `order` of the level, one entry per row of its
research order with `type` (room, door, trap, spell), `name`, `researched`, `upgraded`, `progress`, `points` and `current`.
It works in the headless world and in the running game.

There is **no tool to set the research order**, on purpose: the game has none for the keeper either. The Library researches
the first entry of the level's order that is not researched yet, then upgrades the spells in the same order
(`PlayerResearchControl.setNextResearchTarget`); a player can only get entries researched earlier by the level script or by
finding them. A tool that picks the next entry would change the game, not drive it, so it is not built (documented gap).

`shelves` is `books/room for books` of the keeper's Libraries. `researchers` is how many creatures are at research at this moment, `researchersAway` how many more like to and sleep, eat, fight or walk now. `blocked` is there only while nothing is researched, and says why: no Library; a Library without a Book Case (one stands only on a tile with Library on all eight sides, so it takes a block of 3 x 3 tiles, and without one a finished spell has no place); full shelves (a bigger Library helps); nobody at it, with the creatures that like to; or nothing left to research.

### level_possess, level_possessed, level_release, level_possessed_walk, level_possessed_attack, level_possessed_cast

An agent takes over one of its creatures and leads it with commands that run by themselves on the game thread, one step
each logic tick. It is the game's own possession: the Possession spell (it must be researched,
the cast and then the mana every second are paid, the creature's AI is off), and the movement, melee and spells go
through the same methods as the input of a player. What differs: the game's client is **not told**, so in the running
game the watching user's view stays where it is, the keeper does not count as being in a creature (level camera moves
play as usual) and the possession screen is not shown. A player who casts Possession while the agent holds a creature
takes precedence: the agent's creature is released. While the player possesses, `level_possess` is refused.
`level_cast_spell` refuses Possession.

| Tool | Example | What it does |
| --- | --- | --- |
| `level_possess` | `{"id": 41}` | Casts Possession and waits until it takes hold |
| `level_possessed_walk` | `{"x": 20, "y": 31}` or `{"path": [[20,30],[21,30]]}` | Walks by path finding, or exactly along the tiles (no diagonals; a blocked one ends it with `blocked at [x, y]`, no way round). `speed`: run (default), walk, creep |
| `level_possessed_attack` | `{"target": 57}` | Follows an enemy creature and hits it until `defeated` |
| `level_possessed_cast` | `{"spell": 1, "target": 57}` or `{"spell": "...", "x": 20, "y": 31}` | Turns and casts one of the creature's spells once (`spells` in the answers: name, aims, range, ready). Creature spells cost no mana, they recharge. A spell flies at a creature in view near the tile, as for a player. It does not walk into range |
| `level_possessed` | `{"waitSeconds": 10}` | State, health, tile, mana, the command and `lastCommand {kind, result}` |
| `level_release` | `{}` | Gives the creature back to its AI |

A new command replaces the running one. Each command waits up to `waitSeconds` (default 10) game seconds for its end.
The creature is **released by itself**, and then fights or flees by its own AI, when its health falls below
`minHealth` percent (default 30), when it is attacked while no command runs, after `idleSeconds` (default 60 game
seconds) without a command, when the mana runs out, when a Fear Trap frightens it (`released by the game`), or when it dies, is knocked out or picked up. `reason` says which.
In a running game time goes on between two calls: a creature possessed in the middle of a fight is released as
"attacked" unless its command is there at once, so possess before the fight.

Two limits are strict and can only be loosened at the start, no tool changes them: the system properties
`-DmcpWorld.possessionFree=true` (no mana, neither cast nor drain; the spell must still be researched) and
`-DmcpWorld.possessionMany=true` (several creatures at once, then give `id`). For the game:
`./gradlew runWithMcp -PmcpPossessionFree -PmcpPossessionMany`.

### level_attacks

Who attacks whom right now: the pairs `{attacker, target}` of the attack targets that the creature AI has set (a
creature that is still walking to its target counts, the target is set when it is chosen). Both sides have `id`, `kind`,
`type`, `owner` and `tile`; the target also has `health` and `maxHealth`, and `heart: true` when it is a Dungeon Heart.
`targetOwner` keeps only the attacks on the things of one player: `{"targetOwner": 3}` is "what is attacking me".
The answer has `count` and `attacks`, ordered by attacker id. Example:

```json
{"count": 1, "attacks": [{
  "attacker": {"id": 812, "kind": "creature", "type": "Dwarf", "owner": 1, "tile": [10, 14], "health": 90, "maxHealth": 90},
  "target": {"id": 77, "kind": "object", "type": "13", "heart": true, "owner": 3, "tile": [10, 12], "health": 640, "maxHealth": 1000}}]}
```

### level_compare_strength

Before an attack: whom to send, or are these fighters stronger than what stands there? `x`, `y` is the place, `radius`
(default 8, Chebyshev tiles, walls ignored) how far around it enemies count. `ids` (optional) are the keeper's creatures
that would go; without them the tool proposes a group.

The sums are the ones of `strength` in `level_summary`: `n`, `health` (now), `meleeDamage` (one hit of each), `levels`.
`verdict`: `stronger` (health and damage both at least 1.25 times the enemies'), `weaker` (both lower), `unclear`
(anything between), `noEnemySeen`, `unknown` (nothing seen and the place is not explored), `noFighter`. Only enemy
fighters the keeper sees are counted (no imps, nobody knocked out or captive). `skipped` names the ids that do not
count and why: imp, dead, unconscious, captive, in your hand, not your creature. An unknown id and a hidden enemy
read alike.

The numbers leave out abilities, spells, ranged attacks, traps, doors, walls in between and enemies you do not see.

```json
{"verdict": "weaker", "text": "You are weaker, do not attack like this. Fighters 1 vs 4, health 300 vs 1900, damage 40 vs 260.",
 "us": {"n": 1, "health": 300, "meleeDamage": 40, "levels": 1}, "enemies": {"n": 4, "health": 1900, "meleeDamage": 260, "levels": 16},
 "radius": 8, "note": "Sums of fighters only. Not counted: ..."}
```

**Without `ids`** the answer has `group` `[{id, type, level, health}]`: the fewest of the keeper's available fighters
whose health and damage are both at least 1.5 times the enemies' (`reserve`), of equal sizes the nearer ones (tiles to
`x`, `y`, walls ignored). `us` sums the group, `available` counts the fighters it was chosen from. There is no `group`
when no enemy is counted (`noEnemySeen`, `unknown`) or when all `available` ones are not enough; `us` then sums all of
them and `text` says so (`verdict` can still be `stronger`: above 1.25, below the reserve). If the group would be
enough only with the angry or very hungry ones, `text` says that too: feed or calm them first, or name them by `ids`. `leftOut` counts who is not
available:

| `leftOut` | Who |
| --- | --- |
| `imp, not a fighter`, `dead`, `unconscious`, `captive`, `in your hand, drop it first` | as in `skipped` |
| `injured` | 40 percent of their health or less, as `level_gather_fighters` |
| `sleeping` | asleep or recovering in the Lair |
| `fighting or fleeing` | in a fight already |
| `angry` | angry (see `satisfaction` in `level_creatures`): it may leave or rebel |
| `very hungry` | hunger at 100 % of the unhappy threshold or over (`anger.hunger`) |

```json
{"verdict": "stronger", "text": "Send these 1 of 12 available, the rest can stay. Fighters 1 vs 1, health ...",
 "group": [{"id": 71, "type": "Goblin", "level": 4, "health": 520}], "us": {...}, "enemies": {...},
 "reserve": 1.5, "available": 12, "leftOut": {"imp, not a fighter": 4}, "radius": 8, "note": "..."}
```

### level_can_dig

Before tagging: can the imps get there and dig? `x1`, `y1` is a tile; with `x2`, `y2` a rectangle (at most 200 tiles).
`level_tasks` says this only for tasks that are tagged already. It asks the game's own `DigTileTask.isReachable` for
every imp of the keeper that can work (busy ones too; not in the hand, not knocked out or captive) and tags nothing.

`now` are the tiles an imp can dig now, `afterOthers` the ones that become reachable once tiles of the same rectangle
are dug (so tag them together; gem seams never give way). Tiles outside the rectangle are taken as they are. `no`
groups the others by reason, `why` explains the reasons that occur:

| reason | Meaning |
| --- | --- |
| `notExplored` | hidden by the fog, nothing else is told |
| `alreadyOpen` | open floor |
| `notDiggable` | the tile cannot be tagged, such as impenetrable rock |
| `foreignWall` | a wall of another keeper that cannot be tagged |
| `noFloorBeside` | no explored open tile beside it |
| `noPathForImps` | open tile beside it, but no imp can get there (or its spots are full of loose gold) |
| `noImp` | no imp that can work |

The way to an open tile beside the target may cross terrain that is not explored.

```json
{"canDig": false, "summary": "No: no open floor beside it, dig the way to it first", "no": {"noFloorBeside": [[14, 38]]},
 "why": {"noFloorBeside": "no open floor beside it, dig the way to it first"}}
```

### level_dig_path

Which tiles to dig and claim to get from our land to a tile (`toX`, `toY`; `x`, `y` for another start, which counts
itself). It names the way and tags nothing. The way has as few tiles to dig as possible (a tile with much health counts a
little more), then few steps and turns, over orthogonal neighbours. What can be dug is the rule of `level_can_dig`; the
fog is the switch of `level_map` (off by default, unlike `level_can_dig`; with it, unexplored tiles are in the way).

```json
{"name": "level_dig_path", "arguments": {"toX": 14, "toY": 24}}
```
```json
{"reachable": true, "from": [14, 25], "to": [14, 24], "digTiles": 1, "claimTiles": 0,
 "path": [{"dig": [14, 24, 14, 24]}], "tag": [[14, 24, 14, 24]]}
```

`path` is in order from the start, each entry a straight rectangle `[x1, y1, x2, y2]` to `dig` or `claim` (floor that is
already ours is not listed). Each rectangle of `tag` is a `level_tag_tiles` call as it is. `claimTiles` counts the floor to
claim on the way; dug tiles are claimed afterwards too.

Water, lava, rock, gems, another keeper's walls, locked doors, doors that are not ours and every Barricade, ours too, are in the way. A way round them through the unexplored, however long, is taken first (`reachable: "unknown"`). Then the answer is
`reachable: false` with `reason` and `blocked` `[{why, rect}]` (at most 8), the obstacles of the way that has fewest of them;
if water or lava alone block it, the reason says so (bridges are not planned).

With the fog on (`fog` and `test` mode) nobody knows what the unexplored tiles are. A way that only they block has
`reachable: "unknown"`: `path` has a `{"blind": [x1, y1, x2, y2]}` step for each stretch through the dark, and `tag` holds
those rectangles too. Tagging them is what a player does: the imps dig what can be dug and the keeper sees what they find.

### level_line_of_sight

Where to drop a ranged fighter: is the line from the tile `x`, `y` to the tile `toX`, `toY` or to the creature `id`
free? It asks the game's `hasLineOfSight`: rock and walls block it, doors and creatures do not. It does not check the
range or whether the fighter has a ranged attack.

`clear` is `true`, `false`, or `null` when the fog hides the answer: an end of the line or a tile it crosses is not
explored (a wall the keeper sees on the line still answers `false`). `distance` is in tiles. A creature the keeper
does not see reads like one that does not exist.

```json
{"clear": false, "distance": 4.0, "reason": "rock or a wall is in the way"}
```

### level_portal_creatures

The Portal brings nothing: why? Or: what do I need for a creature? No arguments, it changes nothing.

`portal` is what holds back every creature: no Portal claimed, the Portals are closed (by the level), the creature limit
is reached, or there is too little Lair space for the creatures you have. Otherwise it is `open`, `waiting` (the next try
is not due yet, the pause grows with each arrival) or `open, but no creature meets its requirements`. On a level
without a creature pool for you (campaign level 6a) it says so, whatever else is the case: the Portals bring nothing.

`creatures` has one answer for each type this level could give you (the imp and the unique creatures are left out):

- `yes`: it can come next, not necessarily at once (the Portal chooses at random)
- `requirements met`: nothing is missing for this creature, but `portal` holds everything back
- `no: ...`: every unmet requirement, such as `Library required`, `Hatchery too small, 6 of 25 tiles`, `none left`,
  `not available to you in this level yet`, `not enough gold, 200 of 500`, a room without a free place
- `never through the Portal, ...`: it comes from the Prison or Graveyard, or only through a Mercenary Portal

With several Portals, each has its own pause and brings only its own creatures (a Mercenary Portal other ones than the
Portal): `open` needs a due try of a Portal that brings a creature answered `yes`. A creature that none of your Portals
brings says so (`comes only through a Portal, you hold none`). The creature limit is one for all your Portals together.

`portals` comes only if you have several Portals or there are others: `{yours, others: [{name, owner, tile}]}`, `owner`
`neutral` or `enemy`. Claiming one raises the creature limit. It shows what `level_map` shows, its fog included.

The level script can close the Portals and, apart from that, send creatures through your Portal itself (campaign level 3
does both when you claim the Portal and build the Workshop). Such creatures arrive while the answer says the Portals are
closed, and they do not count in `level_status.portal.attracted`, which counts only what the Portal brought on its own.

The checks are the game's own (`CreatureAttraction`, `PortalCreatureChoice`, `CreatureSpawnSystem`). How many creatures
are left in the level's pool is never told, a player does not see it. Room names are the game's (`Work Shop`).

```json
{"portal": "nothing comes now: the Portals are closed",
 "creatures": {"Warlock": "no: not available to you in this level yet; Library required",
               "Troll": "requirements met"}}
```

### level_tasks

The open tasks of a player (default the keeper, `player` 3) and whether the idle workers can reach them. It answers
the question "why does this imp stand around": is there work it could do (`reachableByIdle`), or is the work out of
reach for every idle worker (`reachableByNone`: the map or the tagging, not an imp bug).

Whether a task can be reached is not a property of the task. The game asks again for every worker each time a worker
looks for work. The tool asks the game's own check, `Task.isReachable(creature)` (the dig task looks for a spot to dig
from, `DigTileTask`), for each idle worker, and does not rebuild any path finding. That is path finding, so it runs
only when the tool is called, and only for the first `limit` tasks (default 50, at most 500). `kind` keeps one
`TaskType` (`DIG_TILE`, `CLAIM_TILE`, `CARRY_GOLD_TO_TREASURY`, ..., case does not matter).

An idle worker is a worker of the player that has no task, is not in the hand, and is not dead or unconscious. Its
`state` is the creature AI state. The assignment order is not part of the tool.

Each task has `id`, `kind`, `tile`, `ageSeconds` (wall clock since the task was made, so it is not game time: a
headless world that is stepped fast has young tasks), `workers` (ids of the creatures assigned), `maxWorkers`, `full`,
`reachableBy` (ids of the idle workers that can get there) and a `flag`:

| `flag` | Meaning |
| --- | --- |
| `reachableByIdle` | not full, and at least one idle worker can reach it, but none has taken it |
| `reachableByNone` | not full, and no idle worker can reach it. A knocked out enemy or a body also needs a way to a Prison or Graveyard with room |
| `noIdleWorker` | not full, and there is no idle worker to ask |
| `full` | all the workers it takes are assigned (a dig task with no open side takes none, that is `reachableByNone`) |

`count` is the number of all tasks of the player (of the `kind`), `tasks` the first `limit` of them, oldest first.
Reading it takes the game's loops for a moment, like the other read tools. The reach is asked of idle workers only:
a task flagged `reachableByNone` can still be reachable for a worker that is busy elsewhere. Example:

```json
{"player": 3, "idleWorkers": [{"id": 41, "tile": [9, 27], "state": "IDLE"}], "count": 2, "tasks": [
  {"id": 12, "kind": "DIG_TILE", "tile": [14, 24], "ageSeconds": 1.2, "workers": [], "maxWorkers": 3, "full": false,
   "flag": "reachableByIdle", "reachableBy": [41]},
  {"id": 13, "kind": "DIG_TILE", "tile": [20, 3], "ageSeconds": 0.8, "workers": [], "maxWorkers": 0, "full": false,
   "flag": "reachableByNone", "reachableBy": []}]}
```

### level_available

`level_available` (no arguments, read only) tells what the keeper can build and cast now, as the build and spell tabs of
a player offer it. Only what the keeper has is listed: a type that is locked or still to be researched is not named and
not counted (a player sees an unknown icon or nothing). A section without anything is `[]`.

```json
{"gold":5000,"mana":1200,"workshop":false,
 "rooms":[{"name":"Lair","goldPerTile":300,"tiles":16}],
 "doors":[{"name":"Wooden Door","gold":500,"affordable":true,"stock":0}],
 "traps":[],
 "spells":[{"name":"Create Imp","mana":150,"affordable":true},
           {"name":"Thunderbolt","mana":6000,"affordable":false,"damage":150}]}
```

- `rooms`: `tiles` is how many tiles the gold pays for. The Dungeon Heart, the Portal and other rooms that are not
  built by a player are never listed.
- `doors`, `traps`: `gold` is paid when the blueprint is placed. A blueprint takes a finished crate that no other
  blueprint waits for (`stock`); with `stock` 0 the Workshop has to manufacture one first, then the imps bring it.
  `workshop` says whether the keeper has a Workshop: without one a trap can't be placed; a door blueprint can, but
  only a crate in stock completes it.
- `spells`: `mana` is what one cast costs now, `affordable` whether the free mana pays it. Recharge is not told.
  `callToArms` says how far the keeper is from Call to Arms, the spell that holds an army at a place: `have: true` with `mana` and `manaPerSecond`,
  or what it needs: `before` (how many other things are researched first), `points`, `researcherMinutes` (of one researcher without a break) and
  `researchers` at work now. It is left out on a level that does not have the spell.
  A spell that hurts or heals creatures also has its figure, at your level of the spell (the first value of its shot,
  higher once the spell is upgraded; the other spells have none of the three, Tremor hurts walls only):
  - `damage` (Thunderbolt): health taken from the target; twice that on water, nothing from the few creatures immune to
    lightning.
  - `damagePerTick` (Inferno): health taken each game tick from a creature that stands in the fire.
  - `healing` (Heal): health given, up to the creature's maximum.

**It changes while the level runs**, so ask again after a speech, a new objective or finished research, not only at the
start, and a refusal of a build can become possible later:

- the level script gives or takes rooms and spells (it does not change doors and traps in OpenKeeper);
- research adds rooms, doors, traps and spells once their book is in the Library, and they are gone again if the book is
  lost (see `level_research`);
- some rooms can only be built while the keeper owns one, for example a captured one.

A spell that was cast and has a recharge time has `rechargeLeft`, the game seconds until it can be cast again.

### level_tag_tiles

Tags a rectangle of tiles for digging, like the dig tool. `x1`, `y1`, `x2`, `y2` are inclusive, `tag: false` untags.
The answer says how many tiles of the rectangle are tagged afterwards. The imps dig them while time runs.
With `tag: false` it says `untagged`, how many tags were taken off, `roomOrdersCancelled` when a room was ordered there with `dig`,
and a `note` when there was nothing to take off. `ownWalls` counts tagged tiles that are the keeper's own Reinforced Wall: the imps dig
them, but slowly, and what lies behind waits for it.
In test mode the answer is what a player sees after the click: `tagged` (tiles in sight that newly carry the mark),
`blind` (tiles of the rectangle the keeper has not explored: marked whatever is there), `alreadyTagged` (tiles that
carried the mark before, blind ones too), `cannotDig` (tiles in sight that take no mark) and `digOrders`
`{open, imps}` (all tiles the keeper sees marked, and its imps). A `note` says when nothing new was tagged and when
the marked tiles are far more than the imps can dig soon.

A `warning` comes when the rectangle leads to land of the enemy that the keeper sees while it has fewer than 8 fit fighters: a way
opened too early lets their army in. The tiles are tagged all the same.

### level_build_room

Builds a room of the keeper on a rectangle of its own claimed floor. `type` is a room name of `roomTypes`, in any case
and with or without spaces (`training room`). The room is checked through the game's own `RoomPlacementValidator` and
sent to the game's own `build`. Tiles that can't take the room are left out. The order is queued: the game builds it
tile by tile while time runs, takes the gold as it does, and skips a tile that is blocked at its turn. The answer is
`room`, `tilesOrdered` (queued, not yet built), `tilesLeftOut` with `leftOut` (only if not 0: the tiles by reason, `{notClaimed: [[x, y]]}`;
the reasons are `notDug`, `notClaimed`, `alreadyThisRoom`, `otherRoom`, `blocked`, `notJoined` (water a bridge does not reach from your land), and `notExplored` in test mode),
`warning` (only when a Library, Training Room or Workshop has no place for its furniture, so that nothing would get done in it: that takes a block of 3 x 3 tiles or, but for the Library, a straight reinforced wall or impenetrable rock along 3 tiles), `cost` (of the ordered tiles), `gold`
and a `note`. When tiles were left out that can still become your floor, `incomplete` says so: they are not built by themselves, the
same order has to come again when they are claimed (it only takes what is missing), and a `floor_ready` event tells when. Gold the keeper does not have is a tool error. So is a rectangle of which no tile takes the room: the error counts the
tiles by reason (and when the whole room costs more than the Treasuries hold, that it takes a Treasury first or `dig`), and says `nothing to build: the whole rectangle is Lair of yours already` when that is the case. To know when a whole rectangle can be built use `level_wait` with `untilBuildable`.

**`dig: true` orders the room ahead.** The ground need not be the keeper's yet, or even seen. What is rock of the rectangle is tagged, and the room is built by itself, through
the same build, once the imps have dug and claimed all of it and the gold is there. Up to 4 such orders stand at a time and are built in the order they were given as they
become ready; while the first ready one waits for gold only a Lair goes before it. A room that costs more than the Treasuries hold is built row by row. When no more of the ground has
become the keeper's for 60 game seconds, what is ready is built on. For a bridge `dig` is as if it were not given: nobody digs for it. The answer is `room`, `rect`, `toDig`, `toClaim`, `costs`, `waitsFor` (`imps` or `gold`), `gold`, `neverRoom` (tiles that can't take it),
`warning` and a `note`; `level_summary.roomOrders` shows the same later. When the ground touches no floor of yours, so that no imp can get to it or claim it, a way to it from your land is tagged (`way` of the order); a way of more than 20 tiles, or lava or water between, gives a `warning` instead. A `room_built` event tells when it is done, `room_incomplete` when a part of the ground never took it.
`level_tag_tiles` with `tag: false` on a tile of it takes the order back, a new order over it takes its place. It is the player's own hand: each order to the game takes 2 game seconds, as in `level_push`.

A room type that `level_available` does not list is a tool error that names the rooms there are now
(`the Lair is not available to the keeper yet, available rooms now: Hatchery, Treasury (more can come during the level,
see level_available)`): nothing is built and no gold is taken. Bridges are rooms and are refused the same way. The room
may become available later in the level, see `level_available`.

A bridge of which no tile joins the keeper's land is refused with the things in the way (`a Wooden Door of the heroes on [29, 37]`),
another player's room or bridge beside it (imps claim such a bridge once it touches the keeper's land) and the keeper's nearest tile; so is a room on whose only tiles a
door, trap or other obstacle stands.

### level_pick_up and level_drop

`level_pick_up` takes a creature of the keeper, or a prisoner it holds, into its hand, `level_drop` puts it down on a tile (`id`, `x`, `y`). The
creature stays in the hand while time runs. The rules of the hand apply: own claimed land (workers also unclaimed
floor), never solid ground, water, lava or a door. When the place takes no creature of the keeper's but a tile at most 2 beside it does (the
ring round the middle of the Dungeon Heart, say), it is dropped there and `moved` says so; else a refusal names the reason and the nearest tile where it works. Where the creature
would be gone for good (the middle of the own Portal, which takes no imp either; the sacrifice pool of a Temple, imps included) the drop is refused, see `level_dismiss`,
and so is a prisoner over a Torture Chamber on a tile without a free device, where it would walk free. A device is free when nobody is tortured on it; one that a creature only stands on is free.
`level_drop_all` and `level_gather_fighters` use the nearest safe tile instead of the Portal's middle or the pool and say so in `note`. Only
the creature on top of the hand can be dropped (last in, first out); `level_status` lists the whole hand as `hand`, top first.

Both take `ids` instead of `id` for several creatures in one call: `level_pick_up` as many as the hand holds, `level_drop` the topmost ones of the
hand, in any order. The answer has `picked` or `dropped` `[{id, type, tile}]`, `refused` `[{id, why}]` and `hand` (what it holds now, the top first).
It is a tool error only when none could be moved.

An imp dropped on the middle tile of the own Dungeon Heart is no more: it turns back into mana. The answer then has `gone` (why)
instead of the fields of a creature.

A prisoner keeps the `owner` it had. Where it is dropped decides what happens to it, as for a click of the player.

### level_drop_gold and level_drop_chicken
Gold and chickens from the keeper's hand, on a creature or on the ground. Both use the game's own hand (`getGold`,
`pickUp`, `drop`) and its drop rules: own claimed land, not on water, lava or a door. The rules are checked **before**
anything is taken into the hand, so a refusal leaves gold, Hatchery and hand as they were. What is in the hand already
stays there. Give exactly one target: `id`, `all: true`, or `x` and `y`.

```json
{"name": "level_drop_gold", "arguments": {"all": true}}
{"name": "level_drop_gold", "arguments": {"id": 5119}}
{"name": "level_drop_gold", "arguments": {"x": 14, "y": 25, "amount": 500}}
{"name": "level_drop_chicken", "arguments": {"all": true}}
{"name": "level_drop_chicken", "arguments": {"x": 20, "y": 9, "count": 4}}
```

- **Gold on a creature** is its pay, where it stands. Any `amount` clears all it is owed and its anger about pay (the
  game's rule); the default is its pay. A treasury with less than the amount is a refusal, as is an amount above what
  the hand holds at once. `all` pays own creatures that are owed or angry about pay. The answer has `paid`
  (`id`, `type`, `tile`, `cost`), `skipped` with the reason, `cost`, `gold` and `stillOwed` (`id`, `unpaid`).
- **Gold on a tile** (`amount` needed) becomes a loose pile, on a Treasury or the Heart it is stored again (`stored`).
  Without `amount` it drops the gold that is on top of the hand already.
- **Chicken on a creature** (own, or a prisoner you hold): it eats it. It comes from your Hatchery, the nearest
  chicken, or the one on top of the hand. A creature that eats none, is not hungry or unconscious is refused. `all`
  gives one chicken to each hungry one; who needs more gets it with the next call, after a `level_wait`.
- **Chicken on a tile** (`count`, up to 16): it stays alive and yours. Hungry creatures of yours that can walk there
  fetch it; it steps only about your own claimed floor. On the cage of a Prison the prisoners eat it. It does not go
  back into a Hatchery by being dropped there.

In the running game the hand takes and drops in two steps. If the game is paused right between them, the gold or
chicken stays in the hand (see `hand` in `level_status`); a call with a tile and no `amount` puts the gold down.

### level_drop_all

`level_drop_all` (`x`, `y`, optional `fighters`) drops the whole hand in that order: a creature that can't go on
the tile goes to the nearest tile where a drop works. With `fighters: true` a worker or a prisoner on top of the hand stays in it
and stops the drops, since the creatures below it can't be reached before it; the answer says so (`stopped`).

### level_gather_fighters

One command for "all my fit fighters to this place" (`x`, `y`): it picks them up and drops them through the same
`pickUp` and `drop` as `level_pick_up` and `level_drop`, in as many rounds as the hand holds. A tool of its own, not a
switch of `level_drop_all`: that one only empties the hand, its `fighters` flag means "keep the workers and prisoners in it", and it
answers about the hand. Optional `minHealth` (percent, default 40): a fighter with that much health or less stays.
Optional `guard` (default 0): that many fit fighters nearest to the Dungeon Heart stay where they are.
Optional `except`: creature types that stay where they are (`["Troll"]`, so that the Workshop goes on).
Creatures that are researching stay too (`leftOut.researching`, and `researchers` says how many and what to do), since
research is many minutes of unbroken work; `researchers: true` takes them along. While the keeper's Dungeon Heart or one of its rooms is attacked they come without it, all but the best one
(an attack on an imp or on land does not call them),
`researchers: false` leaves all that like to research (Warlocks), also one that sleeps, eats or walks at the moment. When an enemy Dungeon Heart that the keeper has seen is within 10 tiles and the
dropped creatures do not notice it, the answer has `heart` with the reason and how close they must be. It is the rule of the creatures
themselves: they go for a Heart that is at most as many steps away over open floor as they hear or see (4 in the original data), a
diagonal counting 2. A way round a corner will do, a wall between does not.

```json
{"name": "level_gather_fighters", "arguments": {"x": 24, "y": 15, "guard": 2}}
```
```json
{"moved": [{"id": 71, "type": "Goblin", "tile": [24, 15]}], "rounds": 1,
 "leftOut": {"injured": [64], "homeGuard": [58, 60]}, "workers": 4, "refused": [], "stopped": null}
```

`leftOut` reasons: `injured`, `unconscious`, `captive`, `fighting` (also fleeing), `alreadyInHand` (it stays in the
hand), `homeGuard`, `except`, `researching`, `claimingLair` (it is just making its lair; while the Heart is attacked it comes), `noPlaceThere` (it can't stand there), `notPickedUp` `[{id, why}]` (the game did not let the hand take it) and `notTried` (after a stop).
When nobody was moved, `nobodyMoved` says why in words. Workers are only counted. The place is checked before anybody is picked up: when neither the tile nor one near it takes a
drop, the call is refused and nobody was disturbed. `cutOff` is set when no way on foot leads from there to the keeper's
Heart (in test mode: none that the keeper has seen). The keeper's own Barricades and locked doors shut a way too. A drop the game refuses is tried at the nearest tile where it works, as `level_drop_all` does,
then where the creature was picked up; it is listed in `refused` with `nowAt` (`"hand"` if it is still held: use
`level_drop`), and `stopped` says so. `fightersAtHome` is how many fighters are near the keeper's rooms now, with a `warning` when none is left.

**Holding them there.** The tool is the hand: pick up and drop. A dropped creature fights what is in its reach and walks back to its job when nothing is, in Dungeon Keeper II as here. The answer says so in `hold`, with whether the keeper has Call to Arms (the only thing that holds fighters at a place) and what it costs, or how many things are researched before it. When fewer than half of the fighters of the last gather are still within 3 tiles of the place, the log gets one `fighters_left` event `{tile, stayed, gathered}`.

### level_dismiss

Loses one creature on purpose, as a player can: `id`, and `where` = `portal` (default: it leaves the dungeon when it
has fallen through) or `temple` (sacrificed when it has sunk into the pool): let time run for either. It works for a creature standing somewhere or
on top of the hand; the tool finds the tile on your own Portal or Temple. Own creatures only, for the Temple also
prisoners you hold; no imp for the Portal. A refusal comes before anything is picked up.

```json
{"name": "level_dismiss", "arguments": {"id": 41}}
{"name": "level_dismiss", "arguments": {"id": 42, "where": "temple"}}
```

The answer has `id`, `type`, `where`, `tile` and `note`. What a sacrifice gives comes once the creature is gone: a creature
or object on the Temple's floor, or gold or mana in `level_status`. Recipes are not told.

### level_call_to_arms, level_cancel_call_to_arms

`level_call_to_arms` (`x`, `y`) sets the keeper's Call to Arms banner on a tile, or moves it there when it is up already
(a keeper has one banner, casting again moves it). It is the cast of the spell, sent the way the player's click is sent
(`GameClientService.castKeeperSpell`), so the game's own rules apply and each refusal is a tool error with its reason:

- the spell is not researched ("not available to the keeper yet"; the spell is not researched in every level),
- not enough mana (the message names the cost and the mana the keeper has; the cost is the spell's mana cost, and the
  banner then costs mana every second, it falls when the mana runs out),
- the tile is not walkable ground for the spell's cast rule, or inside a Portal, Dungeon Heart, Prison, Temple or Combat Pit,
- the spell is recharging,
- the banner is in the keeper's hand.

It returns `tile`, `cost` (the mana of the cast), `mana` (left), `moved` (a banner was up elsewhere) and a `note`. The
keeper's free creatures (not workers, not fighting, not the Horned Reaper) walk to the banner when time runs and stay
there while it is up. **While it is up none of the keeper's creatures begins a fight farther than 5 tiles from it**
(`CALL_TO_ARMS_FIGHT_DISTANCE_TILES`, a rule of Dungeon Keeper II), so an army sent past enemies to a far banner is killed
without hitting back: set the banner on those enemies first, then on the target, or let `level_push` lead it. Nor does anyone answer the own Dungeon Heart then, which otherwise calls
the creatures near it to an enemy beside it. With the automatic camera on (`level_camera`), the camera jumps to the tile.

`level_cancel_call_to_arms` takes the banner down, as the cancel button of the player does (`cancelCallToArms`). It is a
tool error when none is up, or when it is still rising from the ground (the game ignores a cancel then; try again after a
moment). It returns `cancelled` and the `tile` it stood on. `level_call_to_arms` with `cancel: true` is the same. `level_status` shows the banner as `callToArms`. Both work
in the headless world and in the running game, and are refused while the running game is paused.

### level_slap

`level_slap` slaps a creature of the keeper with the keeper's hand (`id`), through the game's own slap, as a click of
the player does. It works in the headless world and in the running game. Only the keeper's own creatures and prisoners
it holds can be slapped. A creature in the hand, one that is unconscious or still falling after a drop, and one of
another player are tool errors with the reason. The damage and the anger come with the next ticks, so `level_wait` after
the slap. The answer is the creature as `level_creatures` lists it.

### level_cast_spell

`level_cast_spell` casts a spell of the keeper, through the game's own cast (`castKeeperSpell`), as a click of the player
with the spell in the hand does. `spell` is the name of the spell as the level has it (spaces and case don't matter:
`Create Imp`, `thunderbolt`), and the place is either a tile (`x`, `y`) for the spells for land, or a creature (`id`) for the
spells for creatures (Heal, Chicken, Thunderbolt), not both. `ids` instead of `id` is a volley: one cast on each creature that the spell can hit now, in this order;
the answer has `cast` (the ids), `refused` (`{why: [ids]}`) and `mana`, and it is a tool error only when none was hit. Every spell works but Call to Arms, which
keeps `level_call_to_arms` and `level_cancel_call_to_arms` (it is a banner that is moved and taken down), and Possession, which is `level_possess`. It works in the
headless world and in the running game, and is refused while the running game is paused.

The game drops a cast that fails a check without a word, so the tool asks first (`KeeperActions.castRefusal`, which uses
`GameWorldController.isCastValid`, the check of the server itself) and answers with the reason: the spell is not in the
level or not researched, not enough mana (with the cost), the recharge has not passed, the ground or creature does not
fit the cast rule and target rule of the spell, and which of the rules it is (the tile is not your land, the creature is
yours and the spell for enemies, full health, a captive, inside a Portal and so on, `KeeperSpellCastValidator.castRefusal`;
no second Horned Reaper), a creature that is in the hand or does not exist. The answer is `spell`, `cost`
(the mana of the cast, Create Imp grows with the number of imps), `mana` (left), `tile`, `target` and a `note`. The effect
comes with the next ticks, so `level_wait` after it and look with `level_creatures`, `level_tile` and `level_status`.

The 13 spells of the shipped data are Sight Of Evil, Create Imp, Call To Arms, Possession, Thunderbolt, Turncoat, Tremor,
Inferno, Heal, Chicken, Summon Horny, Create Gold and OneShotReaper (the Reaper Talisman's). The shot of each of them has a
processor in `ShotsController`, so no spell is without an effect in OpenKeeper at the moment (checked by listing the
spells with their shot types); if a later level or a change of the game adds a spell whose shot type has no processor, the
cast goes through (mana is paid) and nothing happens: that is a gap of the game, not of the tool. The spells for enemy
creatures (Thunderbolt, Turncoat) can only be cast on a creature of another keeper, which level 1 does not have at its start,
so the tests cover their refusal, not their effect. Possession is not cast through this tool, see "level_possess" above.

### level_place_door, level_place_trap

`level_place_door` (`door`, `x`, `y`) and `level_place_trap` (`trap`, `x`, `y`) place a blueprint of a door or a trap of
the keeper on a tile, through the game's own `placeDoor` and `placeTrap`, as the keeper does with the door or trap in the
hand, in the headless world and in the running game. The name is the one of the level (spaces and case don't matter), and an
unknown name lists the names. The gold is paid at once; the keeper's Workshop makes the door or trap and the imps put it up
when time runs, so `level_wait` after it (the blueprint is a door or trap entity in `level_tile`). The game drops a placement
that fails a rule without a word, so the tool asks the game's own rules first (`GameWorldController.doorPlacementFailure` and
`trapPlacementFailure`, the validators the server uses) and answers with the reason: not researched, the keeper's own claimed
floor outside of rooms, a door or trap there already, a door needs a wall on two opposite sides (a barricade none), a trap needs
a Workshop of the keeper, not enough gold (with the cost). The answer is `door` or `trap`, `tile`, `cost`, `gold` (left) and a note.

### level_sell

`level_sell` (`x1`, `y1`, and `x2`, `y2` for a larger rectangle) sells what the keeper has, through the game's own `sell`, as the
sell tool does. On one tile it sells a trap of the keeper, else a door (a blueprint too), else the room tile; a trap or door is
sold on its own at once, never with rooms (the game's rule). On a larger rectangle it sells the room tiles of the keeper that can
be sold (every room but the Dungeon Heart and the Portal); the imps sell them when time runs and the money comes with it, so
`level_wait` after it. Nothing to sell is a tool error that says why. The answer is `sold` (`trap`, `door` or `room`), `tiles`,
the `rectangle`, `gold` (now) and a note.

### level_lock_door

`level_lock_door` (`x`, `y`, `locked`) locks (`true`) or unlocks (`false`) a door of the keeper, with the game's own click on
the door (`interact`), at once, in the headless world and in the running game. The click toggles, so the tool reads the door
first and clicks only if it differs; a door that is as wanted already answers with `changed: false`. Refused without a click:
no door on the tile, a door that is not the keeper's, a
blueprint that is not built yet, and a change to a barricade: it has no lock. The
answer is `door`, `tile`, `locked`, `changed` and a note; `level_tile` shows `locked` for every door.

### level_open_box

`level_open_box` (`x`, `y`, or the `id` of the box in `level_status`) opens the special (mystery) box on a tile with the click that picks things up (`pickUp`): on the
keeper's own land the game uses a box up instead of taking it into the hand, and it works at once. One box a call. It
follows the rules of a player's click: the tile under the box has to be the keeper's own claimed land, the hand must have
room, and in test mode the tile must be seen. Kill Creatures and Transfer Creature go into the hand and are dropped on a
creature, which no tool does, so they are refused. The answer is `opened` (what was in it), `does` and `tile`.

The boxes are listed in `boxes` of `level_status`: `special`, `does` (what the tooltip tells a player), `tile`, `canOpen` and,
if it can't, `why`. In test mode only the ones on seen tiles. `level_summary` names the seen ones in a line each, and
`level_tile` has `special` for a box.

### level_pause, level_resume

Pause and resume the running game without menu clicks, for the time the agent thinks or waits for the user: the game
time stands still, and the run is more reproducible. Both take no arguments and answer with `paused`. Pausing a paused
game and resuming a running one are harmless, they answer with the state. The pause is the one of the player's pause
menu (the request runs on the render thread, `PlayerState.setPaused`, and goes through the game's own client and server),
there is no second pause logic. The call returns when the game loops have followed, or is a tool error after 5 seconds.
While the game is paused, the actions and `level_wait` are refused (the message names `level_resume`), the read tools
work, and `level_status` reports `paused`. The headless world only runs when it is stepped: it has no pause, the tools
answer there with an error (`there is no pause`, or `no level is loaded` before `load_level`) and `level_status` has
`paused: false`.

### level_camera

Moves the camera of the player, so that someone who watches the running game (noVNC, screenshots) sees what the agent
does. It exists only in the running game (the bridge): the headless world has no camera, so the tool answers there
with an error (`there is no camera`, or `no level is loaded` before `load_level`). Give one of:

| Arguments | Effect |
| --- | --- |
| `x`, `y` | The camera jumps to that tile (inside the map) |
| `follow` (creature id) | The camera keeps looking at that creature, on every frame. `"follow": null` ends it. A creature that is in the hand has no place, the camera stays where it was until it is dropped |
| `dx`, `dy` (integers, each optional) | Moves that many tiles from the tile in the middle of the screen: `{"dy": -3}` is 3 tiles north. Map directions, also with a rotated camera. At the map edge it stops, no error. The answer has the new centre in `lookingAt`. It ends following (`endedFollow`: the creature). Not together with `x`, `y` or `follow`. During a cutscene it does what `x`, `y` does |
| `auto` (`true` or `false`) | The automatic camera, on by default in the bridge, see below |
| `zoom` (integer, -100 to 100) | Zooms by that many steps of the game's own zoom (the DK II ratio per step, as the mouse wheel): negative out, positive in. Clamped to the zoom range of the camera mode |
| `height` (number) | Zooms to a fixed camera height (smaller is closer), clamped to the range of the camera mode. Not together with `zoom` |
| `view` (`GAME`, `OVERHEAD`, `FAR`) | Changes the camera angle (the camera mode), as F1 to F3 do, but at once: `OVERHEAD` looks straight down, `FAR` is oblique. It stays until it is switched back, so use it only when the user asks. Any other value is a tool error |

To zoom out use only `zoom` or `height`: that keeps the normal view (`GAME`).

`zoom`, `height` and `view` go with a tile, `dx`/`dy`, `follow` and `auto` (the view is switched first, then the zoom, then the
camera moves); the answer then also has `height`, `view` and `applied`. While a camera path plays (`cutscene`) they do
nothing, the answer has `applied: false` and a `note`.

`auto` goes with a tile or with `follow`, a tile and `follow` do not go together. A jump ends following. The answer has
`auto`, `following` (the creature id or `null`) and `lookingAt` (the tile, after a move). The camera is moved on the
render thread, as every other change of the client.

**The automatic camera** lets a viewer see what the agent does without the agent spending calls on it (running game
only, on by default with `-mcp`, `auto: false` switches it off):
- After every action with a place that went through (tag, build, sell, spell, drop, pick up, slap, trap, door, Call to
  Arms) it glides there (the game's own glide), for a rectangle to its middle. Zoom and view stay as they are.
- While an attack on the keeper goes on (the rules of the wake of `level_wait`) it goes to the fight instead, also in
  the middle of a wait; actions don't pull it away. The fight holds it 8 real seconds after it was last seen. The game
  is only looked at while a tool reads or waits.
- It does not move if the place is well in view (the middle 60 % of the screen), moves at most every 3 real seconds,
  and only the newest place counts.
- After somebody moved the camera (mouse, keys, minimap, a script of the level, or `level_camera` with `x`/`y`,
  `dx`/`dy` or `follow`) it waits 10 real seconds; the state has `autoPausedSeconds`. A followed creature stays
  followed until `follow: null` or a jump. It does nothing in a cutscene, in possession or while paused.

Without arguments the tool **reads** the camera instead, so that nobody needs a screenshot to see whether a jump or a
follow worked. The answer comes from the real camera, read on the render thread (the call waits for the next frame, at
most 5 seconds, then it is a tool error), not from the last command:

| Field | Meaning |
| --- | --- |
| `tile` | `[x, y]`, the tile under the middle of the screen |
| `lookX`, `lookY` | The point in the middle of the screen in map units (2 decimals) |
| `height` | The height of the camera, which is the zoom (smaller is closer) |
| `view` | The camera mode of the game: `GAME`, `OVERHEAD` or `FAR` |
| `mode` | `follow` (a creature is followed, `following` has its id), `auto` (the automatic camera is on) or `free` |
| `autoPausedSeconds` | How long the automatic camera still waits after a manual move, only then |
| `auto`, `following` | As after a command |
| `cutscene` | `true` while a camera path plays (a cutscene or the transition of a level script, the condition "Gui Transition Ends" waits for the same). The camera commands do nothing then |

Headless it fails like the other forms (`there is no camera`, or `no level is loaded`).

### level_wait

Lets the game run: `ticks` or `seconds` of game time, at most 2400 ticks a call (more is capped, the answer says
`capped`). The headless world steps its ticks. A running game goes on by itself, the tool waits for its ticks, and
`timeoutSeconds` (default 60, at most 600) is real time. The wait ends early when a condition holds: `untilEvent`
(a new event of these kinds, comma separated, a tool error for a kind that `level_events` does not know), `untilGold` (the keeper has at least this much gold) or `untilUntagged`
with the rectangle `x1`, `y1`, `x2`, `y2` (no tile of it is tagged for digging any more). If no tile of the
rectangle is tagged when the call starts (never tagged, or rock that can't be tagged), the call is a tool error
(`nothing is tagged in the rectangle`), not a `condition` after 0 ticks.

`untilBuildable` (a room type, with the same rectangle `x1` .. `y2`) ends the wait when the whole room can be built:
the validator of the game takes every tile (claimed floor without a room or anything in the way; for a bridge water or
lava next to the keeper's land) and, unless `waitForGold` is `false` (default `true`), the keeper has the gold for all of
them. It is one condition; with the other `until` conditions the first that holds ends the wait, but not together with
`untilUntagged`, which reads the rectangle differently. Nothing is built. Every answer of such a call has `buildable`:
`room`, `rectangle`, `tiles`, `cost`, `gold`, `ready`, `missing` (short sentences: `3 of 16 tiles not claimed yet`,
`2 of 16 tiles still to be dug`, `2 of 16 tiles blocked (door Wooden Door)`, `4 of 4 tiles not connected to your land`,
`400 gold missing`; missing gold is named also with `waitForGold: false`) and `missingTiles` (`why`, `tiles`, `rects`).
Creatures do not block a tile, the game builds under them.
If it can never hold, the call is a tool error at once: the room type is not available to the keeper (it can come later
in the level, the wait does not wait for that, see `level_available`), a tile is a room
already, rock or gems that can't be dug, solid and not tagged for digging (a tagged one is waited for), terrain that
can't become the right floor, or outside the map. If that happens during the wait, `reason` is `impossible`.

The answer has `ticks` (how
many ran, counted in game time), `reason`, the game `time` and the new events. `reason` is one of:

| Reason | Meaning |
| --- | --- |
| `ticks` | All the ticks that were asked for ran |
| `attack` | The keeper is attacked, see below |
| `condition` | A condition holds (it wins over `ticks` when both are met) |
| `impossible` | `untilBuildable` can't hold any more, `buildable.missing` says why |
| `timeout` | A running game did not tick within `timeoutSeconds` |
| `paused` | A running game was paused while the tool waited. A game that is paused already refuses the call with a tool error |
| `stopped` | A running game has ended (or its level was left) while the tool waited |

**Wake on attack.** Every wait, whatever its condition, also ends with `reason: "attack"` when the keeper is attacked at
home; `wakeOnAttack: false` switches that off for the call. An attack at home is: an enemy attacks the Dungeon Heart
(or the heart loses health), a creature, door or trap of the keeper; an enemy damages or takes one of its rooms; enemy
fighters (all but imps) stand on its land. A creature of the keeper attacked on another keeper's land does not count.
`attack` has `why`, `where` ([x, y]), `attacked` [{what, count, tile}], `attackers` [{type, owner, count}] of those the
keeper sees (`unseen`: the others) and `heart`.

One fight wakes once (also an attack that is on already when the wait starts, unless a `level_summary` or an earlier
wait told it). It wakes again for: the heart attacked for the first time in it or a further quarter of its health
lost; an attack more than 8 tiles from where the fight is (the area moves with the fight); a kind of attacker that was
not in it, or 3 more attackers; a new attack after 30 game seconds without any.

**Interrupt from outside.** Claude Code hands a running agent the user's messages only between two tool calls, so
a long `level_wait` blocks the reaction. The bridge takes one connection, which the waiting agent holds, so the signal
is a file: while it waits, `level_wait` looks every 200 ms for the flag file `~/.OpenKeeper/mcp-interrupt` (path:
environment variable `OPENKEEPER_MCP_INTERRUPT`, read by the game and by the helpers alike). When it is there, the wait
ends at once with `reason: "condition"` and `interrupted: true` (plus the usual ticks, time and events) and deletes the
file, so it fires once. A flag that exists when a wait starts is dropped (it belongs to no wait). Set it with
`.claude/skills/openkeeper-playtest/scripts/interrupt.sh` or the button "Interrupt agent" of the live page (port 8765,
`POST /interrupt`). The wait looks per tick, so a game that does not tick (paused) ends on its own anyway.

#### Alarm for the Dungeon Heart

`untilEnemyNearHeart: true` ends the wait (`reason: "condition"`) when an enemy the keeper sees is within
`heartDistance` tiles of the Dungeon Heart (default 12, diagonals count 1), before it attacks; an attack wakes every wait
anyway. It holds at once if one is there already. The enemies are those `level_summary` counts: of another keeper or the
heroes, on explored tiles, not knocked out or captive, workers too. The distance is as the crow flies, so a wall between
does not count. It is a tool error without a Heart.

```json
{"name": "level_wait", "arguments": {"ticks": 2400, "untilEnemyNearHeart": true, "heartDistance": 10}}
```
```json
{"ticks": 0, "reason": "condition", "enemiesNearHeart": [{"type": "Knight", "owner": 1, "count": 2, "distance": 7}],
 "time": 312.5, "newEvents": 0, "events": []}
```

### level_events

What the level told the player, and what its scripts did, with the game time: `speech` and `message` (with their
text from the converted assets), `mentor` (the mentor's own warnings and advice, such as a room under attack, with
the tile it is about), `flag` changes (`flag 21 = 1 (was 0)`), `end` of the game and
`widescreen`, `flash` (tiles start or stop flashing for the keeper: `on for player 3: 15 tiles [(8,26)-(10,30)]`,
the tiles as rectangles) and, in a running game only, `flash_button` (a button of the interface starts or stops
flashing: `on ROOM 5, time 0`; there is no state to read, the button is flashed by the client). `kind=flash` filters
them; they are part of the plain log. `attack` marks that something of the keeper is attacked (see below). `after` gives only the events with a higher number, `limit` the newest ones (default 100). The answer has
`last` (the number of the newest entry of the whole log, sound entries included) and `lastShown` (the number of the
newest entry the answer lists, or the `after` of the call when it lists none). To follow the log, ask again with
`after` set to `lastShown`: `last` also counts the sound entries that the list leaves out without `kind`, so it can
run ahead of everything that was shown, and an `after` taken from it would skip events that come later in the
list. The log
keeps the last 5000 events. The objectives of a campaign level are not a separate event: the scripts tell them
as messages and set flags, so follow those.

#### The attack events

`attack` is logged when a thing of the keeper (player 3) gets attacked by another player's creature, or is destroyed while it
was attacked. It is debounced: one event per target per 5 game seconds, however many attackers it has, so a long fight
is one event every 5 seconds and a heart under attack is not a flood. A destroyed target is reported at once and once
(`destroyed: true`, its health 0). Besides the usual `n`, `time`, `type`, `text` it has `tick`, `heart` (true for the
Dungeon Heart: a heart under attack is `kind=attack` with `heart: true`), `destroyed`, `target` (id, kind, type, owner,
tile, health, maxHealth) and `attackers` (id, kind, type, owner, tile). The text reads like `Dungeon Heart of player 3 at
[10, 12] under attack by Dwarf of player 1, health 640/1000`. `level_wait` with `untilEvent` `attack` ends on it.
The headless world looks at the attacks after every tick; the running game looks whenever a tool reads it, so a
`level_wait` sees them tick by tick, but between two calls the time stamp is the time of the next read.

To watch for an attack on the Dungeon Heart use the `attack` events or `level_attacks`.

### level_push

An attack as one standing order. Without Call to Arms nothing holds fighters at a place: they go back to their jobs within seconds, and a
player has to pick them up and drop them again until the enemy Dungeon Heart falls. `level_push` does that. The target is `x`, `y`, or without them the
nearest enemy Heart that the keeper has seen (it is remembered). While time runs the order

- finds the **front**: the keeper's own claimed tile with the shortest open way to the target over ground it sees (in open mode over all ground, as `level_dig_path`). While no way is seen to the end it is the own tile where the seen way that comes nearest to the target begins, and `leadsTo` is the end of that way. As the imps claim, it moves on;
- drops the group there again when members have left it. The group is every fit fighter that is awake, but for the `guard` (default 2) nearest to the own Heart and `researchers` (default 2) of those that like to research, the ones at it first. New creatures join it;
- keeps `imps` (default 3, `0` for none) at work at the front while no enemy fighter is near it, one in 20 seconds at most: by Create Imp while more than 10000 mana is left after it and it costs no more than 10000 (or an eighth of the mana), else by moving own ones, the idle ones first, and of those that work never more than half. When the front has stood still for 40 seconds, as before a room of the enemy that has to be claimed, it wants twice as many. `impMana` is what the new ones cost so far.

Once the keeper has Call to Arms and 10000 mana more than it costs (1000 for the last steps to the target of a banner that stands), the push leads them with the banner, over the enemy's land too and to the end of the way that is seen: five steps beyond the front (ten where no enemy is seen and more than 24 are left, since each move costs the spell again), and as far
on whenever most of the group have caught up and no enemy fighter near it would then be more than 5 tiles from it, where nobody fights it (one behind a wall does not count). Then only those far behind are carried, and those that the banner calls but that have not moved for 20 seconds, wedged in a crowd. The banner calls every free creature,
the guard too. A banner that the player has put up it leads on in the same way. It takes the banner down when it ends. `banner` is where it stands, `atBanner` how many of the group are there and can fight, `onTheWay` `{n, last}` the others and the tile of the hindmost (they can queue before a hole in a wall), `atFront` (how many are near the front) is only told without a banner, `stepsFromBanner` how far it is from there to the target.

It is the player's own hand and mana: every regather takes 2 game seconds, at least 4 pass between two, and in test mode the next call of the player waits
until the hand is free. With something in the hand it can carry nobody: `waits` says so, and what still lies there after 10 seconds it puts down, a fighter at the front, an imp near the Heart (`putDown` counts them). It digs nothing: when the seen way ends before the target, `way` has the rectangles for `level_tag_tiles`.

```json
{"name": "level_push", "arguments": {"guard": 3}}
```
```json
{"target": [35, 35], "front": [28, 30], "stepsToTarget": 9, "fighters": 7, "began": 9, "stay": {"guard": 3, "researchers": 2}, "atFront": 5, "regathers": 1}
```

`stepsToTarget` is over open ground, or `no open way seen`. `fighters` is how many go now, `began` the most it had (only when that is more). A `warning` says when fewer than six fighters go. `level_summary.push` shows the same later. `stop: true` ends it; it ends by itself, with a
`push_ended` event that says why, when the own Heart is attacked and the guard is not stronger, when less than 40 percent of the group can still fight, when there is no land to drop on, or with the level. With `keepGoing: true` an attack on the own Heart does not end it, and the banner stays up: for a race, when the army would come home too late anyway.

#### The enemies_near events

`enemies_near` is logged when enemy fighters come near home, before they strike: they can walk (or fly) over ground the keeper sees to the Dungeon Heart in at most 24 steps, or to another room but a bridge in at most 10. An enemy behind rock is not near, however close it is, and one on its own keeper's land only within 10 steps of the Heart. The fields are those of `level_summary.approaching`, and `serious`: `false` for a single enemy that the fighters at home are stronger than. An enemy is told once, and again only after it was away for 60 game seconds; two events are at least 30 seconds apart unless three or more new enemies come. **Home** is the Heart and the keeper's rooms but the bridges, with 4 tiles round them: an imp at the end of a tunnel is not at home.

#### The spell_ready events

`spell_ready` is logged once when a spell that the keeper has cast could not be cast for a while, for its recharge time or for want of mana, and now can: `Inferno can be cast again: it costs 3500 mana, you have 9000`. Fields `spells` (names) and `new`: `true` when the keeper has got the spells just now, by research or the level's script. A spell that can be cast again at once is not told.

#### The reaper_left event

`reaper_left` is logged once when the Horned Reaper that the keeper has summoned goes back, with the reason: the mana for him has run out, his time is up, he was slapped or finds nothing more to destroy. On the screen he stands still for six seconds and fades away. `level_cast_spell` and `level_available` say in `stays` how long he will stay: the first 50 game seconds are free, then he costs his upkeep (2000 mana a second in the original data) as long as the keeper can pay.

#### The army_coming events

`army_coming` is logged when at least four enemy fighters in sight have come at least five steps nearer to the Dungeon Heart within 8 game seconds: `count`, `types`, `tile` of the first, its `steps` to the Heart, about how many `seconds` that takes, `home` as in `approaching`, and `narrow`: a tile of the keeper's land on their way that is one tile wide, the place for a door or a trap. It looks farther than `enemies_near` (24 steps), but sees only what the keeper sees: its own tunnel shows them, the dark does not. A patrol is not told: heroes whose objective leads them round a circle of action points, or to one far from the Heart, come nearer for a while and turn away again. It is told at most once in 90 seconds.

#### The floor_ready events

`floor_ready` is logged once when floor that was waited for is the keeper's: a block of at least 3 x 3 that it has tagged, or the tiles a `level_build_room` order had to leave out. `rect` is `[x1, y1, x2, y2]` for `level_build_room`. After 10 game minutes it is forgotten. A block that lies in another one that is ready is not told again, and ground that was ordered with `dig` is told by `room_built`.

#### Serious attacks

An attack event also has `serious`: `false` only for a single attacker on a single imp (a scout that passes by), `true` for the heart, a door or trap, a fighter (`target.fighter`), or two and more attackers. A script that waits for attacks can skip the ones that are not serious and report them at its next stop.

#### The sound log

`level_events` with `kind` shows what sound the game's events would make. It is opt-in: without `kind` the answer has
the events above and no sound entries. `kind` is one or more event types, comma separated (`sound`, `sound_missing`,
or any of the types above). `fromTick` and `toTick` limit the sound entries to a range of ticks, `limit` can go up to
20000 here. Sound entries are kept apart from the other events (the last 20000, the other log keeps 5000) and share
their numbering, so `after` works across both.

Every game event the server sends to the player service (the game's `ServerGameEventService`, the same events a
client gets) is run through the client's own `GameEventSounds.getSounds`. Each sound it picks is a `sound` entry, an
event that picks none is one `sound_missing` entry. The fields:

| Field | Meaning |
| --- | --- |
| `n`, `time`, `type`, `text` | As for every event, `type` is `sound` or `sound_missing` |
| `tick` | The world's tick counter when the event was sent: the ticks done before it, so an event of the first tick is 0 |
| `event` | The game event type, e.g. `CREATURE_CLAIM_TILE` |
| `category` | The sound category (`sound` only), e.g. `CREATURE_IMP` |
| `soundEvent` | The sound event id in that category (`sound` only) |
| `tile` | `{x, y}` of the sound as `getSounds` gives it, `null` if it is not positional. For `sound_missing` the tile of the event |
| `subject`, `target` | `{kind, id}` of the thing type the event is about or aimed at, `null` if none |
| `player` | The audience of the event, `null` for all players |
| `entity` | The id of the entity the event is about, `null` if none |
| `reason` | `sound_missing` only: `no sound`, or why the client does not take it from `getSounds` |

The log is **event level only**: the category and sound event, not which clip the sound engine would pick, nor
volume or pitch. A `sound_missing` entry is a game event that has no sound, for instance because the thing type has
no sound category or the category has no event of that kind, which is what to look for. The sounds the view makes on its own, such
as animations, rooms, doors, the interface and music, are not game events and are **not visible** here.

### Test set-up tools

Seven more tools set a headless level up for a test, past the rules of the game. The server only has them when it is started with `-DmcpWorld.setupTools=true`; without it they are not listed and a call says `unknown tool`. Leave the switch off for a game that is played: an agent that has them can win any level.

| Tool | Arguments | What it does |
|---|---|---|
| `setup_spawn` | `creature`, `x`, `y`, `level`, `owner` | Puts a new creature of a type (name or id) on a tile, for any player. Returns its entity id |
| `setup_set` | `player`, `gold`, `mana`, `entity`, `health` | Sets the gold (no more than the treasuries hold) or the mana of a player, or the health of an entity |
| `setup_unlock` | `player`, `what` | Makes all `rooms`, `spells` or `doors_traps` available, as the game's own cheats do; all three without `what` |
| `setup_terrain` | `x1`, `y1`, `x2`, `y2`, `to`, `player` | `to: "dug"` digs the tiles out at once, `to: "claimed"` also claims them for the player. Rooms and rock stay |
| `setup_room` | `x1`, `y1`, `type`, `x2`, `y2`, `player` | With `type`: digs and claims the rectangle and builds the room on it for the player, at once and for nothing. Without: the room on `x1`, `y1` (a Portal, say) goes to the player. A Dungeon Heart can't |
| `setup_save` | `file` | Writes the level as one of the game's own save games |
| `setup_load` | `file`, `seed`, `computer` | Loads a save game and makes it the current level, at the game time of the save. Returns what `load_level` returns |

A save keeps the entities, the players and the level script. It does not keep where the randoms were, which keepers the computer played with the settings of the level (give `computer` again), or the tasks that were handed out, so a loaded game goes on like the saved one but not tick for tick: its `level_hash` differs.

## The running game (the bridge)

Besides the headless worlds, an agent can read the game that runs in the GUI, and act in it as the keeper. The bridge
is a jME app state of the `mcp` source set. The game has no dependency on it: with the flag `-mcp <port>`, `Main`
loads `toniarts.openkeeper.mcp.McpBridgeState` by name. Without the flag the game is as it was.

### Start the game with the bridge

```
./gradlew runWithMcp -PmcpPort=7345 -PgameArgs="-level level1"
```

`-PmcpFog` switches on the fog of war of `level_map` (see there).

`runWithMcp` runs the game with the `mcp` classes on the class path and adds `-mcp <port>` (default 7345).
`-PgameArgs` holds the game's own arguments, separated by spaces (here `-level level1` starts that campaign level
directly). Passing `-mcp` to the game any other way (the normal `run` task, a distribution) does not work: the MCP
classes are not on its class path, and the game only logs a warning that says to use `runWithMcp`. The game needs
your Dungeon Keeper II files like for normal play.

The bridge listens on localhost only, accepts one connection at a time, and speaks the MCP stdio framing (one
JSON-RPC object per line) on the socket. A second client is refused or has to wait until the first one has closed.

### Connect a client

Most MCP clients speak stdio, so `BridgeProxy` copies its stdin and stdout to the bridge port. It is part of the
server jar (`./gradlew mcpWorldJar`), and like the rest of the server needs Java 25:

```
java -cp build/mcp-world/openkeeper-mcp-world.jar toniarts.openkeeper.mcp.BridgeProxy 7345
claude mcp add openkeeper-game -- java -cp /path/to/OpenKeeper/build/mcp-world/openkeeper-mcp-world.jar toniarts.openkeeper.mcp.BridgeProxy 7345
```

Start the game first: without a game on that port the proxy exits with `no game listens on localhost:7345`. A
client that speaks TCP can also connect to the port directly. Send `initialize`, then `notifications/initialized`,
then `tools/call` requests, for example
`{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"level_tile","arguments":{"x":5,"y":7}}}`.

### Tools of the bridge

The tool descriptions and schemas in the registry (`LevelReadTools`, `LevelActionTools`) are the reference for the
arguments and answers, the sections above explain them. In short:

| Tool | What it does |
| --- | --- |
| `level_summary` | The situation in one short call: gold, pay day, mana, heart, creatures by type and activity, rooms, enemies in sight, strength, attack, news |
| `level_status` | Game time, players (gold, mana, mana income and expense, creatures), Call to Arms banner, portal creature limit, heart health, result, flags, rooms, flashing tiles |
| `level_creatures` | The creatures, filtered by `owner` (the keeper is 3), `type`, `state`, `idle`, area; `short` form |
| `level_map` | The map in one call: overview, filtered hits as groups with rectangles, details of a small area |
| `level_tile` | One tile: terrain, owner, tile health, gold, tagged, room, things on it (with their health) |
| `level_attacks` | Who attacks whom: attacker and target with owner, tile and target health; `targetOwner` 3 = what attacks me |
| `level_research` | The research of the keeper: current entry with progress, the level's research order with the state of each entry (read only; the order can't be set, in the game neither) |
| `level_compare_strength` | Before an attack: the smallest group of fighters that is enough against the enemies seen at a place, or (with `ids`) a verdict on the fighters you name; abilities, traps and unseen enemies are not counted |
| `level_can_dig` | Before tagging: can an imp get to the tile or rectangle and dig it, now or after the others, and if not why |
| `level_dig_path` | Which tiles to dig and claim from our land to a tile, with the rectangles to tag; tags nothing |
| `level_line_of_sight` | Is the line from a tile to a tile or creature free for a ranged fighter (walls block, doors do not) |
| `level_portal_creatures` | Why the Portal brings nothing and what each creature needs: closed, limit, Lair space, rooms |
| `level_available` | What the keeper can build or cast now: rooms, doors, traps, spells and what the gold and mana pay for |
| `level_tasks` | Open tasks of a player with workers and which idle workers can reach them (`Task.isReachable`), flags `reachableByIdle` / `reachableByNone`; `kind`, `limit` |
| `level_events` | The log of messages, speech, flags, flashing tiles and buttons, attacks on the keeper's things, the end of the level, optionally the sound log |
| `level_tag_tiles` | Tags or untags a rectangle for digging |
| `level_build_room` | Builds a room on a rectangle of own claimed floor |
| `level_pick_up`, `level_drop` | Moves a creature with the keeper's hand |
| `level_drop_all` | Drops the whole hand on a tile, in order; each creature that can't go there goes to the nearest tile where it works (`fighters`: a worker or prisoner on top stops the drops) |
| `level_drop_gold`, `level_drop_chicken` | Pays or feeds creatures with the hand where they stand, or puts gold or chickens on the ground |
| `level_gather_fighters` | Picks up all fit fighters and drops them on a tile, in as many rounds as needed; says who stayed and why |
| `level_push` | One order for an attack: keeps the group at the foremost own tile towards the target, and moves it on as the imps claim |
| `level_dismiss` | Loses one creature on purpose: through the own Portal, or sacrificed in the own Temple |
| `level_call_to_arms`, `level_cancel_call_to_arms` | Sets, moves or takes down the Call to Arms banner |
| `level_cast_spell` | Casts any spell of the keeper (but Call to Arms) on a tile or a creature |
| `level_possess`, `level_possessed_walk`, `level_possessed_attack`, `level_possessed_cast`, `level_possessed`, `level_release` | Takes over a creature with Possession and leads it, see above |
| `level_place_door`, `level_place_trap` | Places a door or a trap blueprint of the keeper on its own floor |
| `level_sell` | Sells a trap, a door or room tiles of the keeper |
| `level_lock_door` | Locks or unlocks a built door of the keeper |
| `level_open_box` | Opens a special box on the keeper's own land |
| `level_slap` | Slaps a creature of the keeper with the hand, through the game's own slap |
| `level_camera` | Moves, follows, zooms, switches the view or reads the camera (the running game only) |
| `level_pause`, `level_resume` | Pause and resume the game, as the pause menu (the running game only) |
| `level_wait` | Lets the game run for ticks or seconds, or until a condition holds or the keeper is attacked |

The headless-only tools (`load_level`, `level_step`, the synthetic world) are not in the bridge. Until a level has
loaded the tools answer that no game is running.

### Good to know

- **One connection.** Close an old client or proxy before you start a new one.
- **Every call stops the game** for the time it takes (see below). Do not loop `level_tile` and do not fire many calls in
  parallel: `level_map` answers for an area or the whole map in one call, `level_tile` is for a single tile.
- **Ticks are game time.** One tick is a constant part of game time (`ticksPerSec` of the level). `seconds` converts with the same factor, `timeoutSeconds` of `level_wait` is real time.
- **The game exits after a win** in a game started with `-level`, and the bridge closes with it. It stays up until a
  client has been given the ended result once (`level_status` with `result.ended`, or the `end` event of
  `level_events`; then 1 s more for the reply), at most 30 s of real time; without a bridge it exits at once. After
  that expect connection errors. A loss does not exit: the debriefing follows.
- **Idle imps** can be woken with `level_pick_up` and `level_drop` on own claimed floor.

The tools are the same read tools and actions as for a headless level, with the same names, arguments and answers
(`level_camera` works only here). They share one implementation and one declaration, see `ToolRegistry`,
`LevelReadTools`, `LevelActionTools` and `WorldSource`.

- The actions go the way a click of the player goes: through the client's game session to the server, which queues
  the action for the start of the next logic tick. The tool returns when that tick has run it. A game that is
  paused runs no action, so every action and `level_wait` is refused with a tool error while the game is paused.
- If the pause (or the end of the game) comes after the check, the tool fails after its wait, and the action is
  **cancelled**: it stays in the queue of the paused game but does nothing when the game goes on, so a tool that
  reported an error has not happened later. A wait for a pause or end in the middle of it returns at once (within a
  quarter of a second) with the reason `paused` or `stopped`, not with its timeout.
- `level_build_room` is checked before it is sent, but the game builds tile by tile over the next ticks and a tile that
  is blocked at its turn is skipped, so `tilesOrdered` is not a promise that all of them get built: look at
  `level_status` (rooms) after time has run.

- The tools read the server side of the game, without the fog of war (`level_map` has one that the start can switch on). Each tool reads inside
  `GameLoopManager.readConsistent`, which holds all game loops between two frames (also while the game is paused),
  so the game stops for the time of one tool call.
- The keeper is player 3, which is the player of the local game session (`LocalGameSession`, it puts that player on
  every click). The bridge does not read the id from the client, a session of another player would have to tell
  it. The event log comes from a game session listener: messages, speech, the end of the game
  and the sound log (`kind` as in the headless server). The local session sends the sound events of player 3 only.
  A flag change is logged when a tool call sees it, with the game time of that call, not of the change.
- The `errors` of the game logic are not collected in the running game.

## Limits

- The synthetic world needs no game files and does not load real levels, that is what `load_level` is for. Its
  limits are the next five points. The synthetic level defines just enough: a few terrains, ten room types, four creature types (Imp, Goblin, Warlock, Troll) and the room
  furniture as plain objects. The creature stats are the same for all types.
- No graphics, sound or user interface. In the running game (bridge) there are screen-less read tools and the five
  actions above, which is what the headless levels have. No menu control (the player starts the
  level).
- No dungeon heart and no portal, so there is no mana and no new creatures arrive. Most rooms have no usable
  capacity on this level (a Training Room or Library has no training posts or bookcases), so the creatures other
  than the imps mostly stay idle. The imps claim and reinforce walls.
- Left out of the game loop: the keeper AI, level scripts and triggers, possession and the dungeon heart (the possession
  tools are for levels).
- The seed of the synthetic world sets only jME's shared random (`FastMath.rand`), so two of its runs with the same
  seed can differ. A real level sets all the randoms of the game logic and can be repeated, see `load_level` and
  `level_hash`. The randoms are the process's: stepping the synthetic world between two steps of a level changes
  the level's run.
- One synthetic world and one real level at a time. Calls run one after another.
- The things on a tile are known only after the first tick of a new world.
- The real level runs the game's own logic systems and the level's triggers, but without a client: no camera, sound,
  fog of war display or user interface, so what the game would show (speech, messages) is only in `level_events`.
  Not available as tools: setting the research order (the game has no
  such action), the keeper's interaction with objects. The keeper is always
  player 3, and a level with another human player is played the same way. The rival keepers are driven by the
  game's keeper AI (`KeeperAiSystem`) when the game setting `COMPUTER_PLAYER` is on (the default), as well as by the
  level's scripts. That setting comes from the user settings of this machine unless `load_level` is told otherwise, and
  its answer shows it (`settings`), so a run can differ between machines. Hand only picks up creatures.
- Loading takes a few seconds, and a real level holds a lot of memory. A level that was loaded before is stopped by
  the next `load_level`.
- A `tools/call` that comes before the client's `notifications/initialized` is not answered by the SDK.
