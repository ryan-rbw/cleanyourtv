"""The launcher handover must always end in a known state, and always be undoable.

test_launcher_handover.py covers the flow; this file covers what it could not: an answer lost in the
batch that disables the stock launcher, a signal at that point, Android's real chooser component, bad
operator input, and the record that lets restore.sh bring the stock launcher back.
"""
import contextlib
import io
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import tempfile
import time
import unittest
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_launcher_handover as base  # noqa: E402

ROOT = base.ROOT
CHOOSER = "android/com.android.internal.app.ResolverActivity"
STOCK = "com.google.android.tvlauncher"
OURS = "com.gathin.tvhome"
sys.path.insert(0, str(ROOT / "tools"))
import recovery  # noqa: E402


class InstallerTest(base.HandoverTest):
    """Reuses the simulated TV, not the inherited cases (load_tests drops those)."""

    def index(self, commands, needle):
        return next(i for i, c in enumerate(commands) if needle in c)

    def test_answer_lost_while_disabling_still_reaches_the_home_check(self):
        # The TV ran pm disable-user, the answer never came back, and the TV is reachable again at once.
        result, state = self.handover(lose_disable_answer=True)
        self.assertTrue(any("set-home-activity" in c for c in state["commands"]), result.stderr)
        self.assertEqual(state["home"], base.NEW_HOME)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("did not finish", result.stderr)
        self.assertIsNone(self.record())

    def test_answer_lost_and_home_not_taken_rolls_back(self):
        result, state = self.handover(lose_disable_answer=True, set_home_fails=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(state["stock_disabled"], "the stock launcher must be enabled again")
        self.assertIn("owns Home again", result.stderr)

    def test_recovery_file_is_on_disk_before_the_stock_launcher_is_disabled(self):
        result, state = self.handover()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue(state["recovery_file_at_disable"],
                        "a crash of this computer right after the disable must leave the commands on disk")
        self.assertIsNone(self.record(), "a finished handover needs no recovery file")

    def test_unwritable_recovery_file_stops_before_anything_is_disabled(self):
        if os.geteuid() == 0:
            self.skipTest("root ignores the folder's mode")
        self.home.chmod(0o500)
        self.addCleanup(self.home.chmod, 0o700)
        result, state = self.handover()
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(any("pm disable-user" in c for c in state["commands"]))

    def test_termination_during_the_handover_rolls_back(self):
        result, state = self.handover(signal_at_disable=int(signal.SIGTERM))
        self.assertEqual(result.returncode, 143, result.stderr)
        self.assertFalse(state["stock_disabled"])
        self.assertEqual(state["home"], base.STOCK_HOME)
        self.assertNotIn("Installed.", result.stdout)

    def test_interrupt_during_the_handover_rolls_back(self):
        result, state = self.handover(signal_at_disable=int(signal.SIGINT))
        self.assertEqual(result.returncode, 130, result.stderr)
        self.assertFalse(state["stock_disabled"])

    def test_a_signal_rolls_back_when_nobody_reads_the_output_any_more(self):
        # Ctrl-C also ends the `tee` behind a pipe, and a closed terminal takes the output with it: the
        # handler died on its own first message, with the stock launcher off.
        def execute(env):
            close, closed = Path(f"{self.state_path}.close"), Path(f"{self.state_path}.closed")
            for flag in (close, closed):
                flag.unlink(missing_ok=True)
            reader, writer = os.pipe()
            run = subprocess.Popen(self.command(), cwd=self.launcher, env=env, stdout=writer, stderr=writer)
            os.close(writer)
            os.set_blocking(reader, False)
            deadline = time.monotonic() + 120
            while not close.exists() and run.poll() is None and time.monotonic() < deadline:
                try:
                    os.read(reader, 65536)
                except BlockingIOError:
                    time.sleep(0.02)
            os.close(reader)
            closed.touch()
            run.wait(timeout=120)
            return run

        for sig, status in ((signal.SIGINT, 130), (signal.SIGTERM, 143), (signal.SIGHUP, 129), (signal.SIGPIPE, 141)):
            with self.subTest(sig=sig), mock.patch.object(self, "execute", execute):
                result, state = self.handover(signal_at_disable=int(sig), output_gone=True)
                self.assertTrue(any("pm disable-user" in c for c in state["commands"]))
                self.assertEqual(result.returncode, status)
                self.assertFalse(state["stock_disabled"], "the stock launcher must be on again")
                self.assertEqual(state["home"], base.STOCK_HOME)

    def test_bad_package_names_are_refused_before_the_tv_is_asked(self):
        for name in ("STOCK_LAUNCHER", "LAUNCHER_APPLICATION_ID"):
            for bad in ("com.x.tv; reboot", "$(reboot)", "launcher", "-rf"):
                with self.subTest(name=name, bad=bad):
                    result, state = self.handover(env_extra={name: bad})
                    self.assertEqual(result.returncode, 2, result.stderr)
                    self.assertEqual(state["commands"], [])

    def test_a_core_package_is_never_accepted_as_the_stock_launcher(self):
        for core in ("com.android.systemui", "com.android.tv.settings"):
            with self.subTest(core=core):
                result, state = self.handover(env_extra={"STOCK_LAUNCHER": core})
                self.assertNotEqual(result.returncode, 0)
                self.assertFalse(any("pm disable-user" in c for c in state["commands"]))

    def test_the_handover_is_recorded_before_the_first_change(self):
        result, state = self.handover()
        self.assertEqual(result.returncode, 0, result.stderr)
        files = list((self.home / ".cleanyourtv").glob("handover-*.json"))
        self.assertEqual(len(files), 1)
        record = json.loads(files[0].read_text())
        self.assertEqual((record["stock"], record["stock_state"], record["home"], record["launcher"]),
                         (STOCK, "enabled", base.STOCK_HOME, OURS))
        self.assertLess(self.index(state["commands"], "pm list packages"),
                        self.index(state["commands"], "pm install"))

    def test_a_handover_that_cannot_be_recorded_changes_nothing(self):
        result, state = self.handover(no_packages=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(any("pm install" in c or "pm disable-user" in c for c in state["commands"]))


PWSH = shutil.which("pwsh")


@unittest.skipUnless(PWSH, "needs pwsh")
class InstallerPs1Test(base.HandoverTest):
    """The same promises from build-and-install.ps1, with the APK already built (SKIP_BUILD=1)."""

    def setUp(self):
        super().setUp()
        shutil.copy2(ROOT / "launcher" / "build-and-install.ps1", self.launcher)
        client = self.base / "tools" / "venv" / "Scripts" / "python.exe"
        client.parent.mkdir()
        shutil.copy2(self.base / "tools" / "venv" / "bin" / "python", client)
        apk = self.launcher / "app/build/outputs/apk/release/app-release.apk"
        apk.parent.mkdir(parents=True)
        apk.write_text("apk")
        shutil.copy2(ROOT / "launcher" / "app" / "build.gradle", self.launcher / "app")

    def reached_the_disable(self, state):
        # Without this a script that stops early passes every "nothing is left disabled" case.
        self.assertTrue(any("pm disable-user" in c for c in state["commands"]))

    def command(self):
        return [PWSH, "-NoProfile", "-File", str(self.launcher / "build-and-install.ps1")]

    def handover(self, env_extra=None, **overrides):
        return super().handover(env_extra={"SKIP_BUILD": "1", **(env_extra or {})}, **overrides)

    def test_success(self):
        result, state = self.handover()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(state["home"], base.NEW_HOME)
        self.assertTrue(state["recovery_file_at_disable"])
        self.assertIsNone(self.record())
        self.assertEqual(len(list((self.home / ".cleanyourtv").glob("handover-*.json"))), 1)

    def test_answer_lost_and_home_not_taken_rolls_back(self):
        result, state = self.handover(lose_disable_answer=True, set_home_fails=True)
        self.assertNotEqual(result.returncode, 0)
        self.reached_the_disable(state)
        self.assertFalse(state["stock_disabled"], result.stdout + result.stderr)

    def test_a_handover_that_cannot_be_recorded_changes_nothing(self):
        result, state = self.handover(no_packages=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("could not be recorded", result.stdout + result.stderr)
        self.assertFalse(any("pm install" in c or "pm disable-user" in c for c in state["commands"]))

    def test_a_bad_application_id_is_refused_before_the_tv_is_asked(self):
        result, state = self.handover(env_extra={"LAUNCHER_APPLICATION_ID": "com.x.tv; reboot"})
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("not a package name", result.stdout + result.stderr)
        self.assertEqual(state["commands"], [])


class FakeDevice:
    def __init__(self, home=base.STOCK_HOME, disabled=(), installed=(STOCK, OURS, "com.x.ads")):
        self.home, self.disabled, self.installed = home, set(disabled), set(installed)

    def shell(self, command, **_):
        if "resolve-activity" in command:
            return self.home + "\n"
        if "pm list packages" in command:
            names = self.disabled if " -d" in command else self.installed
            return "".join(f"package:{n}\n" for n in sorted(names))
        return "1.0\n"

    def close(self):
        pass


class RecordTest(unittest.TestCase):
    HOST = "192.168.1.50"

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        patch = mock.patch.dict(os.environ, HOME=tmp.name)
        patch.start()
        self.addCleanup(patch.stop)
        self.list = Path(tmp.name) / "debloat.txt"
        self.list.write_text("com.x.ads\n")
        self.noise = mock.patch("sys.stdout"), mock.patch("sys.stderr")
        for p in self.noise:
            p.start()
            self.addCleanup(p.stop)

    def on(self, device):
        return mock.patch.object(recovery, "reach", return_value=device)

    def handover(self, device):
        with self.on(device):
            return recovery.save_handover(OURS, STOCK, self.HOST)

    def save(self, device):
        with self.on(device):
            return recovery.save(str(self.list), self.HOST)

    def plan(self):
        return recovery.restore_commands(str(self.list), STOCK, self.HOST)

    def test_launcher_first_list_second_still_restores_the_stock_launcher(self):
        self.handover(FakeDevice())
        self.save(FakeDevice(home=base.NEW_HOME, disabled=[STOCK]))
        plan = self.plan()
        self.assertIn(f"pm enable {STOCK}", plan)
        self.assertIn(f"cmd package set-home-activity --user 0 {base.STOCK_HOME}", plan)
        self.assertNotIn(f"cmd package set-home-activity --user 0 {base.NEW_HOME}", plan)

    def test_a_handover_under_another_address_is_named(self):
        self.handover(FakeDevice())
        self.save(FakeDevice(home=base.NEW_HOME, disabled=(STOCK,)))
        path = recovery.handover_path(self.HOST)
        path.rename(path.with_name("handover-192.168.1.99.json"))
        said = io.StringIO()
        with contextlib.redirect_stderr(said):
            self.plan()
        self.assertIn("handover-192.168.1.99.json", said.getvalue())

    def test_a_stock_launcher_the_owner_had_off_stays_off(self):
        self.handover(FakeDevice(home=CHOOSER, disabled=[STOCK]))
        self.save(FakeDevice(home=base.NEW_HOME, disabled=[STOCK]))
        self.assertNotIn(f"pm enable {STOCK}", self.plan())

    def test_reinstalling_keeps_the_original_handover(self):
        self.handover(FakeDevice())
        self.handover(FakeDevice(home=base.NEW_HOME, disabled=[STOCK]))
        # A run that died half way: the stock launcher is off and Home is the chooser.
        self.handover(FakeDevice(home=CHOOSER, disabled=[STOCK]))
        self.assertEqual(recovery.load_handover(self.HOST)["stock_state"], "enabled")

    def test_a_damaged_handover_record_is_refused(self):
        self.handover(FakeDevice())
        path = recovery.handover_path(self.HOST)
        good = json.loads(path.read_text())
        for key, value in (("stock", "x; reboot"), ("home", "$(reboot)"), ("launcher", 7),
                           ("stock_state", "maybe"), ("version", 99)):
            with self.subTest(key=key):
                path.write_text(json.dumps({**good, key: value}))
                with self.assertRaises(SystemExit):
                    recovery.load_handover(self.HOST)
        path.write_text("{")
        with self.assertRaises(SystemExit):
            recovery.load_handover(self.HOST)

    def test_a_home_with_a_dollar_reaches_the_tv_whole(self):
        inner = "com.x.home/.Main$Inner"
        self.save(FakeDevice(home=inner, installed=(STOCK, "com.x.ads", "com.x.home")))
        line = next(c for c in self.plan() if "set-home-activity" in c)
        said = subprocess.run(["sh", "-c", "printf %s " + line.rsplit(" ", 1)[1]], capture_output=True, text=True)
        self.assertEqual(said.stdout, inner)

    def test_a_restored_record_does_not_speak_for_the_next_cycle(self):
        # Cycle one: the package was on. After the restore the owner turns it off by hand.
        self.save(FakeDevice())
        recovery.mark_restored(str(self.list), self.HOST)
        self.assertIn("pm enable com.x.ads", self.plan(), "running restore twice is still safe")
        self.save(FakeDevice(disabled=["com.x.ads"]))
        self.assertNotIn("pm enable com.x.ads", self.plan())
        archived = list((Path(os.environ["HOME"]) / ".cleanyourtv").glob("*.restored-*"))
        self.assertEqual(len(archived), 1, "the old record is kept aside, never deleted")

    def test_an_unfinished_cycle_keeps_the_first_record(self):
        self.save(FakeDevice())
        self.save(FakeDevice(disabled=["com.x.ads"]))
        self.assertIn("pm enable com.x.ads", self.plan())

    def test_network_stack_is_a_core_package(self):
        names = ["com.google.android.networkstack", "com.android.networkstack.inprocess",
                 "com.google.android.networkstack.tethering", "com.x.networkstack"]
        self.assertEqual(recovery.core_packages(names), names[:3])


def load_tests(loader, tests, pattern):
    suite = unittest.TestSuite()
    for case in (InstallerTest, InstallerPs1Test, RecordTest):
        for name in case.__dict__:
            if name.startswith("test"):
                suite.addTest(case(name))
    return suite


if __name__ == "__main__":
    unittest.main()
