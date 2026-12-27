"""Tests with made-up data. The record is always a temporary file, never the real one."""
import json, os, shutil, subprocess, sys, tempfile, unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
TMP = tempfile.TemporaryDirectory()
os.environ["PLAYTEST_DB"] = str(Path(TMP.name) / "results.json")  # before the import: stats reads it once
sys.path.insert(0, str(HERE))
import page, stats

LINE = ("RESULT: level=m3 outcome=won ticks=400 mode=headless start=fresh help=no commit=unknown "
        "branch=unknown dirty=unknown")


def tearDownModule():
    TMP.cleanup()


class ParseTest(unittest.TestCase):
    def test_result_line(self):
        r = stats.parse("Report.\n" + LINE)
        self.assertEqual(("3", "won", "400", "100"), (r["level"], r["outcome"], r["ticks"], r["seconds"]))

    def test_reason_runs_to_the_end_of_the_line(self):
        r = stats.parse("RESULT: level=2 outcome=lost reason=the Heart fell, outcome=won was never near")
        self.assertEqual("lost", r["outcome"])
        self.assertEqual("the Heart fell, outcome=won was never near", r["reason"])

    def test_no_or_unfilled_line(self):
        self.assertIsNone(stats.parse("No result here."))
        self.assertIsNone(stats.parse("RESULT: level=<level> outcome=<won|lost|undecided>"))


class HookTest(unittest.TestCase):
    def setUp(self):
        self.folder = Path(tempfile.mkdtemp(dir=TMP.name))
        if stats.DB.exists():
            stats.DB.unlink()

    def transcript(self, won):
        """A made-up transcript in which the game answers that the level ended."""
        answer = json.dumps({"ticks": 400, "heartMaxHealth": 100, "result": {"ended": True, "won": won}})
        lines = [
            {"type": "assistant", "timestamp": "2000-01-01T00:00:00Z", "message": {
                "id": "m1", "model": "claude-sonnet-5-6", "usage": {"input_tokens": 10, "output_tokens": 5},
                "content": [{"type": "tool_use", "id": "t1", "name": "mcp__openkeeper__level_status", "input": {}}]}},
            {"type": "user", "timestamp": "2000-01-01T00:00:01Z", "message": {
                "content": [{"type": "tool_result", "tool_use_id": "t1", "content": answer}]}},
        ]
        path = self.folder / "agent-test.jsonl"
        path.write_text("".join(json.dumps(x) + "\n" for x in lines), encoding="utf-8")
        path.with_suffix(".meta.json").write_text(json.dumps({"description": "D999: made-up run"}), encoding="utf-8")
        return path

    def send(self, command, event, transcript, **more):
        data = dict(agent_type="playtester", agent_id="test", hook_event_name=event, cwd=str(self.folder),
                    agent_transcript_path=str(transcript), **more)
        done = subprocess.run(command, input=json.dumps(data).encode(), capture_output=True, timeout=60)
        self.assertEqual(0, done.returncode, done.stderr)
        return done.stdout.decode()

    def start_and_stop(self, command, won, report):
        path = self.transcript(won)
        self.send(command, "SubagentStart", path)
        self.assertEqual("", self.send(command, "SubagentStop", path, last_assistant_message=report).strip())
        return stats.load()["test"]

    @unittest.skipUnless(shutil.which("sh"), "no sh")
    def test_through_the_hook_script(self):
        run = self.start_and_stop([shutil.which("sh"), (HERE / "hook.sh").as_posix()], True, LINE)
        self.assertEqual(("D999", "won", "won"), (run["d"], run["outcome"], run["game_outcome"]))
        self.assertIn("runtime", run)
        self.assertEqual(1, run["tool_calls"])

    def test_report_that_contradicts_the_game(self):
        run = self.start_and_stop([sys.executable, str(HERE / "stats.py"), "hook"], False, LINE)
        self.assertEqual(("won", "lost"), (run["outcome"], run["game_outcome"]))
        self.assertEqual("lost", stats.outcome(run))
        self.assertTrue(stats.differs(run))
        shown = self.show("--all")
        self.assertIn("DIFFERS: report won, game lost", shown)
        self.assertIn("Report and game DIFFER: D999", shown)

    def test_missing_result_line_is_asked_for(self):
        command = [sys.executable, str(HERE / "stats.py"), "hook"]
        answer = self.send(command, "SubagentStop", self.transcript(True), last_assistant_message="Done.")
        self.assertEqual("block", json.loads(answer)["decision"])

    def test_other_agent_types_are_ignored(self):
        data = {"agent_type": "other", "agent_id": "x", "hook_event_name": "SubagentStart"}
        subprocess.run([sys.executable, str(HERE / "stats.py"), "hook"], input=json.dumps(data).encode(),
                       check=True, timeout=60)
        self.assertFalse(stats.DB.exists())

    def show(self, *args):
        return subprocess.run([sys.executable, str(HERE / "stats.py"), "show", *args], capture_output=True,
                              check=True, timeout=60).stdout.decode(errors="replace")

    def test_show(self):
        stats.change(lambda runs: runs.update(a={"level": "3", "outcome": "won", "date": "2000-01-01 00:00"},
                                              b={"level": "3", "outcome": "lost", "date": "2000-01-02 00:00"}))
        self.assertIn("1/2 = 50 %", self.show())

    def test_page_builds(self):
        stats.change(lambda runs: runs.update(a={"level": "3", "outcome": "lost", "reason": "stuck: at a <door>",
                                                 "date": "2000-01-01 00:00"}))
        html = page.build()
        self.assertIn('<html lang="en">', html)
        self.assertIn("Stuck: at a \\u003cdoor>", html)
        for left in ("__DATA__", "__TODAY__", "__STAMP__", "__PRICED__"):
            self.assertNotIn(left, html)


if __name__ == "__main__":
    unittest.main()
