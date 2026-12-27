"""Win/loss record of OpenKeeper playtests.
stats.py hook            called by Claude Code (SubagentStart/SubagentStop, JSON on stdin)
stats.py show [--all]    print the statistics
stats.py set ID k=v ...  add or correct a run by hand (ID = agent id or D number)
The record is ~/.claude/playtest-stats/results.json (or $PLAYTEST_DB).
"""
import json, os, re, statistics, subprocess, sys, time
from datetime import datetime
from pathlib import Path

DB = Path(os.environ.get("PLAYTEST_DB") or Path.home() / ".claude" / "playtest-stats" / "results.json")
OUTCOMES = ("won", "lost", "undecided")
TICKS_PER_SECOND = 4  # game time
FORMAT = ("RESULT: level=<e.g. 5 or 6a> outcome=<won|lost|undecided> ticks=<game ticks> seconds=<game seconds> "
          "mode=<headless|visible> start=<fresh|snapshot> help=<yes|no> commit=<of the build> branch=<of the build> "
          "dirty=<yes|no> reason=<only if not won, last on the line: lost = the cause in one short sentence; "
          "undecided = user|limit|error|stuck and a few words>")
LINE = re.compile(r"^[\s*`>-]*RESULT:\s*(.+?)[\s*`]*$", re.M)
FIELDS = ("level", "outcome", "ticks", "seconds", "mode", "start", "help", "commit", "branch", "dirty")


def change(edit):
    """Load, edit and store the record while holding a lock."""
    DB.parent.mkdir(parents=True, exist_ok=True)
    lock = DB.with_suffix(".lock")
    for _ in range(50):
        try:
            os.close(os.open(lock, os.O_CREAT | os.O_EXCL))
            break
        except (FileExistsError, PermissionError):
            try:
                if time.time() - lock.stat().st_mtime > 30:
                    lock.unlink()
            except OSError:
                pass
            time.sleep(0.1)
    else:
        raise SystemExit("record is locked")
    try:
        runs = load()
        edit(runs)
        tmp = DB.with_suffix(".tmp")
        tmp.write_text(json.dumps(runs, indent=1, ensure_ascii=False), encoding="utf-8")
        os.replace(tmp, DB)
    finally:
        lock.unlink()


def load():
    return json.loads(DB.read_text(encoding="utf-8")) if DB.exists() else {}


def parse(text):
    found = LINE.findall(text or "")
    if not found:
        return None
    line, reason = found[-1], None
    m = re.search(r"\breason=(.*)$", line)
    if m:  # free text to the end of the line, so that it cannot look like a field
        line, reason = line[:m.start()], m[1].strip(" \"'`*")[:300]
    r = dict(re.findall(r"(\w+)=([^\s|,;`*]+)", line))
    if r.get("outcome") not in OUTCOMES or not r.get("level"):
        return None
    r["level"] = re.sub(r"^(level|m)", "", r["level"].lower())
    for k in ("ticks", "seconds"):
        if k in r and not r[k].isdigit():
            del r[k]
    if "ticks" in r:
        r.setdefault("seconds", str(int(r["ticks"]) // TICKS_PER_SECOND))
    out = {k: r[k] for k in FIELDS if k in r}
    if reason and reason != "-" and not reason.startswith("<") and r["outcome"] != "won":
        out["reason"] = reason
    return out


def transcript(d):
    p = d.get("agent_transcript_path")
    if p:
        return Path(p)
    return Path(d.get("transcript_path", "x")).with_suffix("") / "subagents" / f"agent-{d['agent_id']}.jsonl"


def meta(d):
    """Description, model and effort that Claude Code stores beside the transcript."""
    try:
        m = json.loads(transcript(d).with_suffix(".meta.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    out = {k: m[k] for k in ("model", "effort") if m.get(k)}
    out["task"] = m.get("description", "")
    n = re.match(r"D\d+", out["task"])
    if n:
        out["d"] = n.group()
    return out


# Dollars per million tokens: input, cache write 5 min, cache write 1 h, cache read, output.
# Source: https://platform.claude.com/docs/en/about-claude/pricing, read 2026-12-26. Global routing, no fast mode.
PRICED = "2026-12-26"
PRICES = {
    "claude-fable-5-2": (8, 10, 16, 0.20, 40),
    "claude-opus-5-6": (4, 5, 8, 0.20, 20),
    "claude-opus-5-5": (4, 5, 8, 0.20, 20),
    "claude-sonnet-5-6": (2, 2.50, 4, 0.10, 10),
    "claude-sonnet-5-5": (2, 2.50, 4, 0.10, 10),
    "claude-sonnet-5": (2, 2.50, 4, 0.20, 10),
    "claude-haiku-4-5": (1, 1.25, 2, 0.10, 5),
    "claude-haiku-5-5": (0.10, 0.125, 0.20, 0.01, 0.50),
}
LONG_PRICES = {"claude-haiku-5-5": (100_000, (0.50, 0.625, 1, 0.05, 2.50))}  # requests with a longer prompt

# What the running game answers about its end. Only live answers count: play-result.txt and log files can be old
ENDED = (
    # level_status
    re.compile(r'"heartMaxHealth":\s*\d+,\s*"result":\s*\{(?P<body>[^{}]{0,80})\}'),
    re.compile(r'"result":\s*\{(?P<body>[^{}]{0,80})\}\s*,\s*"flags"'),
    # mcp.py --short
    re.compile(r'tick (?P<tick>\d+) gold \S+ mana \S+ hand \S+ result \{(?P<body>[^{}]{0,80})\}'),
    # the end event of level_events; player 3 is us, other keepers can lose too
    re.compile(r'"type":\s*"end",\s*"text":\s*"(?P<won>won|lost) by player 3"[^{}]{0,60}?"tick":\s*(?P<tick>\d+)'),
    re.compile(r'"tick":\s*(?P<tick>\d+)[^{}]{0,60}?"type":\s*"end",\s*"text":\s*"(?P<won>won|lost) by player 3"'),
)
NEW_GAME = re.compile(r"load_level|live-start\.sh|resume\.py")


def observations(text):
    """(ended, won, tick) for every answer of the game in a tool result."""
    for pattern in ENDED:
        for m in pattern.finditer(text):
            g = m.groupdict()
            if g.get("won"):
                yield True, g["won"] == "won", g["tick"]
                continue
            body = dict(re.findall(r'"(ended|won)":\s*(true|false)', g["body"]))
            tick = g.get("tick")
            if not tick:
                before = re.findall(r'"ticks":\s*(\d+)', text[max(0, m.start() - 4000):m.start()])
                tick = before[-1] if before else None
            yield body.get("ended") == "true", body.get("won") == "true", tick


def cost_of(model, use):
    """Dollars of one request, None for a model without a price."""
    name = re.sub(r"-\d{8}$", "", model or "")
    if name not in PRICES or use.get("speed") == "fast":
        return None
    write = use.get("cache_creation_input_tokens") or 0
    hour = (use.get("cache_creation") or {}).get("ephemeral_1h_input_tokens") or 0
    counts = (use.get("input_tokens") or 0, write - hour, hour, use.get("cache_read_input_tokens") or 0,
              use.get("output_tokens") or 0)
    price = PRICES[name]
    if name in LONG_PRICES and sum(counts[:4]) > LONG_PRICES[name][0]:
        price = LONG_PRICES[name][1]
    factor = 1.1 if use.get("inference_geo") == "us" else 1
    return factor * sum(c * p for c, p in zip(counts, price)) / 1e6


def scan(path, stretches=(), deadline=8.0):
    """Everything the transcript tells: tool time within the stretches, tokens, cost, tool calls and the result the
    game answered. None if it cannot be read in time."""
    begun, calls, requests, made = {}, [], {}, set()
    ends, again, open_after = [], False, False
    until = time.monotonic() + deadline
    try:
        with open(path, encoding="utf-8", errors="replace") as lines:
            for number, line in enumerate(lines, 1):
                if time.monotonic() > until:
                    return None
                if '"assistant"' not in line and '"user"' not in line:
                    continue
                try:
                    x = json.loads(line)
                    if x.get("type") not in ("assistant", "user"):
                        continue
                    at = datetime.fromisoformat(x["timestamp"].replace("Z", "+00:00")).timestamp()
                    m = x["message"]
                    if x["type"] == "assistant" and m.get("usage") and m.get("model") != "<synthetic>":
                        requests[m.get("id") or number] = (m.get("model"), m["usage"])  # one message, several lines
                    content = m["content"] if isinstance(m["content"], list) else []
                    for b in content:
                        if b["type"] == "tool_use":
                            name = b.get("name", "")
                            if name != "SubagentHandback":
                                made.add(b["id"])
                            shell = name in ("Bash", "PowerShell") or name.startswith("mcp__")
                            begun[b["id"]] = (at, shell)
                            if ends and shell and NEW_GAME.search(json.dumps(b.get("input"))):
                                again = True
                        elif b["type"] == "tool_result" and b["tool_use_id"] in begun:
                            start, shell = begun.pop(b["tool_use_id"])
                            calls.append((start, at))
                            if not shell:  # a file that was read can quote any answer
                                continue
                            out = b.get("content")
                            if not isinstance(out, str):
                                out = " ".join(p.get("text", "") for p in out or [] if isinstance(p, dict))
                            while '\\"' in out:
                                out = out.replace('\\"', '"')
                            for ended, won, tick in observations(out):
                                if ended:
                                    ends.append((won, tick, number, at))
                                elif ends:
                                    open_after = True
                except (ValueError, KeyError, TypeError):
                    continue
    except OSError:
        return None
    total, done = 0.0, 0.0
    for a, b in sorted(calls):
        for start, end in stretches:
            lo, hi = max(a, start, done), min(b, end)
            total += max(0.0, hi - lo)
        done = max(done, b)
    out = {"tool_seconds": round(total), "tool_calls": len(made)}
    if requests:
        uses = [u for _, u in requests.values()]
        out["tokens"] = {short: sum(u.get(k) or 0 for u in uses) for short, k in (
            ("input", "input_tokens"), ("output", "output_tokens"),
            ("cache_write", "cache_creation_input_tokens"), ("cache_read", "cache_read_input_tokens"))}
        costs = [cost_of(model, u) for model, u in requests.values()]
        if None not in costs:
            out["cost"], out["priced"] = round(sum(costs), 4), PRICED
    # one game, one result: a second result or a game that runs again after one makes it unsure
    if ends and len({e[0] for e in ends}) == 1 and not again and not open_after:
        won, tick, number, at = ends[0]
        out["game_outcome"] = "won" if won else "lost"
        out["game_source"] = f"transcript line {number}" + (f", tick {tick}" if tick else "")
        out["end_at"] = at
    else:
        out["game_outcome"] = "not found"
        out["game_source"] = "several games in one run" if ends else "no answer of the game about its end"
    return out


def cut_off(path):
    """Why an agent that never reported stopped, from the last message of its transcript; None if that does not show it
    (it may still be running)."""
    try:
        with open(path, "rb") as f:
            f.seek(0, os.SEEK_END)
            f.seek(max(0, f.tell() - 200_000))
            tail = f.read().decode("utf-8", "replace").splitlines()
    except OSError:
        return None
    for line in reversed(tail):
        try:
            x = json.loads(line)
        except ValueError:
            continue
        if not isinstance(x, dict) or x.get("type") not in ("assistant", "user"):
            continue
        content = x.get("message", {}).get("content")
        text = content if isinstance(content, str) else " ".join(
            b.get("text", "") for b in content or [] if isinstance(b, dict))
        if x.get("isApiErrorMessage"):
            return ("limit: " if x.get("error") == "rate_limit" else "error: ") + text[:120]
        if x["type"] == "user" and text.startswith("[Request interrupted"):
            return "user: interrupted"
        return None
    return None


def why(r):
    """The reason a run was not won: the agent's own, else what the transcript shows."""
    if outcome(r) == "won":
        return None
    if r.get("reason"):
        return r["reason"]
    return cut_off(r["transcript"]) if r.get("transcript") and r.get("outcome") in ("open", "undecided") else None


def outcome(r):
    """The result that counts: checked by hand, else the game's, else the agent's."""
    if r.get("checked") != "yes" and r.get("game_outcome") in ("won", "lost"):
        return r["game_outcome"]
    return r.get("outcome", "open")


def differs(r):
    return r.get("game_outcome") in ("won", "lost") and r["game_outcome"] != r.get("outcome")


def verified(r):
    return r.get("checked") == "yes" or r.get("game_outcome") in ("won", "lost")


def head(folder):
    """Short commit of the checkout the session works in: the state of the guides."""
    try:
        r = subprocess.run(["git", "-C", folder, "rev-parse", "--short=9", "HEAD"], capture_output=True, text=True,
                           timeout=5)
    except (OSError, subprocess.SubprocessError):
        return None
    return r.stdout.strip() if r.returncode == 0 else None


def clock(run, event, d):
    """Add up the active stretches of the agent. A resumed agent starts again; after a follow-up of a stop hook it
    stops a second time without a new start."""
    now = time.time()
    if event == "SubagentStart":
        if "since" in run:
            if now - run["since"] < 5:  # the same start, seen by a second copy of this hook
                return
            run["runtime_partial"] = "yes"  # the last stretch never stopped (interrupted): its length is unknown
        run["since"] = now
        return
    start = run.pop("since", None) or (run.get("stopped") if d.get("stop_hook_active") else None)
    run["stopped"] = now
    if start is None:
        return
    stretches = run.setdefault("stretches", [])
    stretches.append([round(start, 1), round(now, 1)])
    run["runtime"] = round(sum(b - a for a, b in stretches))


def hook():
    d = json.loads(sys.stdin.buffer.read().decode("utf-8"))
    if d.get("agent_type") != "playtester":
        return
    aid, event = d["agent_id"], d["hook_event_name"]
    result = parse(d.get("last_assistant_message")) if event == "SubagentStop" else None
    guides = head(d.get("cwd") or ".") if event == "SubagentStart" else None

    def edit(runs):
        run = runs.setdefault(aid, {"date": datetime.now().strftime("%Y-%m-%d %H:%M"), "outcome": "open"})
        for k, v in meta(d).items():
            run.setdefault(k, v)
        if guides:
            run.setdefault("guides", guides)
        run["transcript"] = str(transcript(d))
        clock(run, event, d)
        if event == "SubagentStop":
            run.setdefault("model", "sonnet")  # not named in the call: defaults of agents/playtester.md
            run.setdefault("effort", "low")
            try:  # the statistics must never break the session
                found = scan(transcript(d), run.get("stretches", ()))
                if found:
                    found.pop("end_at", None)
                    if "runtime" not in run:
                        del found["tool_seconds"]
                    run.update(found)
            except Exception:
                pass
        if result and not run.get("checked"):
            run.pop("reason", None)
            run.update(result)
        elif event == "SubagentStop" and run["outcome"] == "open" and d.get("stop_hook_active"):
            run["outcome"] = "unclear"
    try:
        change(edit)
    except (Exception, SystemExit):
        pass
    if event == "SubagentStop" and not result and not d.get("stop_hook_active"):
        print(json.dumps({"decision": "block", "reason":
              "The result line is missing. Repeat your final report and end it with this line, filled in "
              "(undecided if the level was neither won nor lost, unknown for a value you do not have): " + FORMAT}))


def ticks(r):
    if "ticks" in r:
        return int(r["ticks"])
    return int(r["seconds"]) * TICKS_PER_SECOND if "seconds" in r else None


def minutes(seconds):
    return f"{seconds / 60:.0f}" if seconds >= 600 else f"{seconds / 60:.1f}"


def medians(won):
    """Median ticks, game minutes and agent runtime of won runs; "-" where nothing is known."""
    t = [ticks(r) for r in won if ticks(r) is not None]
    # a run continued from a snapshot or with a lost stretch does not tell how long a whole level takes
    run = [int(r["runtime"]) for r in won
           if "runtime" in r and r.get("runtime_partial") != "yes" and r.get("start") != "snapshot"]
    t = statistics.median(t) if t else None
    return (f"{'-' if t is None else round(t):>7}{'-' if t is None else minutes(t / TICKS_PER_SECOND):>7}"
            f"{minutes(statistics.median(run)) if run else '-':>7}")


def dollars(value):
    return "-" if value is None else f"${value:.2f}"


def describe(key, r):
    """One run on a few short lines."""
    o = outcome(r)
    check = "game" if r.get("game_outcome") in ("won", "lost") else "by hand" if r.get("checked") == "yes" else "unchecked"
    if differs(r):
        check = f"DIFFERS: report {r.get('outcome')}, game {r['game_outcome']}"
    first = [r.get("d", key), r.get("date", ""), f"L{r.get('level', '?')}",
             f"{r.get('model', '?')} {r.get('effort', '')}".strip(), r.get("mode", "?"), o, f"[{check}]"]
    second = []
    if ticks(r) is not None:
        second.append(f"ticks={ticks(r)} game={minutes(ticks(r) / TICKS_PER_SECOND)}min")
    if "runtime" in r:
        part = " (partial)" if r.get("runtime_partial") == "yes" else ""
        part += " (cut at level end)" if r.get("runtime_cut") else ""
        second.append(f"agent={minutes(int(r['runtime']))}min{part}")
        if "tool_seconds" in r:
            tools = int(r["tool_seconds"])
            second.append(f"tools={minutes(tools)}min rest={minutes(max(0, int(r['runtime']) - tools))}min")
    if "tool_calls" in r:
        second.append(f"calls={r['tool_calls']}")
    if "tokens" in r:
        t = r["tokens"]
        second.append("tok in/out/cw/cr=" + "/".join(
            f"{t[k] / 1e6:.2f}M" for k in ("input", "output", "cache_write", "cache_read")))
    if "cost" in r:
        second.append(f"cost={dollars(r['cost'])}")
    third = [f"{k}={r[k]}" for k in ("commit", "branch", "dirty", "guides", "start", "help")
             if k in r and not (k == "start" and r[k] == "fresh")]
    if why(r):
        third.append(f"reason={why(r)}")
    return "\n".join(["  ".join(str(p) for p in first)]
                     + ["    " + "  ".join(line) for line in (second, third) if line])


def show(everything):
    runs = load()
    order = lambda s: [int(x) if x.isdigit() else x for x in re.split(r"(\d+)", s)]
    model = lambda r: f"{r.get('model', '?')} {r.get('effort', '')}".strip()
    keys = (("Level", lambda r: r.get("level", "?")), ("Model", model),
            ("Level + model", lambda r: f"{r.get('level', '?')} / {model(r)}"))
    groups = {}
    for title, key in keys:
        g = groups[title] = {}
        for r in runs.values():
            g.setdefault(key(r), []).append(r)
    for title, _ in keys:
        timed = title != "Model"  # a median over different levels says nothing
        print(f"{title:22}{'runs':>5}{'won':>5}{'lost':>5}{'other':>6}  {'won of decided':15}"
              + (f"{'ticks':>7}{'game':>6}{'agent':>7}" if timed else ""))
        for name in sorted(groups[title], key=order):
            o = [outcome(r) for r in groups[title][name]]
            w, l = o.count("won"), o.count("lost")
            rate = f"{w}/{w + l} = {100 * w // (w + l)} %" if w + l else "-"
            print(f"{name:22}{len(o):5}{w:5}{l:5}{len(o) - w - l:6}  {rate:15}"
                  + (medians([r for r in groups[title][name] if outcome(r) == "won"]) if timed and w else ""))
        print()
    print("Cost in US dollars, approximate. med: median of the won runs. per win: all runs of the row / its wins.")
    for title in ("Model", "Level + model"):
        print(f"{title:22}{'won':>4}{'med cost':>10}{'med calls':>10}{'per win':>9}")
        for name in sorted(groups[title], key=order):
            rows = groups[title][name]
            won = [r for r in rows if outcome(r) == "won" and "cost" in r]
            if not won:
                continue
            known = [r["cost"] for r in rows if "cost" in r]
            mark = "" if len(known) == len(rows) else f"  ({len(rows) - len(known)} runs without cost)"
            print(f"{name:22}{len(won):4}{dollars(statistics.median(r['cost'] for r in won)):>10}"
                  f"{round(statistics.median(r['tool_calls'] for r in won)):>10}{dollars(sum(known) / len(won)):>9}{mark}")
        print()
    wrong = [r.get("d", k) for k, r in runs.items() if differs(r)]
    print(f"Checked by the game or by hand: {sum(map(verified, runs.values()))} of {len(runs)}"
          + (f". Report and game DIFFER: {', '.join(wrong)}" if wrong else ""))
    if everything:
        print()
        for k, r in sorted(runs.items(), key=lambda x: x[1].get("date", "")):
            print(describe(k, r))


if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else "show"
    if cmd == "hook":
        try:
            hook()
        except Exception:
            pass
    elif cmd == "set":
        def edit(runs):
            want = sys.argv[2]
            k = next((k for k, r in runs.items() if want in (k, r.get("d"))), want)
            run = runs.setdefault(k, {"date": datetime.now().strftime("%Y-%m-%d %H:%M"), "outcome": "open"})
            if re.fullmatch(r"D\d+", want):
                run["d"] = want
            run.update(a.split("=", 1) for a in sys.argv[3:])
        change(edit)
    else:
        show("--all" in sys.argv)
