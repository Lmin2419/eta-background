package io.github.mangi.eta.agent.document

import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.agent.model.AgentFileReferencePolicy
import org.junit.Assert.*
import org.junit.Test

class AttachmentPolicy38Test {
    @Test fun pickerFilesNeedNoShellButFoldersAndArbitraryPathsStillDo() {
        val file = DocumentShelf.allocate("材料.pdf")
        val folder = AgentFileReference("folder", "/storage/emulated/0/folder", AgentFileReferenceKind.Directory)
        val arbitrary = AgentFileReference("raw.log", "/data/local/tmp/raw.log", AgentFileReferenceKind.File)
        assertTrue(AgentFileReferencePolicy.canSend(listOf(file), terminalToolsEnabled = false))
        assertTrue(AgentFileReferencePolicy.canSend(listOf(file, folder), terminalToolsEnabled = true))
        assertFalse(AgentFileReferencePolicy.canSend(listOf(file, folder), terminalToolsEnabled = false))
        assertFalse(AgentFileReferencePolicy.canSend(listOf(arbitrary), terminalToolsEnabled = false))
        assertFalse(AgentFileReferencePolicy.canSend(listOf(file.copy(kind = AgentFileReferenceKind.Directory)), false))
    }
}
