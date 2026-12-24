package io.github.mangi.eta.data.db

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class StartupPathTest {
    private val code = File("src/main/kotlin/io/github/mangi/eta/EtaApp.kt").readText()

    @Test fun startupOrderAndBoundaries() {
        val onCreate = code.substringAfter("override fun onCreate()").substringBefore("StartupTrace.applicationCreated()")
        val steps = listOf("guard","safety","prefs","terminal","root","settings","repositories","xposed")
        assertEquals(steps, Regex("StartupTrace[.]step[(]\"([a-z]+)\"").findAll(onCreate).map { it.groupValues[1] }.toList())
        assertTrue(onCreate.indexOf("fatalHandler") in 1 until onCreate.indexOf("StartupGuard.begin"))
        assertTrue(onCreate.contains("if (!safeMode) startBackgroundRecovery()"))
        val recovery = code.substringAfter("internal fun startBackgroundRecovery()")
        assertTrue(recovery.indexOf("RootAccess.awaitOrRetryIfPreviouslyGranted") in 1 until recovery.indexOf("TerminalRuntime.backgroundJobs"))
        for (token in listOf("EtaDatabase.get(", "readBytes(", "readText(", "ProcessBuilder(", ".exec(", "runBlocking")) {
            assertFalse("direct startup call $token", onCreate.contains(token))
        }
    }
}
