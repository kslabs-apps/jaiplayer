package com.ks.jaiplayer.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

class StateReportTest {
    @Test fun aProductionBuildNeverReportsAndADevBuildNeedsTheVariable() {
        assertNull(StateReport.target(false) { "x.json" })
        assertNull(StateReport.target(true) { null })
        assertNull(StateReport.target(true) { " " })
        assertEquals(File("x.json"), StateReport.target(true) { "x.json" })
    }

    @Test fun theReportIsOneJsonLineWithEscapes() {
        val json = StateReport.json("Home", "NotFound", "a \"b\" \\ c", null, false, 900, 675)
        assertEquals(
            "{\"screen\":\"Home\",\"openProblem\":\"NotFound\",\"openProblemName\":\"a \\\"b\\\" \\\\ c\",\"title\":null,\"settingsOpen\":false,\"widthPx\":900,\"heightPx\":675}",
            json,
        )
        val file = File.createTempFile("state", ".json")
        StateReport.write(file, json)
        assertEquals(json, file.readText())
        file.delete()
    }

    // issue: JP-032
    @Test fun theReportNamesTheFileOnlyNeverItsFolderHostOrQuery() {
        assertEquals("jp-clip.avi", StateReport.mediaName("file:///C:/Users/x/AppData/Local/Temp/jp-checks/jp-clip.avi"))
        assertEquals("My film (2).mkv", StateReport.mediaName("file:///Users/x/Films/My%20film%20(2).mkv"))
        assertEquals("master.m3u8", StateReport.mediaName("https://user:secret@example.com/v/master.m3u8?token=abc#t=1"))
        assertEquals("a+b.mp4", StateReport.mediaName("http://host/a+b.mp4"))
    }

    // issue: JP-031
    @Test fun theReportNamesTheShownLanguageForTheWindowsLanguageCheck() {
        val json = StateReport.json("Home", null, "", null, false, 800, 600, version = "1.16.3-dev+abc1234", language = "hi")
        assertTrue(json.endsWith(",\"version\":\"1.16.3-dev+abc1234\",\"language\":\"hi\"}"), json)
        assertFalse("language" in StateReport.json("Home", null, "", null, false, 800, 600), "older checks see the same report")
    }
}
