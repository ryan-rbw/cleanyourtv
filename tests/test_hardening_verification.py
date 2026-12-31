"""Exit 0 means "done and checked", nothing less.

restore.sh and disable.sh used to end with 0 after saying they could not check the result, disable.sh
also after a safety check had left listed packages on, and check.py --fix disabled packages with no
record to undo them from. A list can also name the one TV it is for.
"""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_check_fix_record as fix_record  # noqa: E402
import test_disable_verify as disable_verify  # noqa: E402
import test_drift_check as drift  # noqa: E402
import test_restore_verify as restore_verify  # noqa: E402
import test_tv_batch_connection as batch  # noqa: E402

UNVERIFIED = 3
FAILING_READS = '''
if "--batch" not in sys.argv[1:] and any(part in sys.argv[-1] for part in state.get("fail_reads", [])):
    sys.exit(1)
if "--batch" in'''


class RestoreExitTest(restore_verify.RestoreVerifyTest):
    script = "restore.sh"

    def setUp(self):
        super().setUp()
        (self.tools / "tv.py").write_text(restore_verify.FAKE_TV.replace('\nif "--batch" in', FAILING_READS, 1))

    def change(self, **changes):
        state = json.loads(self.state_path.read_text())
        self.state_path.write_text(json.dumps({**state, **changes}))

    def marked(self):
        return self.record_path.with_name(self.record_path.name + ".restored").exists()

    def test_a_package_read_back_that_fails_is_not_success(self):
        self.tv()
        self.change(fail_reads=["pm list packages -d --user 0"])
        result, output = self.restore(self.script)
        self.assertEqual(result.returncode, UNVERIFIED, output)
        self.assertFalse(self.marked(), "an unchecked restore must stay repeatable as it is")

    def test_a_home_read_back_that_fails_is_not_success(self):
        self.tv()
        self.change(fail_reads=["resolve-activity"])
        result, output = self.restore(self.script)
        self.assertEqual(result.returncode, UNVERIFIED, output)

    def test_a_refusal_outranks_an_unfinished_check(self):
        self.tv(refuse=["com.example.enabled"])
        self.change(fail_reads=["resolve-activity"])
        result, output = self.restore(self.script)
        self.assertEqual(result.returncode, 1, output)

    def test_home_is_checked_when_the_tv_resolves_the_stock_launcher(self):
        # No record: the plan asks the TV for the stock launcher's Home. Nothing looked at the result.
        self.record_path.unlink()
        self.tv(home_refused=True)
        result, output = self.restore(self.script)
        self.assertEqual(result.returncode, 1, output)
        self.assertIn("Home did not go back", output)

    def test_a_verified_restore_marks_its_record(self):
        self.tv()
        before = self.record_path.read_text()
        result, output = self.restore(self.script)
        self.assertEqual(result.returncode, 0, output)
        self.assertTrue(self.marked())
        self.assertEqual(self.record_path.read_text(), before, "the record is the only copy: never rewritten")


class DisableExitTest(disable_verify.DisableVerifyTest):
    entry = "sh"

    def setUp(self):
        super().setUp()
        fake = (self.tools / "tv.py").read_text()
        (self.tools / "tv.py").write_text(fake.replace(disable_verify.MAIN, """
plain_answer = answer


def answer(command):
    if command == "getprop ro.product.device":
        return state.get("device", "") + "\\n"
    return plain_answer(command)
""" + disable_verify.MAIN, 1))

    def test_a_package_a_safety_check_left_on_is_not_a_complete_run(self):
        # The list names the only launcher; the Home guard keeps it.
        self.write_list([disable_verify.BEFORE, disable_verify.STOCK])
        self.tv()
        result, sent = self.disable(self.entry)
        self.assertNotIn(f"pm disable-user --user 0 {disable_verify.STOCK}", sent)
        self.assertEqual(result.returncode, UNVERIFIED, self.output(result))
        self.assertIn("Not complete", self.output(result))

    def device_list(self, device):
        self.write_list([disable_verify.BEFORE])
        path = Path(self.list_path)
        path.write_text(f"# requires-device: {device}\n" + path.read_text())

    def test_a_read_back_that_fails_is_not_success(self):
        self.tv(enabled_fails=True)
        result, _ = self.disable(self.entry)
        self.assertEqual(result.returncode, UNVERIFIED, self.output(result))

    def test_a_list_for_another_tv_is_refused(self):
        self.device_list("BRAVIA_UR3")
        for answer in ("BRAVIA_VH2", "BRAVIA_UR31", ""):
            with self.subTest(answer=answer):
                self.tv(device=answer)
                result, sent = self.disable(self.entry)
                self.assertEqual(result.returncode, 1, self.output(result))
                self.assertIn("BRAVIA_UR3", self.output(result))
                self.assertFalse([c for c in sent if "disable-user" in c])

    def test_a_list_for_this_tv_runs(self):
        self.device_list("BRAVIA_UR3")
        self.tv(device="BRAVIA_UR3")
        result, sent = self.disable(self.entry)
        self.assertEqual(result.returncode, 0, self.output(result))
        self.assertIn(f"pm disable-user --user 0 {disable_verify.BEFORE}", sent)

    def test_a_malformed_requirement_is_refused(self):
        self.device_list("BRAVIA UR3; reboot")
        self.tv(device="BRAVIA_UR3")
        result, sent = self.disable(self.entry)
        self.assertEqual(result.returncode, 1, self.output(result))
        self.assertFalse([c for c in sent if "disable-user" in c])


class RestoreShTest(RestoreExitTest):
    """restore.sh only."""

    def setUp(self):
        super().setUp()
        fake = (self.tools / "tv.py").read_text()
        new = fake.replace("def answer(command):\n", "def answer(command):\n"
                           "    if command == 'getprop ro.product.device':\n        return state.get('device', '')\n"
                           "    if state.get('list_error') and command.startswith('pm list packages -d'):\n"
                           "        return 'cmd: Failure calling service package\\n'\n", 1)
        self.assertNotEqual(new, fake)
        (self.tools / "tv.py").write_text(new)

    def test_an_error_text_is_not_a_package_list(self):
        self.tv()
        self.change(list_error=True)
        result, output = self.restore(self.script)
        self.assertEqual(result.returncode, UNVERIFIED, output)
        self.assertFalse(self.marked())

    def test_a_list_for_another_tv_is_not_undone_here(self):
        self.list_path.write_text("# requires-device: BRAVIA_UR3\n" + self.list_path.read_text())
        for device, status in (("BRAVIA_VH2", 1), ("", 0), ("BRAVIA_UR3", 0)):
            with self.subTest(device=device):
                self.tv()
                self.change(device=device)
                result, output = self.restore(self.script)
                self.assertEqual(result.returncode, status, output)
                still_off = "com.example.enabled" in json.loads(self.state_path.read_text())["disabled"]
                self.assertEqual(still_off, status == 1)


@unittest.skipUnless(restore_verify.PWSH, "needs pwsh")
class RestorePs1Test(RestoreExitTest):
    script = "restore.ps1"


@unittest.skipUnless(restore_verify.PWSH, "needs pwsh")
class DisablePs1Test(DisableExitTest):
    entry = "ps1"


class CheckFixTest(fix_record.CheckFixRecordTest):
    def test_fix_refuses_a_tv_the_list_is_not_for(self):
        self.tv(installed=drift.BASE, disabled=[])
        self.list_path.write_text("# requires-device: BRAVIA_UR3\n" + self.list_path.read_text())
        for args in (["--fix"], []):
            result = self.run_check(*args, str(self.list_path))
            self.assertEqual(result.returncode, 2, result.stdout + result.stderr)
            self.assertIn("it is for BRAVIA_UR3", result.stderr)
        self.assertFalse([c for c in self.sent() if "disable-user" in c or "set-home" in c])

    def test_fix_without_a_record_disables_nothing(self):
        self.tv(installed=drift.BASE, disabled=[])
        result = self.run_check("--fix", str(self.list_path), seed=False)
        self.assertEqual(result.returncode, 2, result.stdout + result.stderr)
        self.assertIn("disable.sh", result.stderr)
        self.assertFalse([c for c in self.sent() if "disable-user" in c or "set-home" in c])

    def test_fix_on_a_restored_record_disables_nothing(self):
        self.tv(installed=drift.BASE, disabled=[])
        self.apply_list()
        self.undo()
        self.set_state(commands=[])
        result = self.run_check("--fix", str(self.list_path))
        self.assertEqual(result.returncode, 2, result.stdout + result.stderr)
        self.assertFalse([c for c in self.sent() if "disable-user" in c])


class ClosedReaderTest(batch.TvBatchConnectionTest if hasattr(batch, "TvBatchConnectionTest") else unittest.TestCase):
    def test_every_command_is_sent_when_the_reader_stops_reading(self):
        # `disable.sh ... | head -1` must not leave half a list on the TV.
        with tempfile.TemporaryDirectory() as folder:
            log = Path(folder) / "sent"
            (Path(folder) / "adb_shell" / "auth").mkdir(parents=True)
            for name, text in (("__init__.py", ""), ("auth/__init__.py", ""),
                               ("auth/keygen.py", batch.STUB_KEYGEN), ("auth/sign_pythonrsa.py", batch.STUB_SIGNER),
                               ("adb_device.py", "import os\nclass AdbDeviceTcp:\n"
                                "    def __init__(self, *a, **k): pass\n    def connect(self, **k): pass\n"
                                "    def close(self): pass\n    def shell(self, c, **k):\n"
                                "        open(os.environ['LOG'], 'a').write(c + '\\n')\n"
                                "        return 'x' * 200000\n")):
                (Path(folder) / "adb_shell" / name).write_text(text)
            key = Path(folder) / ".android"
            key.mkdir()
            tools = Path(folder) / "tools"
            tools.mkdir()
            shutil.copy2(batch.ROOT / "tools" / "tv.py", tools)
            (tools / "adbkey").mkdir()
            for name in ("adbkey", "adbkey.pub"):
                (tools / "adbkey" / name).write_text("k")
            env = dict(os.environ, TV_HOST="192.168.1.50", PYTHONPATH=folder, LOG=str(log), HOME=folder)
            run = subprocess.Popen([sys.executable, str(tools / "tv.py"), "--batch"], env=env, text=True,
                                   stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            run.stdout.close()
            run.stdin.write("one\ntwo\nthree\n")
            run.stdin.close()
            said = run.stderr.read()
            run.stderr.close()
            run.wait(timeout=30)
            self.assertEqual(log.read_text().split(), ["one", "two", "three"], said)


def load_tests(loader, tests, pattern):
    suite = unittest.TestSuite()
    for case, names in ((RestoreExitTest, RestoreExitTest), (RestoreShTest, RestoreShTest), (RestorePs1Test, RestoreExitTest),
                        (DisableExitTest, DisableExitTest), (DisablePs1Test, DisableExitTest),
                        (CheckFixTest, CheckFixTest), (ClosedReaderTest, ClosedReaderTest)):
        for name in names.__dict__:
            if name.startswith("test"):
                suite.addTest(case(name))
    return suite


if __name__ == "__main__":
    unittest.main()
