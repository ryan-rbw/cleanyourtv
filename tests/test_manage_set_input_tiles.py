"""tools/manage.py's `set` refuses an input_tiles entry the launcher would skip."""
import json
import unittest

from test_manage_set_package_lists import ThemeSetCase

GOOD = ["com.example.tvinput/.HdmiInputService/HW3=PS5", "com.example.tvinput/.HdmiInputService/HW2=PS4 Pro"]


class InputTilesTest(ThemeSetCase):
    def test_a_tile_list_is_written_trimmed(self):
        self.assertIsNone(self.set_key(json.dumps([f" {entry} " for entry in GOOD]), "input_tiles"))
        self.assertEqual(self.written()["input_tiles"], GOOD)

    def test_an_entry_the_launcher_skips_is_refused(self):
        for entry in ("PS5", "HDMI 3=PS5", "com.example.tvinput/.S/HW3=", "=PS5", 3):
            with self.subTest(entry=entry):
                self.refused(json.dumps([GOOD[0], entry]), "input_tiles", "Nothing was written")


def load_tests(loader, tests, pattern):
    return loader.loadTestsFromTestCase(InputTilesTest)


if __name__ == "__main__":
    unittest.main()
