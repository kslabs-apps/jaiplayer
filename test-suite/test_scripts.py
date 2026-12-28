#!/usr/bin/env python3
"""Automated tests for scripts/mac/build-app.sh, test-suite/responsive-matrix.sh, and test-suite/real-media-check.sh."""
import os
import shutil
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BUILD_APP = ROOT / "scripts" / "mac" / "build-app.sh"
MATRIX_SH = ROOT / "test-suite" / "responsive-matrix.sh"
REAL_MEDIA_SH = ROOT / "test-suite" / "real-media-check.sh"


def _make_exec(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)
    path.chmod(path.stat().st_mode | stat.S_IEXEC)


class ScriptsTest(unittest.TestCase):
    def test_build_app_deletes_stale_runtime_and_passes_temurin_flags(self):
        tmp = Path(tempfile.mkdtemp(prefix="jai-build-app-"))
        try:
            # Copy wrapper into a fake repo layout with fake gradlew and fake Temurin 17 JDK
            wrapper = tmp / "scripts" / "mac" / "build-app.sh"
            wrapper.parent.mkdir(parents=True)
            shutil.copy2(BUILD_APP, wrapper)
            log_file = tmp / "gradle.args"
            _make_exec(tmp / "gradlew", f'#!/bin/sh\nprintf "%s\\n" "$@" > "{log_file}"\nprintf "JAVA_HOME=%s\\nKS_BUILD_JAVA_HOME=%s\\n" "$JAVA_HOME" "$KS_BUILD_JAVA_HOME" >> "{log_file}"\n')

            fake_jdk = tmp / "temurin-17"
            _make_exec(fake_jdk / "bin" / "java", '#!/bin/sh\necho \'openjdk version "17.0.14"\' >&2\necho \'OpenJDK Runtime Environment Temurin-17.0.14+7\' >&2\n')
            (fake_jdk / "lib").mkdir(parents=True, exist_ok=True)

            stale1 = tmp / "desktop" / "mac" / "build" / "compose" / "tmp" / "main" / "runtime"
            stale2 = tmp / "desktop" / "mac" / "build" / "compose" / "tmp" / "main-release" / "runtime"
            stale1.mkdir(parents=True)
            stale2.mkdir(parents=True)
            (stale1 / "marker").write_text("old")
            (stale2 / "marker").write_text("old")

            env = os.environ.copy()
            env["KS_TEMURIN_17_HOME"] = str(fake_jdk)
            r = subprocess.run(["sh", str(wrapper), ":desktop:mac:appCdsRelease", "1.19.0", "prod"], cwd=tmp, env=env, text=True, capture_output=True)
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            self.assertFalse(stale1.exists(), "main/runtime should be deleted before gradle runs")
            self.assertFalse(stale2.exists(), "main-release/runtime should be deleted before gradle runs")
            args = log_file.read_text()
            self.assertIn("-Porg.gradle.java.installations.auto-detect=false", args)
            self.assertIn("-Porg.gradle.java.installations.fromEnv=KS_BUILD_JAVA_HOME", args)
            self.assertIn(f"-Porg.gradle.java.installations.paths={fake_jdk}", args)
            self.assertIn(f"JAVA_HOME={fake_jdk}", args)
            self.assertIn(f"KS_BUILD_JAVA_HOME={fake_jdk}", args)
        finally:
            shutil.rmtree(tmp, ignore_errors=True)

    def test_build_app_refuses_missing_jdk(self):
        tmp = Path(tempfile.mkdtemp(prefix="jai-missing-jdk-"))
        try:
            env = os.environ.copy()
            env["HOME"] = str(tmp)
            env.pop("KS_TEMURIN_17_HOME", None)
            r = subprocess.run(["sh", str(BUILD_APP), ":desktop:mac:appCds", "1.19.0", "dev"], cwd=ROOT, env=env, text=True, capture_output=True)
            if "/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home" not in r.stderr:
                # Only assert refusal if system Temurin 17 isn't installed globally
                if not Path("/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home/bin/java").exists():
                    self.assertNotEqual(r.returncode, 0)
                    self.assertIn("Temurin 17 JDK not found", r.stderr)
        finally:
            shutil.rmtree(tmp, ignore_errors=True)

    def test_build_app_refuses_non_temurin_jdk(self):
        tmp = Path(tempfile.mkdtemp(prefix="jai-hb-jdk-"))
        try:
            fake_jdk = tmp / "homebrew-jdk"
            _make_exec(fake_jdk / "bin" / "java", '#!/bin/sh\necho \'openjdk version "17.0.14"\' >&2\necho \'OpenJDK Runtime Environment Homebrew\' >&2\n')
            env = os.environ.copy()
            env["KS_TEMURIN_17_HOME"] = str(fake_jdk)
            r = subprocess.run(["sh", str(BUILD_APP), ":desktop:mac:appCds", "1.19.0", "dev"], cwd=ROOT, env=env, text=True, capture_output=True)
            self.assertNotEqual(r.returncode, 0)
            self.assertIn("non-Temurin", r.stderr)
        finally:
            shutil.rmtree(tmp, ignore_errors=True)

    def test_responsive_matrix_bash32_empty_array_and_launch_guards(self):
        text = MATRIX_SH.read_text()
        self.assertIn('${extra[@]+"${extra[@]}"}', text)
        self.assertIn("local rc=$?", text)
        self.assertIn('exit "$rc"', text)
        self.assertIn("expected_checks=", text)
        self.assertIn("am start -W -n", text)
        self.assertNotIn("monkey -p", text)
        # Execute empty-array expansion under /bin/bash -euo pipefail (macOS bash 3.2!)
        r = subprocess.run(["/bin/bash", "-euo", "pipefail", "-c", 'extra=(); printf "%s" ${extra[@]+"${extra[@]}"} "ok"'], text=True, capture_output=True)
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertEqual(r.stdout, "ok")

    def test_real_media_pick_first_pipefail_and_song_video_exts(self):
        text = REAL_MEDIA_SH.read_text()
        self.assertIn("-print -quit", text)
        self.assertNotIn("| head -1", text)
        self.assertIn("wav mkv mp4", text)
        tmp = Path(tempfile.mkdtemp(prefix="jai-pick-first-"))
        try:
            for i in range(5):
                (tmp / f"song{i}.mp4").write_text("")
            r = subprocess.run(
                ["bash", "-euo", "pipefail", "-c", f'find "{tmp}" -maxdepth 3 -type f \\( -iname "*.mp4" -o -iname "*.mkv" \\) -print -quit 2>/dev/null || true'],
                text=True, capture_output=True,
            )
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertTrue(r.stdout.strip().endswith(".mp4"))
        finally:
            shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    unittest.main()
