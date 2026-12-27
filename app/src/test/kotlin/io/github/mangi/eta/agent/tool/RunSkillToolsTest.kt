package io.github.mangi.eta.agent.tool

import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class RunSkillToolsTest {
    @Test fun aRunWithoutRepositoriesKeepsDistinctReadAndInstallFailures() {
        val tools = RunSkillTools(closed = AtomicBoolean(false), errorResult = { code, _ -> code })
        val args = JSONObject()
        assertEquals("SKILLS_UNAVAILABLE", tools.skillsList(args))
        assertEquals("SKILLS_UNAVAILABLE", tools.skillsRead(args))
        assertEquals("SKILL_INSTALLER_UNAVAILABLE", tools.skillsListCurated())
        tools.close()
    }
}
