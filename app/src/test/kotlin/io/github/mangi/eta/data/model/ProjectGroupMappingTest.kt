package io.github.mangi.eta.data.model

import io.github.mangi.eta.data.db.ConversationGroupEntity
import io.github.mangi.eta.data.repository.ProjectRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** 28.13：分组即项目，分组行和项目之间来回换不能丢东西，也不能把排序、折叠弄乱。 */
class ProjectGroupMappingTest {
    private val group = ConversationGroupEntity(id = "g1", name = "移动端", sortOrder = 3, collapsed = true, createdAt = 10L)

    @Test
    fun plainGroupReadsAsProjectWithoutFolder() {
        val project = group.toProject()
        assertEquals(ProjectWorkingDirKind.NONE, project.workingDirKind)
        assertNull(project.workingDirPath)
        assertNull(project.displayWorkingDirLabel())
        assertEquals("", project.instructions)
    }

    @Test
    fun kindWithoutPathFallsBackToNone() {
        val project = group.copy(workingDirKind = "linux", workingDirPath = "  ").toProject()
        assertEquals(ProjectWorkingDirKind.NONE, project.workingDirKind)
        assertNull(project.workingDirPath)
    }

    @Test
    fun withProjectKeepsOrderAndCollapseAndWritesFields() {
        val edited = group.withProject(
            Project("g1", "App", instructions = "用 Kotlin", workingDirKind = ProjectWorkingDirKind.LINUX, workingDirPath = "/workspace/app"),
            now = 99L,
        )
        assertEquals(3, edited.sortOrder)
        assertEquals(true, edited.collapsed)
        assertEquals(10L, edited.createdAt)
        assertEquals("App", edited.name)
        assertEquals("用 Kotlin", edited.instructions)
        assertEquals("linux", edited.workingDirKind)
        assertEquals("/workspace/app", edited.workingDirPath)
        assertEquals(99L, edited.updatedAt)
        assertEquals("/workspace/app", edited.toProject().displayWorkingDirLabel())
    }

    @Test
    fun clearingFolderStoresNone() {
        val bound = group.copy(workingDirKind = "android", workingDirPath = "/storage/emulated/0/app")
        val cleared = bound.withProject(bound.toProject().copy(workingDirKind = ProjectWorkingDirKind.NONE), now = 1L)
        assertEquals("none", cleared.workingDirKind)
        assertNull(cleared.workingDirPath)
    }

    @Test
    fun normalizedValidatesPathsByKind() {
        val linux = ProjectRepository.normalized(Project("p", "  名字  ", workingDirKind = ProjectWorkingDirKind.LINUX, workingDirPath = "/workspace/a/../b/"))
        assertEquals("名字", linux.name)
        assertEquals("/workspace/b", linux.workingDirPath)
        val error = assertThrows(IllegalArgumentException::class.java) {
            ProjectRepository.normalized(Project("p", "x", workingDirKind = ProjectWorkingDirKind.LINUX, workingDirPath = "relative/dir"))
        }
        assertEquals("invalid_linux_path", error.message)
        val android = assertThrows(IllegalArgumentException::class.java) {
            ProjectRepository.normalized(Project("p", "x", workingDirKind = ProjectWorkingDirKind.ANDROID, workingDirPath = "sdcard/app"))
        }
        assertEquals("invalid_android_path", android.message)
    }

    @Test
    fun legacyWorkspaceProjectsMapToLinuxPaths() {
        assertEquals("/workspace/app", ProjectRepository.linuxPathOf(Project("p", "x", workingDirKind = ProjectWorkingDirKind.WORKSPACE, workingDirPath = "app")))
        assertEquals("/workspace", ProjectRepository.linuxPathOf(Project("p", "x", workingDirKind = ProjectWorkingDirKind.WORKSPACE, workingDirPath = ".")))
        assertNull(ProjectRepository.linuxPathOf(Project("p", "x", workingDirKind = ProjectWorkingDirKind.ANDROID, workingDirPath = "/storage/emulated/0")))
    }
}
