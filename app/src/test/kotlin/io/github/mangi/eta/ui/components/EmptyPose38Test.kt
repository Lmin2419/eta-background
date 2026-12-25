package io.github.mangi.eta.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class EmptyPose38Test {
    @Test fun searchWorkFilesAndConnectionsHaveDifferentFootprints() {
        val samples = listOf(EtaSymbols.SearchOff, EtaSymbols.TaskAlt, EtaSymbols.FolderOpen, EtaSymbols.Hub, null)
        assertEquals(EmptyPose.entries, samples.map(::emptyPose))
        assertEquals(emptyPose(EtaSymbols.Search), emptyPose(EtaSymbols.SearchOff))
        assertEquals(emptyPose(EtaSymbols.Computer), emptyPose(EtaSymbols.Terminal))
    }
}
