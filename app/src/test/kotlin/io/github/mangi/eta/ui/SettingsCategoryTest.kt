package io.github.mangi.eta.ui

import io.github.mangi.eta.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 设置分类表（32 号方案第 2 节）：每一行只在一个地方，首页列全所有分类，没登记的行不会丢。 */
class SettingsCategoryTest {
    @Test fun everyRowBelongsToExactlyOneSection() {
        val rows = SettingsCategory.entries.flatMap { c -> c.sections.flatMap { it.rows.toList() } }
        assertEquals(rows.groupingBy { it }.eachCount().filterValues { it > 1 }.keys, emptySet<Int>())
    }

    @Test fun homeListsEveryCategoryOnce() {
        assertEquals(SettingsCategory.entries, SettingsCategory.homeCards.flatten())
        SettingsCategory.entries.forEach { assertEquals(it, SettingsCategory.of(it.name)) }
        assertEquals(null, SettingsCategory.of("Gone"))
    }

    /** 首页一张卡里相邻的图标颜色不同，一眼能分开。 */
    @Test fun neighboursUseDifferentHues() = SettingsCategory.homeCards.forEach { card ->
        card.zipWithNext().forEach { (a, b) -> assertTrue("$a / $b", a.hue != b.hue) }
    }

    @Test fun unregisteredRowsAreKeptUnderGeneralAndHiddenRowsLeaveNoEmptySection() {
        val groups = buildList<SettingsGroup> {
            settingGroup("x", 0) {
                put(R.string.appearance_title) {}
                put(-7) {}
                put(R.string.route_skills) {}
            }
        }
        val by = groups.byCategory()
        assertEquals(setOf(SettingsCategory.Tools, SettingsCategory.General), by.keys)
        assertEquals(listOf(setOf(R.string.appearance_title), setOf(-7)), by.getValue(SettingsCategory.General).map { it.rows.keys })
        assertEquals(1, by.getValue(SettingsCategory.Tools).size)
        assertEquals(setOf(R.string.appearance_title, -7), by.searchGroups().last().rows.keys)
    }

    @Test fun unavailableContainerSettingsCannotBeReintroducedBySearch() {
        val ordinary = SettingsCategory.entries.flatMap { c -> c.sections.flatMap { it.rows.toList() } }
        val groups = listOf(SettingsGroup("all", 0, ordinary.associateWith { {} }))
        val visible = groups.byCategory(harmony = true).searchGroups().flatMap { it.rows.keys }
        assertEquals(ordinary.filterNot { it in androidOnlySettings }, visible)
        assertTrue(R.string.native_assistant_title !in visible)
        assertTrue(R.string.ui_accessibility_enhancement_tools_8fd257 !in visible)
        assertTrue(R.string.phone_system_title in visible)
        assertTrue(R.string.speech_settings_title in visible)
        assertEquals(ordinary, groups.byCategory().searchGroups().flatMap { it.rows.keys })
    }
}
