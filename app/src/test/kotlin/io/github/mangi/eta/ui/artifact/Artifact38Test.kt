package io.github.mangi.eta.ui.artifact

import org.junit.Test
import org.junit.Assert.*

class Artifact38Test {
    @Test fun chartsRejectMalformedDataAndKeepTheTail() {
        val marks = (1..8).joinToString(",") { "[\"n$it\",$it]" }
        val source = """{"kind":"share","data":[$marks]}"""
        val chart = requireNotNull(Chart.parse(source, "other"))
        assertEquals(Mark("other", 21.0), chart.points.last())
        assertNull(Chart.parse(source.replace("share", "number"), "other"))
        assertNull(Chart.parse(source.replace("share", "invalid"), "other"))
        assertNull(Chart.parse("""{"kind":"share","data":[["n",-1]]}""", ""))
        assertNull(Chart.parse("[".repeat(5000), ""))
    }
    @Test fun partialIsNeverReadyAndExamplesRemainSource() {
        assertFalse(Artifact.read("html", "<html>", true)!!.complete)
        assertNull(Artifact.read("html", "<button>example</button>", false))
        assertNull(Artifact.read("svg", "<svg-other></svg>", false))
        assertNull(Artifact.read("kotlin", "<html></html>", false))
        assertNull(Artifact.read("html", "a".repeat(320001), false))
        assertEquals("Demo", Artifact.read("html", "<!doctype html><html><title>Demo</title></html>", false)?.title)
        assertEquals(ArtifactType.CSV, Artifact.read("csv", "x,y\n".repeat(9), false)?.type)
    }
}
