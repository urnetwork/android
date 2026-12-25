package com.bringyour.network.widgets

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Home Screen widgets show the newest location, also when it changes while
 * the app is starting. The writer's attach asked the device for its location
 * and added the listener afterwards, so a change in between was told to
 * nobody, and the widgets kept the old location until the next change. The
 * same went for the connect switch, the provide switch and the provide mode.
 *
 * The writer needs an Android handler and the sdk's device, which these JVM
 * tests do not have, so this reads the order of attach from the source and
 * goes through it with a stand-in device whose value changes while it answers.
 */
class WidgetNewestStateWiringTest {
    companion object {
        private const val WRITER = "src/main/java/com/bringyour/network/widgets/WidgetSnapshotWriter.kt"

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start higher up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        /** The writer's attach without comments, each whitespace run one space. */
        private fun attachCode(): String {
            val code = moduleFile(WRITER).readLines()
                .filterNot { it.trimStart().startsWith("//") }
                .joinToString(" ")
                .replace(Regex("""\s+"""), " ")
            val from = code.indexOf("private fun attach(device: DeviceLocal?) {")
            assertTrue("no attach", 0 <= from)
            val to = code.indexOf("private fun dashboardStatusChanged() {", from)
            assertTrue("no dashboardStatusChanged after attach", 0 <= to)
            return code.substring(from, to)
        }

        /** Where [part] is in [code], which has it once. */
        private fun indexOfOnly(code: String, part: String): Int {
            val at = code.indexOf(part)
            assertTrue("attach has no `$part`", 0 <= at)
            assertEquals("attach has `$part` more than once", at, code.lastIndexOf(part))
            return at
        }
    }

    /**
     * A device whose value changes while it is asked: it reports the new value
     * to its listener, if it has one yet, and then answers the old one.
     */
    private class ChangingDevice {
        private var report: ((String) -> Unit)? = null

        fun listen(report: (String) -> Unit) {
            this.report = report
        }

        fun ask(): String {
            report?.invoke("new")
            return "old"
        }
    }

    /**
     * What the widget shows once attach and the reports posted behind it on
     * the writer's thread ran, with the question and the listener in the order
     * attach has them.
     */
    private fun shownAfterAttach(askAt: Int, listenAt: Int): String {
        val device = ChangingDevice()
        val posted = ArrayDeque<() -> Unit>()
        var shown = ""
        val ask = { shown = device.ask() }
        val listen = { device.listen { value -> posted.addLast { shown = value } } }
        for (step in if (askAt < listenAt) listOf(ask, listen) else listOf(listen, ask)) step()
        while (posted.isNotEmpty()) posted.removeFirst()()
        return shown
    }

    @Test
    fun theWidgetShowsAChangeThatCameWhileItStarted() {
        val attach = attachCode()
        for ((ask, listen) in listOf(
            "location = locationSnapshot(device.connectLocation)" to
                "device.addConnectLocationChangeListener { connectLocation -> handler.post {",
            "connectEnabled = device.connectEnabled" to
                "device.addConnectChangeListener { enabled -> handler.post {",
            "providing = device.provideEnabled" to
                "device.addProvideChangeListener { provideEnabled -> handler.post {",
            "provideMode = device.provideControlMode ?: \"\"" to
                "device.addProvideControlModeChangeListener { mode -> handler.post {",
        )) {
            assertEquals(
                "after a change that came while it was starting, asked with `$ask`",
                "new",
                shownAfterAttach(indexOfOnly(attach, ask), indexOfOnly(attach, listen)),
            )
        }
    }

    /**
     * The traffic counters go the other way round: a report lower than the
     * count before it reads as a counter that started over and is added whole,
     * so the first count comes before any report.
     */
    @Test
    fun theCountersAreAskedBeforeTheirReports() {
        val attach = attachCode()
        for ((ask, listen) in listOf(
            "device.packetStats?.let {" to "device.addPacketStatsChangeListener {",
            "device.providerPacketStats?.let {" to "device.addProviderPacketStatsChangeListener {",
        )) {
            assertTrue(
                "`$ask` comes after `$listen`: an older report would follow the answer and be counted again",
                indexOfOnly(attach, ask) < indexOfOnly(attach, listen),
            )
        }
    }
}
