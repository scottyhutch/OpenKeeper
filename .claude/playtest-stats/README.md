# Playtest statistics

A local win/loss record of OpenKeeper playtests run by the `playtester` agent (`.claude/agents/playtester.md`). The
hooks in `.claude/settings.json` run `hook.sh` when such an agent starts and stops, and for no other agent type. It
needs `sh` and Python 3.8 or newer; without a working Python it does nothing.

The agent plays through the MCP server, which this folder does not contain (see `docs/mcp-world.md` where the server
is present).

## What is recorded, and where

One entry per run in `~/.claude/playtest-stats/results.json` (or in the file named by `$PLAYTEST_DB`):

- the result line of the agent's report: level, outcome, ticks, seconds, mode, start, help, commit, branch, dirty and
  the reason if not won
- what the game itself answered about the end of the level
- date, runtime, model, effort, tool calls, tokens and an estimated cost
- the description of the agent call, the commit of the folder the session works in, and the path of the transcript

A description that starts with `D` and a number (such as `D<number>: ...`, a numbering for delegated jobs) gives the run
that short name. Without one, the agent id names it.

The record stays on your machine: nothing is sent anywhere.

## See it

    python3 .claude/playtest-stats/stats.py show          # summary
    python3 .claude/playtest-stats/stats.py show --all    # and every run

On Windows use `python` or `py`, or `sh .claude/playtest-stats/hook.sh show --all`.

## Correct a run

The result of the game counts before the agent's report. To overrule both, set `checked=yes`:

    python3 .claude/playtest-stats/stats.py set <agent id or D number> outcome=won checked=yes

## Make the page

    python3 .claude/playtest-stats/page.py <existing folder>

It writes `index.html` there. **Read it before you share it:** it prints the reasons the agents wrote in their own
words and, for a run that never reported, the error message from its transcript.

## Turn it off

Remove the two hooks from `.claude/settings.json`. To switch them off only for yourself, put
`"disableAllHooks": true` in `.claude/settings.local.json`; that switches off all your other hooks as well. Delete
`~/.claude/playtest-stats` to remove the record.

## Tests

    python3 -m unittest discover -s .claude/playtest-stats

They use made-up data and a temporary record.
