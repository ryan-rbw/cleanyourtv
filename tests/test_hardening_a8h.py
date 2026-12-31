"""The XBR-65A8H setup in tv/xbr-65a8h holds what its owner asked for, and the locked requirements stay whole."""
import json
from pathlib import Path
import re
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import recovery  # noqa: E402

FOLDER = ROOT / "tv" / "xbr-65a8h"
KEEP = """com.google.android.katniss com.google.android.tv.assistant com.sony.dtv.assistantadapter
com.sony.dtv.voicerecognitionconfirmation com.google.android.tv.remote.service com.google.android.apps.mediashell
com.sony.dtv.airplayapp com.sony.dtv.homekit com.vewd.core.service com.sony.dtv.networkapp.wifidirect
com.mediatek.wfd com.sony.dtv.seeds.iot.remotestart com.sony.dtv.interactivetvutil com.sony.dtv.update
com.sony.dtv.systemupdate com.sony.dtv.oadservice com.sony.dtv.tvx com.sony.dtv.tvapi
com.sony.dtv.sonysystemservice com.sony.dtv.sonyvendorservice com.mediatek.dmagent com.android.vending
com.google.android.gms com.google.android.tvlauncher com.netflix.ninja com.google.android.youtube.tv
com.amazon.amazonvideo.livingroom com.disney.disneyplus com.apple.atve.sony.appletv""".split()


class A8hTest(unittest.TestCase):
    def setUp(self):
        self.listed = recovery.read_list(str(FOLDER / "debloat.txt"))

    def test_nothing_the_owner_or_the_tv_needs_is_listed(self):
        self.assertEqual(set(self.listed) & set(KEEP), set())
        self.assertEqual([n for n in self.listed if re.search(r"tvinput|braviasync|bluetooth|inputmethod", n)], [])
        self.assertEqual(recovery.core_packages(self.listed), [])

    def test_every_line_was_tried_on_another_ur3_set(self):
        known = (ROOT / "examples" / "sony-bravia-4k-ur3" / "debloat.txt").read_text()
        self.assertEqual([n for n in self.listed if n not in known], [])
        self.assertEqual(len(self.listed), len(set(self.listed)))
        self.assertIn(f"{len(self.listed)} packages to turn off", (FOLDER / "README.md").read_text())

    def test_the_list_names_its_tv(self):
        self.assertIn("# requires-device: BRAVIA_UR3\n", (FOLDER / "debloat.txt").read_text())

    def test_the_theme_uses_real_keys_and_guards_the_oled(self):
        config = json.loads((FOLDER / "config.json").read_text())
        documented = (ROOT / "themes" / "README.md").read_text()
        self.assertEqual([key for key in config if f"`{key}`" not in documented], [])
        self.assertEqual(config["live_tv_package"], "com.sony.dtv.tvx")
        self.assertEqual(config["dock_apps"], ["com.netflix.ninja", "com.google.android.youtube.tv",
                                               "com.spotify.tv.android", "org.jellyfin.androidtv"])
        self.assertGreater(config["home_idle_clock_minutes"], 0)
        self.assertFalse(config["clock_glow"] or config["ambient_glow"])
        # Pictures are fine on an OLED only while they keep changing and the clock's are darkened.
        self.assertTrue(0 < config["wallpaper_rotation_minutes"] <= 10)
        self.assertGreaterEqual(config["clock_wallpaper_dim"], 40)


class LockTest(unittest.TestCase):
    def test_every_locked_package_has_a_hash_and_covers_the_requirements(self):
        locked = {}
        for name in ("requirements.lock", "requirements-build.lock"):
            for block in re.split(r"\n(?=[a-z])", (ROOT / "tools" / name).read_text()):
                if "==" in block.split("\n")[0]:
                    locked[block.split("==")[0].strip()] = block
        self.assertEqual([n for n, block in locked.items() if "--hash=sha256:" not in block], [])
        wanted = [re.split(r"[=<>]", line)[0] for line in (ROOT / "tools" / "requirements.txt").read_text().split()]
        self.assertEqual([n for n in wanted if n not in locked], [])


if __name__ == "__main__":
    unittest.main()
