package com.bringyour.network.ui.bot.intent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderCoverageTest {
    private val path = "/member/work"
    private val registrations = """["$path"]"""
    private val empty = """{"path":"$path","state":"ready","files":0,"repositories":0}"""

    private fun read(row: String) = RegisteredFolders.load({ registrations }, { "[$row]" })

    @Test
    fun noWatcherAndFirstScanDifferFromAnIndexedEmptyDirectory() {
        val unavailable = read("""{"path":"$path","state":"unavailable"}""")
        assertEquals(FolderCoverage.Unavailable, unavailable.coverage[path])
        val working = read("""{"path":"$path","state":"indexing"}""")
        assertEquals(FolderCoverage.Indexing, working.coverage[path])
        assertEquals(FolderCoverage.Ready(0, 0, null), read(empty).coverage[path])
        assertFalse(unavailable.toString().contains(path))
        val failure = RegisteredFolders.load({ registrations }, { error("lost watcher") })
        assertEquals(listOf(path), failure.paths)
        assertTrue(failure.coverage.isEmpty())
    }

    @Test
    fun bindsEachCountAndWarningToItsOriginalFolder() {
        val another = "/member/reports"
        val result = RegisteredFolders.load({ """["$path","$another"]""" }) {
            """[
                {"path":"$another","state":"ready","files":8,"repositories":1,"warning":"periodic"},
                {"path":"$path","state":"ready","files":4000000000,"repositories":2,"warning":"cache"}
            ]"""
        }
        assertEquals(FolderCoverage.Ready(8, 1, FolderCoverage.Warning.Periodic), result.coverage[another])
        assertEquals(FolderCoverage.Ready(4000000000, 2, FolderCoverage.Warning.Cache), result.coverage[path])
    }

    @Test
    fun missingOrConflictingRegistrationAndUncertainEvidenceHideCounts() {
        for (row in listOf(
            "",
            "$empty,$empty",
            empty.replace(path, "/other/work"),
            """{"path":"$path","state":"ready","files":1}""",
            empty.replace("ready", "indexing"),
            empty.replace("ready", "unavailable"),
            empty.replace("ready", "unknown"),
            empty.replace("}", ""","warning":"host message"}"""),
            empty.replace("}", ""","more":5}"""),
            empty.replace(":0", ":-1"),
            empty.replace(":0", ":\"1\""),
            empty.replace(":0", ":0.5"),
            empty.replace(":0", ":9223372036854775808"),
        )) {
            assertTrue(read(row).coverage.isEmpty())
        }
        val sameSize = RegisteredFolders.load({ """["$path","/second"]""" }, { "[$empty,$empty]" })
        assertTrue(sameSize.coverage.isEmpty())
    }

    @Test
    fun aChangedAccountOrRegistrationSuppressesTheWholePage() {
        var stale = false
        assertTrue(runCatching {
            RegisteredFolders.load({
                check(!stale)
                registrations
            }) {
                stale = true
                "[$empty]"
            }
        }.isFailure)
        var registered = registrations
        assertTrue(runCatching {
            RegisteredFolders.load({ registered }) {
                registered = "[]"
                "[$empty]"
            }
        }.isFailure)
        for (bad in listOf("/member/../work", "/member//work", "/member/.", "/", "file:///member")) {
            assertTrue(runCatching { OpenWorkPreferences.readFolders("""["$bad"]""") }.isFailure)
        }
        var attempted = false
        val noFolders = RegisteredFolders.load({ "[]" }) {
            attempted = true
            "[$empty]"
        }
        assertTrue(noFolders.paths.isEmpty())
        assertFalse(attempted)
    }
}
