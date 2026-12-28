#!/usr/bin/env python3
"""Unit tests for test-suite/check-dump.py."""
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

CHECKER = Path(__file__).with_name("check-dump.py")


class CheckDumpTest(unittest.TestCase):
    def _run(self, xml_text: str, *extra: str) -> subprocess.CompletedProcess:
        with tempfile.NamedTemporaryFile("w", suffix=".xml", delete=False) as tf:
            tf.write(xml_text)
            path = Path(tf.name)
        try:
            return subprocess.run(
                [sys.executable, str(CHECKER), *extra, str(path), *self._dims],
                text=True,
                capture_output=True,
            )
        finally:
            path.unlink(missing_ok=True)

    def test_expect_landscape_fails_when_width_not_greater_than_height(self):
        self._dims = ("1080", "2424", "420")
        xml = '<hierarchy rotation="1"></hierarchy>'
        r = self._run(xml, "--expect-landscape")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("NOT_LANDSCAPE", r.stdout)

    def test_expect_landscape_fails_when_hierarchy_rotation_is_upright(self):
        self._dims = ("2424", "1080", "420")
        xml = '<hierarchy rotation="0"></hierarchy>'
        r = self._run(xml, "--expect-landscape")
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("NOT_LANDSCAPE", r.stdout)

    def test_expect_landscape_passes_when_real_landscape(self):
        self._dims = ("2424", "1080", "420")
        xml = (
            '<hierarchy rotation="1">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'content-desc="Settings" bounds="[2200,48][2344,192]"/>'
            '</hierarchy>'
        )
        r = self._run(xml, "--expect-landscape")
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)

    def test_scrollable_offscreen_child_does_not_overlap_fixed_button(self):
        self._dims = ("1080", "2400", "420")
        xml = (
            '<hierarchy rotation="0">'
            '<node package="com.ks.jaiplayer.dev" scrollable="true" bounds="[100,200][980,1800]">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'bounds="[120,1850][960,1990]"/>'
            '</node>'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="Close" bounds="[800,1840][960,1984]"/>'
            '</hierarchy>'
        )
        r = self._run(xml)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)

    def test_real_overlap_fails(self):
        self._dims = ("1080", "2400", "420")
        xml = (
            '<hierarchy rotation="0">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="A" bounds="[100,100][500,300]"/>'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="B" bounds="[300,100][700,300]"/>'
            '</hierarchy>'
        )
        r = self._run(xml)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("OVERLAP", r.stdout)

    def test_small_touch_target_fails(self):
        self._dims = ("1080", "2400", "420")
        xml = (
            '<hierarchy rotation="0">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="Tiny" bounds="[100,100][180,180]"/>'
            '</hierarchy>'
        )
        r = self._run(xml)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("SMALL_TARGET", r.stdout)

    def test_vertical_edge_clip_inside_scrollable_is_allowed(self):
        self._dims = ("1080", "2400", "420")
        xml = (
            '<hierarchy rotation="0">'
            '<node package="com.ks.jaiplayer.dev" scrollable="true" bounds="[80,200][1000,1200]">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="Row" bounds="[100,1100][980,1300]"/>'
            '</node>'
            '</hierarchy>'
        )
        r = self._run(xml)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)

    def test_horizontal_clip_inside_scrollable_fails(self):
        self._dims = ("1080", "2400", "420")
        xml = (
            '<hierarchy rotation="0">'
            '<node package="com.ks.jaiplayer.dev" scrollable="true" bounds="[80,200][1000,1200]">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="Wide" bounds="[100,400][1060,550]"/>'
            '</node>'
            '</hierarchy>'
        )
        r = self._run(xml)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("CLIPPED", r.stdout)

    def test_clip_outside_non_scrollable_fails(self):
        self._dims = ("1080", "2400", "420")
        xml = (
            '<hierarchy rotation="0">'
            '<node package="com.ks.jaiplayer.dev" scrollable="false" bounds="[0,0][1080,2400]">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="Off" bounds="[100,2320][980,2480]"/>'
            '</node>'
            '</hierarchy>'
        )
        r = self._run(xml)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("CLIPPED", r.stdout)

    def test_vertically_clamped_row_in_scrollable_does_not_fail_small_target(self):
        self._dims = ("1080", "2400", "420")
        xml = (
            '<hierarchy rotation="0">'
            '<node package="com.ks.jaiplayer.dev" scrollable="true" bounds="[80,200][1000,1200]">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="BottomCutRow" bounds="[100,1150][980,1200]"/>'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="TopCutRow" bounds="[100,200][980,240]"/>'
            '</node>'
            '</hierarchy>'
        )
        r = self._run(xml)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)

    def test_unclipped_small_row_inside_scrollable_still_fails(self):
        self._dims = ("1080", "2400", "420")
        xml = (
            '<hierarchy rotation="0">'
            '<node package="com.ks.jaiplayer.dev" scrollable="true" bounds="[80,200][1000,1200]">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="MiddleTiny" bounds="[100,600][980,660]"/>'
            '</node>'
            '</hierarchy>'
        )
        r = self._run(xml)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("SMALL_TARGET", r.stdout)

    def test_edge_clipped_narrow_row_inside_scrollable_still_fails(self):
        self._dims = ("1080", "2400", "420")
        xml = (
            '<hierarchy rotation="0">'
            '<node package="com.ks.jaiplayer.dev" scrollable="true" bounds="[80,200][1000,1200]">'
            '<node package="com.ks.jaiplayer.dev" clickable="true" enabled="true" '
            'text="NarrowCut" bounds="[100,1150][180,1200]"/>'
            '</node>'
            '</hierarchy>'
        )
        r = self._run(xml)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn("SMALL_TARGET", r.stdout)


if __name__ == "__main__":
    unittest.main()
