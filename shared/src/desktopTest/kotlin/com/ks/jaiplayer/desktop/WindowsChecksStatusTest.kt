package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.text
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

/**
 * JP-030: the Windows checks script (scripts/windows/jp-checks.ps1) must end its status file with a run-bound final line,
 * {"runId":"...","result":"PASS|FAIL"}, written through <path>.tmp and moved into place, even when a check throws. The script runs on
 * Windows only, so here the wiring is checked.
 */
class WindowsChecksStatusTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "scripts/windows/jp-checks.ps1").exists() }

    // issue: JP-030
    @Test
    fun theChecksScriptWritesARunBoundFinalStatusLineThroughATmpFileEvenWhenItCrashes() {
        val script = File(root, "scripts/windows/jp-checks.ps1").text()
        assertContains(script, "[string]\$RunId = 'manual'")
        assertContains(script, "runId = \$RunId; result = \$result")
        assertContains(script, "'FAIL'")
        assertContains(script, "\$tmp = \"\$StatusFile.tmp\"")
        assertContains(script, "Move-Item -LiteralPath \$tmp -Destination \$StatusFile -Force")
        assertContains(script, "finally { Write-Status }")
        // The status line is the last thing written: the move comes after the lines are written, and nothing follows the finally but the exit.
        assertTrue(script.indexOf("WriteAllLines") < script.indexOf("Move-Item"))
        assertTrue(script.trimEnd().lines().takeLast(2).first().startsWith("finally { Write-Status }"))
    }
}
