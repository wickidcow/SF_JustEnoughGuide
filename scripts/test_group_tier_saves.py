"""Guard the scheduled startup loop against full YAML saves per group."""

import re
import unittest
from pathlib import Path


SOURCE = (Path(__file__).resolve().parents[1]
          / "src/main/java/com/balugaq/jeg/api/editor/GroupResorter.java").read_text("utf-8")


def body(name):
    signature = re.search(r"\bvoid\s+" + name + r"\s*\(", SOURCE)
    start = SOURCE.index("{", signature.end())
    depth = 1
    for pos in range(start + 1, len(SOURCE)):
        if SOURCE[pos] == "{":
            depth += 1
        elif SOURCE[pos] == "}":
            depth -= 1
            if depth == 0:
                return SOURCE[start + 1:pos]
    raise ValueError(name)


class GroupTierSaves(unittest.TestCase):
    def test_bulk_load_flushes_once_outside_the_loop(self):
        load = body("loadInternal")
        self.assertEqual(load.count("saveCfg()"), 1)
        before_save = load[:load.index("saveCfg()")]
        self.assertIn("stageTier(", before_save)
        self.assertEqual(before_save.count("{") - before_save.count("}"), 1,
                         "Only the scheduled task should be open at save time")
        for method in ("loadInternal", "stageTier", "setNameCfg", "setCustomNameCfg"):
            self.assertNotRegex(body(method), r"\b(?:setTier|setTierCfg|save)\s*\(")
            if method != "loadInternal":
                self.assertNotIn("saveCfg()", body(method))

    def test_standalone_edits_still_flush_immediately(self):
        for method in ("setTier", "setTierCfg"):
            self.assertEqual(body(method).count("saveCfg()"), 1)


if __name__ == "__main__":
    unittest.main()
