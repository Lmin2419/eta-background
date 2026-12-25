package io.github.mangi.eta.ui.artifact

import org.junit.Test
import org.junit.Assert.*

class Artifact38Test {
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
