package io.github.mangi.eta.ui.app

import android.app.Application
import io.github.mangi.eta.ui.navigation.AppRoute
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 第三轮巡检里「点了没反应」的几处，单独按生产导航复查。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Round3FunctionTest {
    private var crawler: PageCrawler? = null
    @Before fun setUp() = PageCrawler.initEnvironment()
    @After fun tearDown() { crawler?.close() }

    @Test fun unconfiguredDesktopChatOffersWorkingSetupInsteadOfRetry() {
        val page = PageCrawler(AppRoute.DesktopChat("offline")).also { crawler = it }
        page.open()
        assertTrue(page.pageTexts().toString(), page.hasText("还没有配置电脑连接"))
        assertTrue(page.keys().toString(), "重试[Button]" !in page.keys())
        val setup = page.keys().single { it.startsWith("去配置") }
        page.tapControl(setup)
        assertTrue(page.waitUntil { page.hasText("电脑连接") })
    }

    @Test fun missingCharacterCanBeRetriedWithoutClosingTheEditor() {
        val page = PageCrawler(AppRoute.CharacterEditor("deleted")).also { crawler = it }
        page.open()
        val close = "关闭[Button]"
        assertTrue(page.allKeys().toString(), page.waitUntil { close in page.allKeys() })
        page.tapAny(close)
        assertTrue(page.keys().toString(), page.waitUntil { page.keys().any { it.startsWith("重试") } })
        page.tapControl(page.keys().first { it.startsWith("重试") })
        assertTrue(page.allKeys().toString(), page.waitUntil { close in page.allKeys() })
        assertTrue(page.hasText("编辑角色"))
    }

    @Test fun characterFavoriteToggles() {
        val role = kotlinx.coroutines.runBlocking {
            io.github.mangi.eta.data.repository.CharacterRepository.create(
                io.github.mangi.eta.agent.roleplay.CharacterCardCodec.create("观测员"))
        }
        val detail = PageCrawler(AppRoute.CharacterDetail(role.id)).also { crawler = it }
        detail.open()
        // 角色详情从角色库异步读出来，页面先只有返回键。
        assertTrue(detail.keys().toString(), detail.waitUntil(10) { "收藏[Button]" in detail.keys() })
        detail.tapControl("收藏[Button]")
        assertTrue("详情页点收藏后没变成「取消收藏」：" + detail.keys(), detail.waitUntil { "取消收藏[Button]" in detail.keys() })
        val saved = kotlinx.coroutines.runBlocking { io.github.mangi.eta.data.repository.CharacterRepository.get(role.id) }
        assertTrue("收藏没写进角色库", saved?.card?.favorite == true)
        detail.close()
        val grid = PageCrawler(AppRoute.Characters).also { crawler = it }
        grid.open()
        assertTrue(grid.keys().toString(), grid.waitUntil(10) { grid.keys().any { it.startsWith("取消收藏") } })
        val key = grid.keys().first { it.startsWith("取消收藏") }
        grid.tapControl(key)
        assertTrue("角色列表点取消收藏后没变：" + grid.keys(), grid.waitUntil { grid.keys().count { it.startsWith("取消收藏") } < 1 ||
            kotlinx.coroutines.runBlocking { io.github.mangi.eta.data.repository.CharacterRepository.get(role.id) }?.card?.favorite == false })
    }

    @Test fun skillSwitchToggles() {
        val skills = PageCrawler(AppRoute.Skills).also { crawler = it }
        skills.open()
        val key = skills.keys().first { it.endsWith("[Switch]") }
        val before = skills.toggle(key)
        skills.tapControl(key)
        val changed = skills.waitUntil(10) { skills.toggle(key).let { it != null && it != before } }
        assertTrue("技能开关点了没变：$key $before → ${skills.toggle(key)}；${skills.pageTexts()}", changed)
    }

    /** 技能行的「更多操作」是操作菜单：能打开、点「查看说明」弹出说明。 */
    @Test fun skillMenuOpensDescription() {
        val skills = PageCrawler(AppRoute.Skills).also { crawler = it }
        skills.open()
        val more = skills.keys().first { it.endsWith("的更多操作[Button]") }
        skills.tapControl(more)
        assertTrue("菜单没打开：" + skills.allKeys(), skills.waitUntil { skills.allKeys().any { it.startsWith("查看说明") } })
        assertTrue("菜单项不该是单选按钮：" + skills.allKeys(), skills.allKeys().none { it.endsWith("[RadioButton]") })
        skills.tapAny(skills.allKeys().first { it.startsWith("查看说明") })
        assertTrue("没弹出技能说明：" + skills.allKeys(), skills.waitUntil { skills.allKeys().none { it.startsWith("查看说明") } &&
            skills.pageTexts().any { it.length > 20 } })
    }

    @Test fun toolsSegmentSwitches() {
        val tools = PageCrawler(AppRoute.Tools).also { crawler = it }
        tools.open()
        val all = tools.keys().first { it.startsWith("全部能力") }
        val current = tools.keys().first { it.startsWith("当前设备") }
        assertTrue("一开始应选中「当前设备」", tools.selected(current))
        val currentTools = tools.collectAll()
        tools.close(); tools.open()
        tools.tapControl(all)
        assertTrue("点「全部能力」后没选中", tools.waitUntil { tools.selected(all) })
        val allTools = tools.collectAll()
        assertTrue("「全部能力」应比「当前设备」多：${allTools.size} vs ${currentTools.size}", allTools.size > currentTools.size)
    }

    @Test fun skillSwitchesHaveNames() {
        val skills = PageCrawler(AppRoute.Skills).also { crawler = it }
        skills.open()
        val switches = skills.keys().filter { it.contains("[Switch]") }
        assertTrue("技能页应有开关：" + skills.keys(), switches.isNotEmpty())
        assertTrue("开关没有名字：$switches", switches.none { it.startsWith("[Switch]") })
    }
}
