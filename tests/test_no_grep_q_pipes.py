"""No `... | grep -q` in a script that runs under pipefail.

grep -q leaves at the first match, the writer before it can then die of SIGPIPE, and pipefail turns the match
into a failure: now and then, more often on a busy computer. build-and-install.sh called a launcher that had
started "did not start" that way. Use a here-string (`grep -q x <<< "$y"`). Commands the TV's own shell runs
are left alone: it has no pipefail.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
PIPED = re.compile(r"(?<!\|)\|\s*grep\s+-[A-Za-z]*q")


def findings(text):
    if "pipefail" not in text:
        return []
    return [n for n, line in enumerate(text.splitlines(), 1)
            if PIPED.search(line) and not line.lstrip().startswith("#") and "dumpsys package" not in line]


class NoGrepQPipesTest(unittest.TestCase):
    def test_the_scripts(self):
        scripts = [*ROOT.glob("tools/*.sh"), *ROOT.glob("launcher/*.sh")]
        self.assertGreater(len(scripts), 3)
        self.assertEqual({p.name: findings(p.read_text()) for p in scripts if findings(p.read_text())}, {})

    def test_the_check_sees_one(self):
        self.assertEqual(findings('set -euo pipefail\nif echo "$x" | grep -qF y; then'), [2])


if __name__ == "__main__":
    unittest.main()
