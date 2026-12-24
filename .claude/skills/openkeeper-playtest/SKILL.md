---
name: openkeeper-playtest
description: Let an agent play OpenKeeper on Linux or WSL through the MCP bridge while the user watches live in the browser, keeping a step log. Covers how to play and wait through MCP, the subagent brief, and (at the end) the setup of game, live view and recording. Use when the user wants to watch a playtest, or for an in-game check that needs real clicks.
---

# OpenKeeper playtest

An agent plays the real game hidden under Xvfb. The user watches in the browser and cannot control the game. Setup is in the last sections; a player needs only the first ones.

**Read [mcp-cheatsheet.md](mcp-cheatsheet.md) before the first move:** every tool with its arguments, spells included. What to do in the game and why: [dk2-gameplay](../dk2-gameplay/SKILL.md).

## Play mode

**MCP is always the standard.** The game is always started with `-mcp 7345` and the agent plays and reads through MCP. Playing blind is not allowed.

| Mode | What the agent uses |
|---|---|
| `mcp` (default) | MCP only, no screenshots |
| `hybrid` | MCP reads the state; the UI ("UI control" below) only for what the user should see, or what only the UI can do |
| `ui` | "UI control" only. Only if a brief explicitly asks; the bridge still runs |

The headless MCP server (`docs/mcp-world.md`) runs its own world, not the game on screen: it is not a substitute.

## Start (do this first)

1. Start the game (see "Setup"): `bash .claude/skills/openkeeper-playtest/scripts/live-start.sh <checkout> <level> :97`.
2. Check the bridge every 5 s: `ss -ltn | grep -q ':7345 ' && echo up`. **If it is not up within 60 s, stop and report**; do not play without it.
   If `level_camera` still answers "the level has not started to show" a minute later, the game may hang on the loading screen while its logic runs: stop it and start again.
3. `python3 .claude/skills/openkeeper-playtest/mcp.py --list` before the first move.
4. **Zoom out completely** (house rule): `level_camera {"zoom":-100}`. Only `zoom`, never `view`: that keeps the normal view.

## Calling the MCP

- Use the ready-made client, don't write your own: `python3 .claude/skills/openkeeper-playtest/mcp.py <tool> '<json args>'` (several `<tool> '<json>'` pairs run in order on one connection; `-` reads lines from stdin). `--list <tool>` shows one tool in full; look there before guessing an argument name. The bridge takes one connection at a time, so let each run end.
- **Every script and shell call of your own gets a time limit** (`timeout 30 …`, `timeout=` in `subprocess.run`): the ticks you wait for / 4 seconds at normal game speed, plus about 15 s. Example: 60 ticks are 60 / 4 = 15 s, so `timeout 30`. While a call hangs the game runs on and you cannot read what the user writes. After a timeout look for the cause, do not just repeat the call.
- **Coordinates:** tiles are `[x, y]`, `x` the column, `y` the row.
- **Think in ticks (house rule).** Plan waits and note log times in ticks (`level_wait` `ticks`). 4 ticks are one game second; at normal speed 60 ticks take about 15 s of real time. Only `timeoutSeconds` and other limits against a hanging call are real time.
- **Pause:** `level_pause` stops the game, `level_resume` goes on. **Actions and `level_wait` are refused while paused**; reading works. So: pause, read and decide, resume, act. Pause while you plan or wait for the user.
- **The hand is last in, first out.** Only the top creature can be dropped; `level_status.hand` lists it top first. `level_drop_all {x, y, fighters?}` drops the whole hand, each on the nearest tile that works; with `fighters: true` a worker on top stops it (`stopped`).
- **Drops:** fighters only on your own claimed land, imps also on unclaimed floor; never on rock, water, lava or a door; no fighter on the middle 3x3 of the Heart. A refusal names the reason and the nearest tile that works: use it.
- **`level_tasks`** flags open tasks: `reachableByIdle`, `reachableByNone`, `noIdleWorker` (all imps busy or in the hand, the task is not broken), `full`.
- **The map is one call:** `level_map` (filters `has: "gold"`, `room`, `owner`, `near`, `buildable`, `claimable`; `details: true` for a small area). `level_tile` is for one single tile, **never in a loop**, and no own scan script.
- **Flashing targets:** after every speech read `level_status.flashedTiles` (all tiles flashing now). `level_events` kind `flash` shows when a flash starts and stops, `flash_button` the flashing buttons (running game only).
- **`level_available`** lists what you can build and cast. It grows during a level: ask again after a speech, a new objective or finished research; a refused build can work later. Whether something can still come: `dk2-gameplay`, "Which room for what".
- **Camera:** it follows your actions and fights by itself. After the zoom at the start move it (`level_camera`: `x`/`y`, `dx`/`dy`, `follow`, `zoom`) only when the user asks; never verify with screenshots (each image doubles the token cost).

## Waiting

- Wait only with `level_wait`, never with a shell `sleep`, and never poll `level_status` or `level_creatures` in a loop. **Keep one call to about 15 s of real time: 60 ticks at normal speed**; repeat it. `timeoutSeconds: 30` is only the guard against a game that stops ticking.
- It returns early when its condition holds (`untilEvent`, `untilBuildable`, `untilGold`, `untilUntagged`, `untilEnemyNearHeart`), when the user interrupts, or **on its own when we are attacked at home** (`reason: "attack"`; no `untilEvent` is needed for that). Then `level_pause`, decide, `level_resume`, act (see `dk2-gameplay`, "Defence and combat").
- "At home" means: Heart, our creatures, doors, traps or rooms, or enemy fighters on our land. A fight on enemy land does not wake: there, check after each short wait.
- One fight wakes once. It wakes again when the Heart is hit for the first time or loses a further quarter, the attack moves more than 8 tiles, a new kind or 3 more attackers appear, or after 30 game seconds of quiet. During a fight look yourself (`level_attacks {"targetOwner":3}`, `level_status.heartHealth`).
- `interrupted: true` means the user wants you: pause if needed and read what they wrote. The user's chat reaches you only between two tool calls; they cut a wait with `scripts/interrupt.sh` or the "Interrupt agent" button on the live page.

## I want to … → use …

| I want to | use |
|---|---|
| get the overview | `level_summary {}` |
| see who is getting unhappy and why | `satisfaction` in `level_summary`, then `level_creatures {"state":"close"}` (or `unhappy`, `angry`) |
| know what I can build or cast | `level_available {}` |
| build a room as soon as possible | `level_wait {"ticks":60,"timeoutSeconds":30,"untilBuildable":"lair","x1":…,"y1":…,"x2":…,"y2":…}` (repeat; `buildable.missing` says what lacks), then `level_build_room {"type":"lair", same rectangle}` |
| dig a way to a place | `level_dig_path {"toX":…,"toY":…}`, then `level_tag_tiles {"x1":…,"y1":…,"x2":…,"y2":…}` for each rectangle of `tag` |
| gather my fighters | `level_gather_fighters {"x":…,"y":…,"guard":2}` (`guard`: how many stay by the Heart) |
| attack the enemy Heart and keep at it | `level_push {"guard":3}` (`"stop":true` ends it) |
| be warned before the Heart is attacked | `level_wait {"ticks":60,"timeoutSeconds":30,"untilEnemyNearHeart":true,"heartDistance":12}` |
| wait for a speech | `level_wait {"ticks":60,"timeoutSeconds":30,"untilEvent":"speech"}` |
| read only new events | `level_events {"after":<lastShown of the last answer>}` |
| cast a spell | `level_cast_spell {"spell":…, "id":…}` or `{"spell":…, "x":…, "y":…}`; Call to Arms: `level_call_to_arms {x, y}` |
| sell a room, door or trap | `level_sell {"x1":…,"y1":…}` (rectangle: also `x2`, `y2`) |
| know why the Portal brings nothing | `level_portal_creatures {}` |
| pick whom to send before an attack (drop only the `group`) | `level_compare_strength {"x":…,"y":…}` |
| check fighters you name | `level_compare_strength {"ids":[…],"x":…,"y":…}` |
| save or imprison a knocked-out creature | `level_creatures {"state":"unconscious"}`, pick up an imp and drop it on our land within 2 tiles of the body |

## Game end

- Check `level_status.result` (`{ended, won}`) after every wait, and the `end` event of `level_events`.
- With `-level` the game exits after a **win** and the bridge closes: connection errors (or "no game listens") are then expected. It waits at most 30 s until you have read the result once. A loss does not exit.
- **Never end the playtest on your own.** If you are stuck, or the level has ended, `level_pause` (if the game is still up) and ask the user what to do.

## Step log and bugs

- **Step log, mandatory:** one line per action: `HH:MM:SS | game time/tick | what | why (a few words)`. It goes to `$OK_STEPLOG` and onto the live page (`step` of `okdrive.sh`). Write `t?` if the time is not known.
- **Bugs:** fix nothing. Collect per bug: step, expected, happened, log line, screenshot if there is one, clear or unclear, and report them.

## Running it as a subagent

The brief gives the agent:
- the play mode (default `mcp`);
- the checkout to run (default: the current one) and the cleanup duty (see "End and clean up");
- the level, the goal and the situation;
- **no time limit**: the agent never ends on its own; if stuck it pauses and asks the user;
- the report: what was played, what worked, anomalies with log line, the step log path, what was not possible;
- the **scan report**, mandatory: whoever scanned tiles (several `level_tile` calls or an own script) names the area, number of calls, question, and why `level_map` or another tool did not answer it; else "keine Scans". It shows us gaps in the tools;
- the rule to commit, push and comment nothing.

A small model at low effort is usually enough; use another one if the user names it. The agent never ends the playtest and hands back no interim report as a final message.

## Setup: checkout and assets

Needs on Linux or WSL: `xvfb`, `xdotool`, `imagemagick`, `python3`; optional `ffmpeg` (smooth stream), `x11vnc` and `novnc` (noVNC). JDK 25 for Gradle (`JAVA_HOME`). The DK2 data must be there and the assets converted (start the game once). Under WSL the settings file `~/.OpenKeeper/openkeeper.properties` needs `X11PlatformPreferred(bool)=true`.

- One playtest at a time. Do not build or run in a checkout somebody is working in; use a separate worktree with its own `openkeeper.properties`.
- A second checkout can share converted assets through a symlink `assets/Converted`. `live-start.sh` then refuses to start if `ModelsVersion` in `openkeeper.properties` differs from `MODELS(n, …)` in `AssetsConverter.java`: the game would reconvert through the link into the shared copy.
- Back up `~/.OpenKeeper/openkeeper.properties` and `~/.OpenKeeper/saves` before the run.

## Setup: start and live view

`live-start.sh [checkout] [level] [display]` (checkout: default the one the script is in) starts:
- Xvfb and the game via `./gradlew runWithMcp -PmcpPort=7345 "-PgameArgs=-level <level>"` (`OK_MCP_PORT` changes the port, `OK_GAME_ARGS` the game's arguments);
- game sound ON, on the user's speakers (noVNC has no audio). `OK_MUTE=1` for hidden checks;
- the live page **http://localhost:8765** (stream, step log on the right);
- if installed, noVNC at **http://localhost:6080/vnc.html?autoconnect=1&view_only=1&resize=scale**.

Logs, step log, recordings and PIDs are under `OK_WORKDIR` (default `~/.OpenKeeper/playtest`).

If a leftover of an earlier playtest holds a port, stop it (PIDs in `<OK_WORKDIR>/live/pids`); if something else holds it, report that. **Tell the user the link** before playing (a subagent sends it to its caller once the level has loaded).

Stream (`scripts/live-server.py`): variables `OK_STREAM_FPS` (15), `OK_STREAM_WIDTH` (1280), `OK_STREAM_Q` (7, lower = better), `OK_STREAM_RETRY` (5 s), `OK_STREAM=0` (off). Without ffmpeg the page shows about 3 screenshots a second. A test setup beside a running one: `OK_LIVE=<dir> OK_PORT=<port> OK_VNC=0` (`OK_LIVE` for `live-stop.sh` too).

**Recording** (off): `OK_RECORD=1` writes MP4 to `<OK_WORKDIR>/live/rec/<date-time>[-<OK_RECORD_NAME>].mp4` (`OK_RECORD_CRF` 26). Recordings show original game graphics: they stay local, never commit, upload or attach them, and delete them when the playtest is done.

## End and clean up (mandatory)

1. Quit through the menu if possible, then `bash scripts/live-stop.sh [checkout]`. It stops only the processes of this playtest. **Never** `./gradlew --stop` (kills other builds' daemons).
2. Restore the two backups.
3. Remove only a worktree this run created.
4. Delete recordings the user does not want.

## UI control (`hybrid` and `ui` only)

- `source scripts/okdrive.sh` gives `move`, `click`, `rclick`, `key`, `wheel`, `shot`, `step`, `glog`, `wait_game`. Leave about 1.5 s between actions so a human can follow. Check each result with a screenshot or the log (e.g. `Added task Dig tile`).
- **Dropping from the hand is a RIGHT click**; a left click selects or digs. With a room, door or trap selected, the first right click only cancels that mode.
- An imp in the hand shows a white skull at the pointer: that is normal. A drop ban is the red circle with a slash on a red tile.
- Do not press Esc: it can open the Options menu ("Continue Game" closes it).
- Why Xvfb and not the WSLg window (`:0`): world clicks fail there, because XWayland ignores synthetic pointer motion. `okdrive.sh` jiggles 1 px before each click. The pointer in noVNC is the viewer's own and controls nothing (start x11vnc with `-nobell`).
- Black flickering walls and violet tiles mean wrong model versions, not a game bug.
