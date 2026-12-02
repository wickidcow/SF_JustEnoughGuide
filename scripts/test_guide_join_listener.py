#!/usr/bin/env python3
"""Positive and negative controls for the first-join source ownership guard."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

import verify_guide_join_listener as subject


class GuideOwnershipTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.manager = (subject.ROOT / subject.MANAGER).read_text(encoding="utf-8")
        cls.guide = (subject.ROOT / subject.GUIDE).read_text(encoding="utf-8")

    def check(self, manager=None, guide=None):
        subject.verify_sources(self.manager if manager is None else manager,
                               self.guide if guide is None else guide)

    def test_maintained_sources_keep_core_as_the_only_join_owner(self):
        self.check()

    def test_whitespace_and_explanatory_comments_do_not_change_ownership(self):
        manager = "\n /* harmless spacing */ ".join(subject.java_tokens(self.manager))
        guide = "\n".join(subject.java_tokens(self.guide))
        self.check(manager + "\n// PlayerJoinEvent getHandlerList RegisteredListener", guide)

    def test_string_literals_are_not_misread_as_comments(self):
        manager = self.manager.replace("registerListeners();",
                                       'registerListeners(); String note = "https://example.invalid";')
        self.check(manager)

    def test_original_join_interception_is_rejected(self):
        interception = '''
        for (RegisteredListener original : PlayerJoinEvent.getHandlerList().getRegisteredListeners()) {
            if (original.getListener().getClass().getName().equals(
                    "io.github.thebusybiscuit.slimefun4.implementation.listeners.SlimefunGuideListener")) {
                PlayerJoinEvent.getHandlerList().unregister(original);
                PlayerJoinEvent.getHandlerList().bake();
                break;
            }
        }
        '''
        with self.assertRaisesRegex(ValueError, "foreign event registrations"):
            self.check(self.manager.replace("registerListeners();", "registerListeners();" + interception))

    def test_right_click_interception_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "foreign event registrations"):
            self.check(self.manager.replace("registerListeners();", "registerListeners();\n"
                "io.github.thebusybiscuit.slimefun4.api.events.PlayerRightClickEvent.getHandlerList().unregister(original);"))

    def test_handler_list_access_is_rejected_without_an_event_import(self):
        with self.assertRaisesRegex(ValueError, "foreign event registrations"):
            self.check(self.manager.replace("registerListeners();",
                                           "registerListeners(); eventType.getHandlerList().unregister(original);"))

    def test_renamed_foreign_listener_field_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "registered-listener state"):
            self.check(self.manager.replace("private final Plugin plugin;",
                                           "private final Plugin plugin; private RegisteredListener displaced;"))

    def test_compatibility_accessor_cannot_return_stored_state(self):
        with self.assertRaisesRegex(ValueError, "must not retain or expose"):
            self.check(self.manager.replace("return null;", "return displaced;"))

    def test_public_accessor_remains_available_and_nullable(self):
        for change in (
                self.manager.replace("getSlimefunGuideListener", "getRetiredListener"),
                self.manager.replace("public @Nullable RegisteredListener", "private RegisteredListener")):
            with self.subTest(change=change), self.assertRaises(ValueError):
                self.check(change)

    def test_compatibility_accessor_must_remain_an_instance_method(self):
        with self.assertRaisesRegex(ValueError, "instance compatibility accessor"):
            self.check(self.manager.replace("public @Nullable RegisteredListener",
                                           "public static @Nullable RegisteredListener"))

    def test_compatibility_accessor_must_remain_overridable(self):
        with self.assertRaisesRegex(ValueError, "overridable compatibility accessor"):
            self.check(self.manager.replace("public @Nullable RegisteredListener",
                                           "public final @Nullable RegisteredListener"))

    def test_compatibility_accessor_must_keep_its_no_argument_descriptor(self):
        with self.assertRaisesRegex(ValueError, "no-argument compatibility accessor"):
            self.check(self.manager.replace("getSlimefunGuideListener()", "getSlimefunGuideListener(int ignored)"))

    def test_compatibility_accessor_must_keep_its_exact_return_descriptor(self):
        with self.assertRaisesRegex(ValueError, "exact RegisteredListener return type"):
            self.check(self.manager.replace("RegisteredListener getSlimefunGuideListener",
                                           "java.util.Optional<RegisteredListener> getSlimefunGuideListener"))

    def test_qualified_return_type_preserves_the_same_descriptor(self):
        self.check(self.manager.replace("RegisteredListener getSlimefunGuideListener",
                                       "org.bukkit.plugin.RegisteredListener getSlimefunGuideListener"))

    def test_second_jeg_join_giveaway_is_rejected(self):
        handler = '''
        @EventHandler
        public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {
            if (!event.getPlayer().hasPlayedBefore()) {
                event.getPlayer().getInventory().addItem(SlimefunGuide.getItem(SlimefunGuideMode.SURVIVAL_MODE));
            }
        }
        '''
        with self.assertRaisesRegex(ValueError, "Core owns first-join"):
            self.check(guide=self.guide.rsplit("}", 1)[0] + handler + "}")

    def test_jeg_does_not_take_over_the_core_configuration(self):
        with self.assertRaisesRegex(ValueError, "first-join guide configuration"):
            self.check(guide=self.guide + '\nclass Other { String key = "guide.receive-on-first-join"; }')

    def test_missing_or_malformed_manager_is_rejected(self):
        for manager in ("", self.manager.replace("public void load()", "public void loadOnce()"),
                        self.manager.replace("return null;", "return null; {")):
            with self.subTest(manager=manager), self.assertRaises(ValueError):
                self.check(manager)

    def test_optimized_cli_accepts_good_source_and_rejects_interception(self):
        with tempfile.TemporaryDirectory() as raw:
            root = Path(raw)
            manager_path = root / subject.MANAGER
            guide_path = root / subject.GUIDE
            manager_path.parent.mkdir(parents=True)
            guide_path.parent.mkdir(parents=True)
            guide_path.write_text(self.guide, encoding="utf-8")
            for manager, expected in (
                    (self.manager, 0),
                    (self.manager.replace("registerListeners();",
                         "registerListeners(); PlayerJoinEvent.getHandlerList().unregister(original);"), 1)):
                with self.subTest(expected=expected):
                    manager_path.write_text(manager, encoding="utf-8")
                    result = subprocess.run(
                        [sys.executable, "-O", str(Path(subject.__file__).resolve()), "--root", str(root)],
                        check=False, capture_output=True, text=True, timeout=30)
                    self.assertEqual(expected, result.returncode, result.stdout + result.stderr)
                    self.assertIn("PASS" if expected == 0 else "FAIL", result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
