package io.github.mangi.eta.ui.artifact

import org.junit.Test
import org.junit.Assert.*

class Artifact38Test {
    @Test fun tickScaleEnclosesSignedValuesAndNeverCollapses() {
        for (values in listOf(listOf(-52.0, 13.0), listOf(0.0), listOf(-0.1), listOf(1e15, 0.4))) {
            val ticks = chartTicks(values.map { Mark("value", it) })
            assertTrue(ticks.first() <= values.min() && ticks.last() >= values.max())
            assertTrue(ticks.zipWithNext().all { it.first < it.second })
            assertTrue(0.0 in ticks)
        }
    }

    @Test fun exportHasExplicitFileType() {
        fun kind(type: ArtifactType, body: String = "") = Artifact(type, body, "", true).exportKind()
        assertEquals("image/png", kind(ArtifactType.CHART).mime)
        assertEquals("html", kind(ArtifactType.HTML).extension)
        assertEquals("svg", kind(ArtifactType.SVG).extension)
        assertEquals("csv", kind(ArtifactType.CSV, "a,b").extension)
        assertEquals("tsv", kind(ArtifactType.CSV, "a\tb").extension)
    }

    @Test fun mergeOnlyConsecutiveExplicitRevisionsOfOneFile() {
        val a = io.github.mangi.eta.ui.model.AgentMessageUi("a", "```html\n<html>one</html>\n```")
        val b = a.copy(id = "b", content = a.content.replace("one", "two"))
        val edit = io.github.mangi.eta.ui.model.UserMessageUi("edit", "颜色淡一点")
        val groups = ArtifactHistory.groups(listOf(a, edit, b))
        assertEquals(2, groups.getValue("b").items.size)
        assertTrue(groups.getValue("a").superseded)
        assertTrue(ArtifactHistory.groups(listOf(a, edit.copy(content = "新文件"), b)).isEmpty())
        assertTrue(ArtifactHistory.groups(listOf(a, edit, b.copy(isStreaming = true))).isEmpty())
        assertTrue(ArtifactHistory.groups(listOf(a, edit, b.copy(content = b.content + b.content))).isEmpty())
    }

    @Test fun onlyTheExactLocalDocumentIsReleasedOnce() {
        val encoded = java.util.Base64.getEncoder().encodeToString(CardPolicy.page("<p>周报</p>").toByteArray())
        val main = "data:text/html;base64,$encoded"
        val policy = LocalCardDocument(encoded)
        assertFalse(policy.consumeInitial(main, false, "GET", false))
        assertFalse(policy.consumeInitial(main, true, "POST", false))
        assertFalse(policy.consumeInitial(main, true, "GET", true))
        assertFalse(policy.consumeInitial("https://example.org/", true, "GET", false))
        assertFalse(policy.consumeInitial(main + "A", true, "GET", false))
        assertTrue(policy.consumeInitial(main, true, "GET", false))
        assertFalse(policy.consumeInitial(main, true, "GET", false))
    }

    @Test fun rejectsNonWebAndAutomaticNavigation() {
        val valid = "https://example.org/item"
        assertTrue(CardPolicy.external(valid, true))
        assertFalse(CardPolicy.external(valid, false))
        for (scheme in listOf("data", "file", "intent", "javascript", "blob", "ftp", "about", "mailto",
            "tel", "content", "market", "geo", "sms", "wss", "ws", "android.resource", "local", "chrome")) {
            assertFalse(CardPolicy.external("$scheme://example.org/", true))
        }
        assertFalse(CardPolicy.external("https://a@b.invalid/", true))
        assertFalse(CardPolicy.external("https:///missing", true))
        assertTrue(CardPolicy.page("<html/>").contains("connect-src 'none'"))
    }
    @Test fun tildeFencesGroupRevisionsLikeTheMarkdownReader() {
        val a = io.github.mangi.eta.ui.model.AgentMessageUi("a", "~~~html\n<html>one</html>\n~~~")
        val b = a.copy(id = "b", content = a.content.replace("one", "two"))
        val edit = io.github.mangi.eta.ui.model.UserMessageUi("edit", "颜色淡一点")
        assertEquals(2, ArtifactHistory.groups(listOf(a, edit, b)).getValue("b").items.size)
    }

    @Test fun intervalLabelsRemainChartData() {
        val source = """{"kind":"bar","data":[["[0,5)",1],["[5,10)",3],["[10,15)",2],["[15,20)",1]]}"""
        val chart = requireNotNull(Chart.parse(source, "other"))
        assertEquals("[15,20)", chart.points.last().label)
    }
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
