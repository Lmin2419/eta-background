package io.github.mangi.eta.agent.model

import io.github.mangi.eta.testing.awaitFor
import io.github.mangi.eta.agent.device.RootAccessState
import io.github.mangi.eta.agent.device.RootAccessStatus
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.agent.tool.ContainerScreenPolicy
import io.github.mangi.eta.agent.operate.ScreenOperator
import io.github.mangi.eta.agent.scheduler.ScheduledTaskToolCatalog
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.model.OpenAiEndpointMode
import io.github.mangi.eta.data.model.ProviderTypes
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentModelClientLoopTest {
    @Test
    fun localWebToolsAttachDeduplicatedSourcesToFinalAnswer() {
        val events = mutableListOf<AgentEvent>()
        var step = 0
        val provider = object : AgentProviderClient {
            override val id: String = "scripted-web"
            override val capabilities: ProviderCapabilities = ProviderCapabilities(
                endpoint = EndpointKind.CHAT_COMPLETIONS,
                toolResultImages = false,
            )

            override fun complete(
                request: ProviderRequest,
                runController: AgentRunController,
                onEvent: (ProviderEvent) -> Unit,
            ): ProviderResponse {
                step += 1
                return when (step) {
                    1 -> ProviderResponse(
                        assistant(
                            finishReason = "tool_calls",
                            toolCalls = listOf(toolCall("search-1", "web_search", """{"query":"test"}""")),
                        ),
                    )
                    2 -> ProviderResponse(
                        assistant(
                            finishReason = "tool_calls",
                            toolCalls = listOf(toolCall("fetch-1", "fetch_url", """{"url":"https://example.com/b"}""")),
                        ),
                    )
                    else -> {
                        onEvent(ProviderEvent.BlockStart(AssistantBlockKind.TEXT, 0))
                        onEvent(ProviderEvent.BlockDelta(AssistantBlockKind.TEXT, 0, "整理完毕"))
                        onEvent(ProviderEvent.BlockEnd(AssistantBlockKind.TEXT, 0, content = "整理完毕"))
                        ProviderResponse(assistant(content = "整理完毕", finishReason = "stop"))
                    }
                }
            }
        }
        AgentModelClient.complete(
            modelConfig().copy(browserTools = true),
            "帮我查一下",
            AgentModelClient.ToolExecutor { call ->
                when (call.name) {
                    "web_search" -> AgentModelClient.ToolResult(
                        JSONObject()
                            .put("ok", true)
                            .put(
                                "results",
                                JSONArray()
                                    .put(JSONObject().put("title", "搜索结果 A").put("url", "https://example.com/a"))
                                    .put(JSONObject().put("title", "搜索结果 B").put("url", "https://example.com/b")),
                            )
                            .toString(),
                    )
                    "fetch_url" -> AgentModelClient.ToolResult(
                        JSONObject()
                            .put("ok", true)
                            .put("final_url", "https://example.com/b")
                            .put("title", "正文 B")
                            .toString(),
                    )
                    else -> error("unexpected tool ${call.name}")
                }
            },
            onEvent = events::add,
            provider = provider,
        )
        val attachedSources = events
            .filterIsInstance<AgentEvent.AssistantBlockEnd>()
            .filter { it.kind == AgentEvent.AssistantBlockKind.TEXT }
            .flatMap { it.sources }
        assertEquals(listOf("https://example.com/b", "https://example.com/a"), attachedSources.map { it.url })
        assertEquals(listOf("正文 B", "搜索结果 A"), attachedSources.map { it.title })
    }

    @Test
    fun toolTimingIsProjectedAsNumericMetadataWithoutCopyingTheResultBody() {
        val provider = ScriptedProvider(
            assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("context", "get_current_context", "{}"))),
            assistant(content = "完成", finishReason = "stop"),
        )
        val events = mutableListOf<AgentEvent>()
        AgentModelClient.complete(
            config = modelConfig(), prompt = "检查状态", provider = provider, onEvent = events::add,
            toolExecutor = AgentModelClient.ToolExecutor {
                AgentModelClient.ToolResult("""{"ok":true,"content":"private body","timing_ms":{"http":25,"secret token":40}}""")
            },
        )
        val event = events.filterIsInstance<AgentEvent.ToolFinished>().single()
        assertEquals(mapOf("http" to 25L), event.timingMs)
        assertFalse(event.timingMs.toString().contains("private"))
        assertFalse(event.timingMs.toString().contains("secret"))
    }

    @Test
    fun rootProbeStatesKeepThePrefixStableUntilGrantActuallyChanges() {
        var root = RootAccessState(isChecking = true)
        val calls = mutableListOf<String>()
        val systems = mutableListOf<String>()
        val toolLists = mutableListOf<String>()
        fun record(request: ProviderRequest) {
            systems += request.messages.filterIsInstance<AgentMessage.System>().joinToString { it.toString() }
            toolLists += request.tools.toString()
        }
        val provider = ScriptedProvider(
            listOf(
                { request, _ ->
                    record(request)
                    assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("context", "get_current_context", "{}")))
                },
                { request, _ ->
                    record(request)
                    assertFalse(request.tools.any { it.name == "note" })
                    assertFalse(toolEnum(request.tools, "device_control", "action").contains("setting"))
                    assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("probe", "terminal", """{"action":"check_root"}""")))
                },
                { request, _ ->
                    record(request)
                    assertTrue(request.messages.toString().contains("Root 授权已确认"))
                    assertTrue(request.tools.any { it.name == "note" })
                    assertTrue(toolEnum(request.tools, "device_control", "action").contains("setting"))
                    assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("root-command", "terminal", """{"command":"id -u","identity":"root"}""")))
                },
                { _, _ -> assistant(content = "已验证 Root", finishReason = "stop") },
            ),
        )
        AgentModelClient.complete(
            modelConfig().copy(terminalTools = true, deviceSensitiveActionTools = true),
            "检查 Root",
            AgentModelClient.ToolExecutor { call ->
                calls += call.id
                root = if (call.id == "context") {
                    RootAccessState(RootAccessStatus.TIMED_OUT, suPresent = true)
                } else {
                    RootAccessState(RootAccessStatus.GRANTED, suPresent = true)
                }
                AgentModelClient.ToolResult("""{"ok":true}""")
            },
            provider = provider,
            capabilitiesProvider = { AgentToolCapabilities(rootAvailable = root.isGranted, rootState = root) },
        )
        assertEquals(listOf("context", "probe", "root-command"), calls)
        // 检测中 → 超时都未授权：系统提示与工具目录逐字节不变；授权确认后才整体更新。
        assertEquals(systems[0], systems[1])
        assertEquals(toolLists[0], toolLists[1])
        assertNotEquals(systems[1], systems[2])
    }

    @Test
    fun containerDeclaresTheScreenLimitAndRejectsStaleCallsBeforeExecution() {
        val message = "这里是鸿蒙上的卓易通，PANG 不能操作手机屏幕。聊天、看图、做文件、操作电脑都可以。"
        val provider = ScriptedProvider(
            assistant(finishReason = "tool_calls", toolCalls = listOf(
                toolCall("operator", "operate_screen", """{"goal":"打开设置","execution_location":"background"}"""),
                toolCall("open", "launch_app", """{"package_name":"com.example.notes"}"""),
                toolCall("context", "get_current_context", "{}"),
            )),
            assistant(content = "可以继续聊天。", finishReason = "stop"),
        )
        val called = mutableListOf<String>()
        AgentModelClient.complete(
            config = modelConfig(), prompt = "打开设置", provider = provider,
            additionalTools = JSONArray().put(io.github.mangi.eta.agent.operate.ScreenOperator.schema()),
            capabilitiesProvider = { AgentToolCapabilities(rootAvailable = false, accessibilityAvailable = false, harmonyContainer = true) },
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                called += call.id
                AgentModelClient.ToolResult("""{"ok":true}""")
            },
        )
        assertEquals(listOf("context"), called)
        assertTrue(provider.requests.none { message in it.filterIsInstance<AgentMessage.System>().toString() })
        assertFalse(message in provider.requests.first().toString())
        assertTrue(provider.requests.all { ContainerScreenPolicy.GUIDE in it.filterIsInstance<AgentMessage.System>().toString() })
        val results = provider.requests.last().filterIsInstance<AgentMessage.ToolResult>().associateBy { it.toolCallId }
        for (id in listOf("operator", "open")) {
            val error = JSONObject(results.getValue(id).content)
            assertFalse(error.getBoolean("ok"))
            assertEquals("DEVICE_UNSUPPORTED", error.getString("code"))
            assertEquals(message, error.getString("message"))
            assertFalse(error.has("hint"))
        }
    }

    @Test
    fun phoneSystemChangesReplaceThePromptAndToolListEvenWithStaleRootAndAccessibility() {
        var harmony = false
        val extra = JSONArray().put(ScreenOperator.schema()).also { ScheduledTaskToolCatalog.appendManageTool(it) }
        fun check(request: ProviderRequest, container: Boolean) {
            val system = request.messages.filterIsInstance<AgentMessage.System>().joinToString()
            val names = request.tools.map { it.name }
            for (name in listOf(ScreenOperator.NAME, "launch_app", "open_uri", "tap", "observe_screen", "device_control", "alarm")) {
                assertEquals(name, !container, name in names)
            }
            assertTrue(names.containsAll(listOf("browser_use", "read_file", "get_current_context")))
            assertEquals(!container, "allow_gui" in request.tools.single { it.name == "scheduled_tasks" }.parametersObject().toString())
            assertEquals(!container, "check_root" in request.tools.single { it.name == "terminal" }.parametersObject().toString())
            assertEquals(container, ContainerScreenPolicy.GUIDE in system)
            for (instruction in listOf("操作 Android", "observe_screen", "operate_screen", "open_uri", "Root 授权已确认")) {
                assertEquals(instruction, !container, instruction in system)
            }
            assertTrue("保留项目说明" in system)
        }
        val provider = ScriptedProvider(listOf(
            { request, _ ->
                check(request, false)
                assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("enter", "get_current_context", "{}")))
            },
            { request, _ ->
                check(request, true)
                assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("leave", "get_current_context", "{}")))
            },
            { request, _ ->
                check(request, false)
                assistant(content = "完成", finishReason = "stop")
            },
        ))
        AgentModelClient.complete(
            config = modelConfig().copy(systemPrompt = BuiltinProviders.DEFAULT_SYSTEM_PROMPT, terminalTools = true,
                browserTools = true, deviceDirectTools = true, deviceSensitiveActionTools = true),
            prompt = "查看时间", additionalTools = extra, provider = provider, extraSystemContext = "保留项目说明",
            capabilitiesProvider = { AgentToolCapabilities(rootAvailable = true, accessibilityAvailable = true,
                shellSwitches = true, harmonyContainer = harmony) },
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                harmony = call.id == "enter"
                AgentModelClient.ToolResult("""{"ok":true}""")
            },
        )
        assertEquals(3, provider.requests.size)
    }

    @Test
    fun transientCapabilityLossDoesNotShrinkTheToolCatalogMidRun() {
        var accessibility = true
        val toolLists = mutableListOf<String>()
        val provider = ScriptedProvider(
            listOf(
                { request, _ ->
                    toolLists += request.tools.toString()
                    assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("context", "get_current_context", "{}")))
                },
                { request, _ ->
                    toolLists += request.tools.toString()
                    assistant(content = "完成", finishReason = "stop")
                },
            ),
        )
        AgentModelClient.complete(
            modelConfig(),
            "看一下屏幕",
            AgentModelClient.ToolExecutor {
                accessibility = false
                AgentModelClient.ToolResult("""{"ok":true}""")
            },
            provider = provider,
            capabilitiesProvider = { AgentToolCapabilities(rootAvailable = false, accessibilityAvailable = accessibility) },
        )
        assertTrue(toolLists[0].contains("observe_screen"))
        assertEquals(toolLists[0], toolLists[1])
    }

    @Test
    fun capabilityLostMidRunStaysListedButExecutionReportsTheCatalogCode() {
        var notifications = true
        val executed = mutableListOf<String>()
        val results = mutableListOf<String>()
        val provider = ScriptedProvider(
            listOf(
                { request, _ ->
                    assertTrue(toolEnum(request.tools, "personal_search", "source").contains("active_notifications"))
                    assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("ctx", "get_current_context", "{}")))
                },
                { request, _ ->
                    assertTrue(toolEnum(request.tools, "personal_search", "source").contains("active_notifications"))
                    assistant(
                        finishReason = "tool_calls",
                        toolCalls = listOf(toolCall("notes", "personal_search", """{"source":"active_notifications"}""")),
                    )
                },
                { request, _ ->
                    results += request.messages.toString()
                    assistant(content = "完成", finishReason = "stop")
                },
            ),
        )
        AgentModelClient.complete(
            modelConfig().copy(deviceSensitiveReadTools = true),
            "看看通知",
            AgentModelClient.ToolExecutor { call ->
                executed += call.id
                notifications = false
                AgentModelClient.ToolResult("""{"ok":true}""")
            },
            provider = provider,
            capabilitiesProvider = { AgentToolCapabilities(rootAvailable = false, notificationsAllowed = notifications) },
        )
        assertEquals(listOf("ctx"), executed)
        assertTrue(results.single().contains("NOTIFICATION_ACCESS_REQUIRED"))
    }

    @Test
    fun hostedSearchReplacesOnlyTheLocalSearchInSupportedConfigurations() {
        for (providerType in listOf(ProviderTypes.OPENAI_COMPATIBLE, ProviderTypes.ANTHROPIC)) {
            for (endpoint in listOf(OpenAiEndpointMode.RESPONSES, OpenAiEndpointMode.CHAT_COMPLETIONS)) {
                for (hosted in listOf(false, true)) for (browser in listOf(false, true)) {
                    val effectiveHosted = providerType == ProviderTypes.OPENAI_COMPATIBLE &&
                        endpoint == OpenAiEndpointMode.RESPONSES && hosted
                    val config = modelConfig().copy(
                        providerType = providerType,
                        openAiEndpointMode = endpoint,
                        hostedWebSearchEnabled = hosted,
                        browserTools = browser,
                    )
                    val provider = ScriptedProvider(
                        listOf { request, _ ->
                            val names = request.tools.map { it.name }
                            assertEquals(browser && !effectiveHosted, "web_search" in names)
                            assertEquals(browser, "fetch_url" in names)
                            assertEquals(browser, "browser_use" in names)
                            assertEquals(effectiveHosted, request.messages.toString().contains("Provider 托管的 web_search"))
                            assertEquals(browser && !effectiveHosted, request.messages.toString().contains("使用本地 web_search"))
                            if (effectiveHosted) {
                                val outgoing = ResponsesRequestBuilder.build(config, request.messages, request.tools).getJSONArray("tools")
                                assertEquals(1, (0 until outgoing.length()).count { outgoing.getJSONObject(it).optString("type") == "web_search" })
                                assertFalse((0 until outgoing.length()).any { outgoing.getJSONObject(it).optString("name") == "web_search" })
                            }
                            assistant(content = "完成", finishReason = "stop")
                        },
                    )
                    AgentModelClient.complete(
                        config,
                        "查询公开信息",
                        AgentModelClient.ToolExecutor { error("不应执行本地请求") },
                        provider = provider,
                    )
                }
            }
        }
    }

    @Test
    fun hiddenLocalSearchCannotBeExecutedAsAFunctionDuringHostedSearch() {
        val provider = ScriptedProvider(
            listOf(
                { _, _ -> assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("local-search", "web_search", """{"query":"example"}"""))) },
                { request, _ ->
                    assertTrue(request.messages.toString().contains("TOOL_NOT_AVAILABLE"))
                    assistant(content = "已使用可用能力", finishReason = "stop")
                },
            ),
        )
        AgentModelClient.complete(
            config = modelConfig().copy(
                openAiEndpointMode = OpenAiEndpointMode.RESPONSES,
                hostedWebSearchEnabled = true,
                browserTools = true,
            ),
            prompt = "查询公开信息",
            provider = provider,
            toolExecutor = AgentModelClient.ToolExecutor { error("托管搜索不应误入本地执行器") },
        )
    }

    @Test
    fun eachRoundUsesOneCapabilitySnapshotForToolAvailabilityAndPrompt() {
        var root = true
        var captures = 0
        val executed = mutableListOf<String>()
        val provider = ScriptedProvider(
            listOf(
                { request, _ ->
                    assertTrue(request.tools.any { it.name == "note" })
                    assertTrue(toolEnum(request.tools, "device_control", "action").contains("setting"))
                    assertTrue(request.messages.toString().contains("相关应用私有文件与数据库"))
                    assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("first", "get_current_context", "{}")))
                },
                { request, _ ->
                    assertFalse(request.tools.any { it.name == "note" })
                    assertFalse(toolEnum(request.tools, "device_control", "action").contains("setting"))
                    assertFalse(request.messages.toString().contains("相关应用私有文件与数据库"))
                    assertTrue(request.messages.toString().contains("identity=user"))
                    assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("stale", "note", """{"action":"create","content":"x"}""")))
                },
                { request, _ ->
                    assertTrue(request.messages.toString().contains("TOOL_NOT_AVAILABLE"))
                    assistant(content = "完成", finishReason = "stop")
                },
            ),
        )
        AgentModelClient.complete(
            config = modelConfig().copy(terminalTools = true, deviceSensitiveActionTools = true),
            prompt = "开始",
            provider = provider,
            capabilitiesProvider = {
                captures++
                AgentToolCapabilities(rootAvailable = root)
            },
            toolExecutor = AgentModelClient.ToolExecutor {
                executed += it.id
                root = false
                AgentModelClient.ToolResult("{\"ok\":true}")
            },
        )
        assertEquals(listOf("first"), executed)
        // 每轮一次目录快照，外加每个实际执行的目录工具一次执行前复核。
        assertEquals(5, captures)
    }

    @Test
    fun signedAnthropicToolRoundKeepsTheOriginalToolAndSystemDeclarations() {
        var root = true
        var captures = 0
        val firstAssistant = AgentMessage.Assistant(
            blocks = listOf(
                AgentAssistantBlock.Thinking(thinking = "", signature = "signed-prefix"),
                AgentAssistantBlock.ToolCall(id = "signed-call", name = "get_current_context", argumentsJson = "{}"),
            ),
            stopReason = AssistantStopReason.TOOL_USE,
            rawStopReason = "tool_calls",
            replayState = ProviderReplayState.AnthropicSignedTurn(),
        )
        val provider = ScriptedProvider(
            listOf(
                { request, _ ->
                    assertTrue(request.tools.any { it.name == "note" })
                    assertTrue(toolEnum(request.tools, "device_control", "action").contains("setting"))
                    assertTrue(request.messages.toString().contains("相关应用私有文件与数据库"))
                    firstAssistant
                },
                { request, _ ->
                    assertTrue(request.tools.any { it.name == "note" })
                    assertTrue(toolEnum(request.tools, "device_control", "action").contains("setting"))
                    assertTrue(request.messages.toString().contains("相关应用私有文件与数据库"))
                    assistant(content = "完成", finishReason = "stop")
                },
            ),
        )

        AgentModelClient.complete(
            config = modelConfig().copy(terminalTools = true, deviceSensitiveActionTools = true),
            prompt = "开始",
            provider = provider,
            capabilitiesProvider = {
                captures++
                AgentToolCapabilities(rootAvailable = root)
            },
            toolExecutor = AgentModelClient.ToolExecutor {
                root = false
                AgentModelClient.ToolResult("工具结果")
            },
        )

        // 签名回合沿用上一轮的目录不再取快照；另一次来自工具执行前的可用性复核。
        assertEquals(3, captures)
    }

    @Test
    fun textOnlyRunReturnsIncrementalTranscript() {
        val provider = ScriptedProvider(
            assistant(content = "完成", finishReason = "stop"),
        )

        val result = AgentModelClient.complete(
            config = modelConfig(),
            prompt = "当前问题",
            history = listOf(
                AgentModelClient.ConversationMessage(role = "user", content = "旧问题"),
                AgentModelClient.ConversationMessage(role = "assistant", content = "旧回答"),
            ),
            toolExecutor = AgentModelClient.ToolExecutor { error("不应调用工具") },
            provider = provider,
        )

        assertEquals("完成", result.content)
        assertEquals(listOf("assistant"), result.transcript.map { it.role })
        assertEquals("完成", result.transcript.single().content)
        assertEquals(1, provider.requests.size)
    }

    @Test
    fun toolBatchFeedsResultsBackInSourceOrder() {
        val provider = ScriptedProvider(
            assistant(
                content = "先执行",
                finishReason = "tool_calls",
                toolCalls = listOf(
                    toolCall("call-1", "get_current_context", "{}"),
                    toolCall("call-2", "get_current_context", "{}"),
                ),
                reasoning = "需要两个结果",
            ),
            assistant(content = "已完成", finishReason = "stop"),
        )
        val executed = mutableListOf<String>()

        val result = AgentModelClient.complete(
            config = modelConfig(),
            prompt = "开始",
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                executed += call.id
                AgentModelClient.ToolResult(
                    JSONObject()
                        .put("ok", true)
                        .put("call", call.id)
                        .toString(),
                )
            },
            provider = provider,
        )

        assertEquals(listOf("call-1", "call-2"), executed)
        assertEquals("需要两个结果", result.reasoningContent)
        assertEquals(
            listOf("assistant", "tool", "tool", "assistant"),
            result.transcript.map { it.role },
        )
        assertEquals(
            listOf("assistant", "tool", "tool"),
            provider.requests[1].roleSuffix(3),
        )
        assertEquals("call-1", (provider.requests[1].fromEnd(2) as AgentMessage.ToolResult).toolCallId)
        assertEquals("call-2", (provider.requests[1].fromEnd(1) as AgentMessage.ToolResult).toolCallId)
    }

    @Test
    fun steeringWaitsForWholeToolBatchWithoutCancellingResources() {
        val controller = AgentRunController()
        val cancelledResources = AtomicInteger(0)
        controller.register { cancelledResources.incrementAndGet() }
        val provider = ScriptedProvider(
            assistant(
                finishReason = "tool_calls",
                toolCalls = listOf(
                    toolCall("call-1", "get_current_context", "{}"),
                    toolCall("call-2", "get_current_context", "{}"),
                ),
            ),
            assistant(content = "已按补充完成", finishReason = "stop"),
        )
        val executed = mutableListOf<String>()

        val result = AgentModelClient.complete(
            config = modelConfig(),
            prompt = "开始",
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                executed += call.id
                if (call.id == "call-1") controller.steer("改用第二种方案")
                AgentModelClient.ToolResult(JSONObject().put("ok", true).toString())
            },
            provider = provider,
            runController = controller,
        )

        assertEquals(listOf("call-1", "call-2"), executed)
        assertEquals(0, cancelledResources.get())
        assertFalse(controller.hasPendingSteering)
        assertEquals("已按补充完成", result.content)
        assertEquals(
            listOf("assistant", "tool", "tool", "user"),
            provider.requests[1].roleSuffix(4),
        )
        assertTrue(
            (provider.requests[1].fromEnd(1) as AgentMessage.User)
                .plainText()
                .contains("改用第二种方案"),
        )
    }

    @Test
    fun steeringAfterTextResponsePreservesThatAssistantTurn() {
        val controller = AgentRunController()
        val provider = ScriptedProvider(
            responses = listOf(
                { _, _ ->
                    controller.steer("再补充一项")
                    assistant(content = "第一段回答", finishReason = "stop")
                },
                { _, _ -> assistant(content = "最终回答", finishReason = "stop") },
            ),
        )

        val result = AgentModelClient.complete(
            config = modelConfig(),
            prompt = "开始",
            toolExecutor = AgentModelClient.ToolExecutor { error("不应调用工具") },
            provider = provider,
            runController = controller,
        )

        assertEquals("最终回答", result.content)
        assertEquals(
            listOf("assistant", "user", "assistant"),
            result.transcript.map { it.role },
        )
        assertEquals("第一段回答", result.transcript.first().content)
    }

    @Test
    fun truncatedToolCallIsReportedWithoutExecution() {
        listOf("length", "max_tokens").forEach { finishReason ->
            val provider = ScriptedProvider(
                assistant(
                    finishReason = finishReason,
                    toolCalls = listOf(toolCall("call-1", "terminal", "{\"command\":\"rm -")),
                ),
                assistant(content = "已重新规划", finishReason = "stop"),
            )
            var executed = false
            val events = mutableListOf<AgentEvent>()

            val result = AgentModelClient.complete(
                config = modelConfig(),
                prompt = "执行任务",
                toolExecutor = AgentModelClient.ToolExecutor {
                    executed = true
                    AgentModelClient.ToolResult("unexpected")
                },
                provider = provider,
                onEvent = events::add,
            )

            assertFalse(executed)
            assertEquals("已重新规划", result.content)
            val toolResult = provider.requests[1].fromEnd(1) as AgentMessage.ToolResult
            assertTrue(toolResult.content.contains("TRUNCATED_TOOL_CALL"))
            val toolStarted = events.filterIsInstance<AgentEvent.ToolStarted>().single()
            assertFalse(toolStarted.argsPreview.contains("rm -"))
        }
    }

    @Test
    fun malformedAndDuplicateToolCallsReceiveStableTerminalResults() {
        val firstResponse = AgentMessage.Assistant(
            blocks = listOf(
                AgentAssistantBlock.ToolCall("duplicate", "get_current_context", "{}"),
                AgentAssistantBlock.ToolCall("duplicate", "get_current_context", "{}"),
                AgentAssistantBlock.ToolCall("", "", ""),
            ),
            stopReason = AssistantStopReason.TOOL_USE,
            rawStopReason = "tool_calls",
        )
        val provider = ScriptedProvider(
            firstResponse,
            assistant(content = "recovered", finishReason = "stop"),
        )
        val executed = mutableListOf<Pair<String, String>>()

        AgentModelClient.complete(
            config = modelConfig(),
            prompt = "开始",
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                executed += call.id to call.name
                AgentModelClient.ToolResult(JSONObject().put("ok", false).toString())
            },
            provider = provider,
        )

        assertEquals(
            listOf(
                "duplicate" to "get_current_context",
                "duplicate_1" to "get_current_context",
            ),
            executed,
        )
        val secondRequest = provider.requests[1]
        assertEquals(
            listOf("duplicate", "duplicate_1", "tool_call_2"),
            (secondRequest.fromEnd(4) as AgentMessage.Assistant).toolCalls.map { it.id },
        )
        assertEquals(
            listOf("duplicate", "duplicate_1", "tool_call_2"),
            (3 downTo 1).map { offset ->
                (secondRequest.fromEnd(offset) as AgentMessage.ToolResult).toolCallId
            },
        )
    }

    @Test
    fun imageObservationsFollowEveryToolResultInTheBatch() {
        val provider = ScriptedProvider(
            assistant(
                finishReason = "tool_calls",
                toolCalls = listOf(
                    toolCall("call-1", "observe_screen", "{}"),
                    toolCall("call-2", "get_current_context", "{}"),
                ),
            ),
            assistant(content = "看到了", finishReason = "stop"),
        )

        val result = AgentModelClient.complete(
            config = modelConfig(),
            prompt = "观察",
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                AgentModelClient.ToolResult(
                    content = JSONObject().put("ok", true).toString(),
                    images = if (call.id == "call-1") {
                        listOf(
                            AgentModelClient.ModelImage(
                                reference = "data:image/png;base64,AA==",
                                mimeType = "image/png",
                                bytes = 1,
                            ),
                        )
                    } else {
                        emptyList()
                    },
                )
            },
            provider = provider,
        )

        assertEquals(
            listOf("assistant", "tool", "tool", "user"),
            provider.requests[1].roleSuffix(4),
        )
        assertFalse(result.transcript.any { it.contentJson.contains("base64") })
        assertFalse(result.transcript.any { it.contentJson.contains("未写入持久会话") })
    }

    @Test
    fun toolScreenshotIsConsumedByExactlyOneModelRequest() {
        val screenshot = "data:image/png;base64,c2NyZWVu"
        val provider = ScriptedProvider(
            assistant(
                finishReason = "tool_calls",
                toolCalls = listOf(toolCall("observe", "observe_screen", "{}")),
            ),
            assistant(
                finishReason = "tool_calls",
                toolCalls = listOf(toolCall("tap", "tap", "{\"x\":10,\"y\":20}")),
            ),
            assistant(content = "完成", finishReason = "stop"),
        )

        val result = AgentModelClient.complete(
            config = modelConfig(),
            prompt = "观察后点击",
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                AgentModelClient.ToolResult(
                    content = JSONObject().put("ok", true).toString(),
                    images = if (call.name == "observe_screen") {
                        listOf(
                            AgentModelClient.ModelImage(
                                reference = screenshot,
                                mimeType = "image/png",
                                bytes = 6,
                                source = "screen",
                            ),
                        )
                    } else {
                        emptyList()
                    },
                )
            },
            provider = provider,
        )

        assertFalse(provider.requests[0].toString().contains(screenshot))
        assertTrue(provider.requests[1].toString().contains(screenshot))
        assertFalse(provider.requests[2].toString().contains(screenshot))
        assertFalse(result.transcript.any { it.contentJson.contains(screenshot) })
    }

    @Test
    fun newerToolImageReplacesThePreviousTransientObservation() {
        val firstImage = "data:image/png;base64,Zmlyc3Q="
        val secondImage = "data:image/png;base64,c2Vjb25k"
        val provider = ScriptedProvider(
            assistant(
                finishReason = "tool_calls",
                toolCalls = listOf(toolCall("observe-1", "observe_screen", "{}")),
            ),
            assistant(
                finishReason = "tool_calls",
                toolCalls = listOf(toolCall("observe-2", "observe_screen", "{}")),
            ),
            assistant(content = "完成", finishReason = "stop"),
        )
        var observationIndex = 0

        AgentModelClient.complete(
            config = modelConfig(),
            prompt = "连续观察",
            toolExecutor = AgentModelClient.ToolExecutor {
                val reference = if (observationIndex++ == 0) firstImage else secondImage
                AgentModelClient.ToolResult(
                    content = JSONObject().put("ok", true).toString(),
                    images = listOf(
                        AgentModelClient.ModelImage(
                            reference = reference,
                            mimeType = "image/png",
                            bytes = 6,
                            source = "screen",
                        ),
                    ),
                )
            },
            provider = provider,
        )

        assertTrue(provider.requests[1].toString().contains(firstImage))
        assertFalse(provider.requests[2].toString().contains(firstImage))
        assertTrue(provider.requests[2].toString().contains(secondImage))
    }

    @Test
    fun toolArgumentsReachExecutorWithoutSchemaPreflight() {
        val calls = listOf(
            toolCall("write", "write_file", """{"path":"note.md","content":"内容","identity":"USER","extra":true}"""),
            toolCall("read", "read_file", """{"path":"note.md","start_line":1,"offset_bytes":0,"max_bytes":1000000}"""),
            toolCall("missing", "tap", "{}"),
        )
        val provider = ScriptedProvider(
            assistant(finishReason = "tool_calls", toolCalls = calls),
            assistant(content = "完成", finishReason = "stop"),
        )
        val executed = mutableListOf<AgentModelClient.ToolCall>()
        AgentModelClient.complete(
            config = modelConfig().copy(terminalTools = true),
            prompt = "执行工具",
            toolExecutor = AgentModelClient.ToolExecutor {
                executed += it
                AgentModelClient.ToolResult(
                    if (it.id == "missing") """{"ok":false,"code":"INVALID_ARGUMENT","message":"缺少坐标"}"""
                    else """{"ok":true}""",
                )
            },
            provider = provider,
        )
        assertEquals(calls, executed)
        val messages = provider.requests[1].toString()
        assertTrue(messages.contains("缺少坐标"))
        assertFalse(messages.contains("INVALID_TOOL_ARGUMENTS"))
    }

    @Test
    fun remoteToolSchemasAreNotInterpretedByTheLoop() {
        val call = toolCall("remote", "mcp_test_write", """{"content":"正文","extra":true}""")
        val provider = ScriptedProvider(
            assistant(finishReason = "tool_calls", toolCalls = listOf(call)),
            assistant(content = "完成", finishReason = "stop"),
        )
        val executed = mutableListOf<AgentModelClient.ToolCall>()
        AgentModelClient.complete(
            config = modelConfig(),
            prompt = "写文件",
            provider = provider,
            additionalTools = JSONArray().put(
                AgentToolSchema.function(
                    "mcp_test_write",
                    "远端文件工具",
                    JSONObject("""{"type":"object","required":["mode"],"additionalProperties":false}"""),
                ),
            ),
            toolExecutor = AgentModelClient.ToolExecutor {
                executed += it
                AgentModelClient.ToolResult("""{"ok":true}""")
            },
        )
        assertEquals(listOf(AgentModelClient.ToolCall("remote", "mcp_test_write", """{"content":"正文","extra":true}""")), executed)
    }

    @Test
    fun contradictoryStopReasonNeverExecutesToolCalls() {
        listOf("stop").forEach { finishReason ->
            val provider = ScriptedProvider(
                assistant(
                    finishReason = finishReason,
                    toolCalls = listOf(toolCall("call-1", "tap", "{\"x\":1,\"y\":2}")),
                ),
                assistant(content = "已安全结束", finishReason = "stop"),
            )
            var executed = false

            AgentModelClient.complete(
                config = modelConfig(),
                prompt = "开始",
                toolExecutor = AgentModelClient.ToolExecutor {
                    executed = true
                    AgentModelClient.ToolResult("unexpected")
                },
                provider = provider,
            )

            assertFalse(executed)
            assertTrue(
                (provider.requests[1].fromEnd(1) as AgentMessage.ToolResult)
                    .content
                    .contains("UNEXPECTED_TOOL_CALL"),
            )
        }
    }

    @Test
    fun refusalEndsRunWithoutReplayingPartialAssistantOrExecutingTools() {
        listOf("content_filter", "refusal").forEach { finishReason ->
            val provider = ScriptedProvider(
                assistant(
                    content = "半截回复",
                    reasoning = "半截思考",
                    finishReason = finishReason,
                    toolCalls = listOf(toolCall("call-1", "tap", "{\"x\":1,\"y\":2}")),
                    refusalExplanation = "服务商说明文本",
                ),
                assistant(content = "不应再请求", finishReason = "stop"),
            )
            var executed = false

            val failure = assertThrows(AgentModelExecutionException::class.java) {
                AgentModelClient.complete(
                    config = modelConfig(),
                    prompt = "开始",
                    toolExecutor = AgentModelClient.ToolExecutor {
                        executed = true
                        AgentModelClient.ToolResult("unexpected")
                    },
                    provider = provider,
                )
            }

            assertFalse(executed)
            assertEquals(1, provider.requests.size)
            val cause = failure.cause as AgentModelFailure
            assertEquals("MODEL_CONTENT_FILTER", cause.code)
            assertFalse(cause.retryable)
            assertTrue(cause.message.orEmpty().contains("服务商说明文本"))
            assertTrue(failure.transcript.none { it.role == "assistant" })
        }
    }

    @Test
    fun normalToolStopAliasesExecuteValidatedCalls() {
        listOf("tool_calls", "tool_use").forEach { finishReason ->
            val provider = ScriptedProvider(
                assistant(
                    finishReason = finishReason,
                    toolCalls = listOf(toolCall("call-1", "get_current_context", "{}")),
                ),
                assistant(content = "完成", finishReason = "stop"),
            )
            var executions = 0

            AgentModelClient.complete(
                config = modelConfig(),
                prompt = "开始",
                toolExecutor = AgentModelClient.ToolExecutor {
                    executions += 1
                    AgentModelClient.ToolResult("{\"ok\":true}")
                },
                provider = provider,
            )

            assertEquals(1, executions)
        }
    }

    @Test
    fun providerFailureCarriesCompletedToolTranscriptForSafeRecovery() {
        val provider = ScriptedProvider(
            responses = listOf(
                { _, _ ->
                    assistant(
                        finishReason = "tool_calls",
                        reasoning = "先检查状态",
                        toolCalls = listOf(toolCall("call-1", "get_current_context", "{}")),
                    )
                },
                { _, _ -> error("provider disconnected") },
            ),
        )

        val failure = assertThrows(AgentModelExecutionException::class.java) {
            AgentModelClient.complete(
                config = modelConfig(),
                prompt = "开始",
                toolExecutor = AgentModelClient.ToolExecutor {
                    AgentModelClient.ToolResult("{\"ok\":true}")
                },
                provider = provider,
            )
        }

        assertEquals(listOf("assistant", "tool"), failure.transcript.map { it.role })
        assertEquals("先检查状态", failure.reasoningContent)
    }

    @Test
    fun loopContinuesPastFormerLocalLimitsUntilProviderFinishes() {
        val toolRounds = 257
        val responses = List<(ProviderRequest, AgentRunController) -> AgentMessage.Assistant>(toolRounds) { index ->
            { _, _ ->
                assistant(
                    finishReason = "tool_calls",
                    toolCalls = listOf(toolCall("call-$index", "get_current_context", "{}")),
                )
            }
        } + listOf<(ProviderRequest, AgentRunController) -> AgentMessage.Assistant>(
            { _, _ -> assistant(content = "完成", finishReason = "stop") },
        )
        val provider = ScriptedProvider(responses)
        var executions = 0
        val messages = mutableListOf<AgentMessage>(AgentMessage.userText("开始"))

        val result = AgentLoop(
            config = modelConfig(),
            messages = messages,
            tools = AgentToolDefinition.fromJsonArray(
                AgentToolCatalog.build(terminalTools = false, browserTools = false),
            ),
            provider = provider,
            toolExecutor = AgentModelClient.ToolExecutor {
                executions += 1
                AgentModelClient.ToolResult(JSONObject().put("ok", true).toString())
            },
            runController = AgentRunController(),
            traceFormatter = AgentTraceFormatter(),
            onEvent = {},
        ).run()

        assertEquals("完成", result.content)
        assertEquals(toolRounds, executions)
        assertEquals(toolRounds + 1, provider.requests.size)
    }

    @Test
    fun retryPreservesToolResultsAndImagesWithoutReplayingToolsOrFailedReasoning() {
        val requests = mutableListOf<List<AgentMessage>>()
        val sessions = mutableListOf<String>()
        val events = mutableListOf<AgentEvent>()
        var executions = 0
        val provider = object : AgentProviderClient by ScriptedProvider(emptyList()) {
            override fun complete(
                request: ProviderRequest,
                runController: AgentRunController,
                onEvent: (ProviderEvent) -> Unit,
            ): ProviderResponse {
                requests += request.messages.toList()
                sessions += request.sessionId
                onEvent(ProviderEvent.RequestStarted)
                return when (requests.size) {
                    1 -> ProviderResponse(
                        assistant(
                            finishReason = "tool_calls",
                            reasoning = "先观察",
                            toolCalls = listOf(toolCall("observe-1", "get_current_context", "{}")),
                        ),
                    )
                    2 -> {
                        onEvent(ProviderEvent.BlockDelta(AssistantBlockKind.THINKING, 0, "失败的思考"))
                        onEvent(ProviderEvent.BlockDelta(AssistantBlockKind.TEXT, 1, "半截回答"))
                        onEvent(ProviderEvent.BlockDelta(AssistantBlockKind.TOOL_CALL, 2, "半截参数"))
                        throw java.net.SocketTimeoutException("timeout")
                    }
                    else -> ProviderResponse(assistant(content = "完成", finishReason = "stop", reasoning = "观察成功"))
                }
            }
        }
        val messages = mutableListOf<AgentMessage>(AgentMessage.userText("开始"))
        val loop = AgentLoop(
            config = modelConfig(),
            messages = messages,
            tools = AgentToolDefinition.fromJsonArray(
                AgentToolCatalog.build(terminalTools = false, browserTools = false),
            ),
            provider = provider,
            toolExecutor = AgentModelClient.ToolExecutor {
                executions++
                AgentModelClient.ToolResult(
                    content = "观察结果",
                    images = listOf(AgentModelClient.ModelImage("data:image/png;base64,dGVzdA==", "image/png", 4)),
                )
            },
            runController = AgentRunController(),
            traceFormatter = AgentTraceFormatter(),
            onEvent = events::add,
            modelRetry = AgentModelRetry { _, _ -> },
            sessionId = "conversation-retry",
        )
        val result = loop.run()
        assertEquals(1, executions)
        assertEquals(3, requests.size)
        assertEquals(List(3) { "conversation-retry" }, sessions)
        assertEquals(requests[1], requests[2])
        assertTrue(requests[2].toString().contains("data:image/png"))
        assertFalse(messages.toString().contains("data:image/png"))
        assertFalse(messages.toString().contains("半截"))
        assertEquals("先观察观察成功", result.reasoningContent)
        assertEquals(listOf(1, 2, 3), events.filterIsInstance<AgentEvent.RoundStarted>().map { it.round })
        assertEquals(2, events.filterIsInstance<AgentEvent.ModelRetryScheduled>().single().round)
        assertEquals(1, events.filterIsInstance<AgentEvent.ToolStarted>().size)
    }

    /** 10 号方案第一期：工具失败后模型说「做不到」，运行时先让它复核一次；复核提示不进对话记录。 */
    @Test
    fun completionReviewAsksOnceBeforeAcceptingAGiveUpAfterAFailedTool() {
        val provider = ScriptedProvider(listOf(
            { _, _ -> assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("run-1", "get_current_context", "{}"))) },
            { _, _ -> assistant(content = "运行失败了，这个做不到。", finishReason = "stop") },
            { request, _ ->
                val last = request.messages.last()
                assertTrue(last is AgentMessage.User)
                assertTrue(last.toString().contains("交卷前复核"))
                assertTrue(last.toString().contains("FILE_NOT_FOUND"))
                assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("run-2", "get_current_context", "{}")))
            },
            { _, _ -> assistant(content = "路径少了一个字母，改过来后读到了：一切正常。", finishReason = "stop") },
        ))
        val events = mutableListOf<AgentEvent>()
        var calls = 0
        val response = AgentModelClient.complete(
            config = modelConfig(), prompt = "读一下配置", provider = provider, onEvent = events::add,
            completionReview = true,
            toolExecutor = AgentModelClient.ToolExecutor {
                calls++
                if (calls == 1) AgentModelClient.ToolResult("""{"ok":false,"code":"FILE_NOT_FOUND","message":"no such file: confg.json"}""")
                else AgentModelClient.ToolResult("""{"ok":true}""")
            },
        )
        assertEquals("路径少了一个字母，改过来后读到了：一切正常。", response.content)
        val review = events.filterIsInstance<AgentEvent.CompletionReview>().single()
        assertEquals("last_tool_failed", review.reason)
        assertEquals(1, review.failures)
        // 复核提示只在请求上下文里，不进对话记录（不会被算成一轮用户消息）。
        assertTrue(response.transcript.none { it.content.contains("交卷前复核") })
        assertEquals(0, response.transcript.count { it.role == "user" && it.messageId.contains("supplement") })
    }

    @Test
    fun completionReviewHappensAtMostOncePerRunAndIsOffByDefault() {
        fun failingRun(review: Boolean): Pair<Int, Int> {
            val provider = ScriptedProvider(listOf(
                { _, _ -> assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("a", "get_current_context", "{}"))) },
                { _, _ -> assistant(content = "失败了，无法完成。", finishReason = "stop") },
                { _, _ -> assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("b", "get_current_context", "{}"))) },
                { _, _ -> assistant(content = "还是失败，无法完成：权限不足。", finishReason = "stop") },
            ))
            val events = mutableListOf<AgentEvent>()
            AgentModelClient.complete(
                config = modelConfig(), prompt = "试试", provider = provider, onEvent = events::add, completionReview = review,
                toolExecutor = AgentModelClient.ToolExecutor { AgentModelClient.ToolResult("""{"ok":false,"code":"PERMISSION_DENIED"}""") },
            )
            return provider.requests.size to events.filterIsInstance<AgentEvent.CompletionReview>().size
        }
        assertEquals(4 to 1, failingRun(review = true))
        assertEquals(2 to 0, failingRun(review = false))
    }

    @Test
    fun textOnlyTurnKeepsItsCatalogEmptyAndNeverDispatchesAProposedTool() {
        val provider = ScriptedProvider(listOf(
            { request, _ ->
                assertEquals(0, request.effectiveTools.size)
                assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("plan", "update_plan", "{}")))
            },
            { request, _ ->
                assertEquals(0, request.effectiveTools.size)
                val result = request.messages.filterIsInstance<AgentMessage.ToolResult>().single()
                assertEquals("TOOL_NOT_AVAILABLE", JSONObject(result.content).getString("code"))
                assistant(content = "你好！", finishReason = "stop")
            },
        ))
        val response = AgentModelClient.complete(
            config = modelConfig(), prompt = "你好", provider = provider, toolFilter = { JSONArray() },
            toolExecutor = AgentModelClient.ToolExecutor { error("A text-only request dispatched a tool") },
        )
        assertEquals("你好！", response.content)
        assertEquals(2, provider.requests.size)
    }

    @Test
    fun offlineReplayChecksPlanResultsAndCompletionReview() {
        val fixture = JSONObject(requireNotNull(javaClass.getResource("/replay/plan-completion-review.json")).readText())
        require(fixture.keys().asSequence().toSet() == setOf("version", "turns", "events"))
        require(fixture.getInt("version") == 1)
        val turns = fixture.getJSONArray("turns")
        require(turns.length() in 1..8)
        val plan = io.github.mangi.eta.agent.tool.PlanTool
        val provider = ScriptedProvider((0 until turns.length()).map { index ->
            { request: ProviderRequest, _: AgentRunController ->
                when (turns.getString(index)) {
                    "empty_plan" -> assistant(finishReason = "tool_calls", toolCalls = listOf(
                        toolCall("plan-$index", plan.NAME, """{"steps":[]}"""),
                    ))
                    "give_up" -> assistant(content = "没有可用的计划，无法完成。", finishReason = "stop")
                    "fixed_plan" -> {
                        val last = request.messages.last()
                        assertTrue(last.toString().contains("INVALID_ARGUMENT"))
                        assistant(finishReason = "tool_calls", toolCalls = listOf(
                            toolCall("plan-$index", plan.NAME, """{"steps":[{"text":"Step 1","status":"done"}]}"""),
                        ))
                    }
                    "complete" -> assistant(content = "计划已完成。", finishReason = "stop")
                    else -> error("Unknown replay turn")
                }
            }
        })
        val events = mutableListOf<String>()
        val result = AgentModelClient.complete(
            config = modelConfig(), prompt = "核对清单", provider = provider, completionReview = true,
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                check(call.name == plan.NAME)
                val output = plan.execute(JSONObject(call.argumentsJson))
                val data = JSONObject(output)
                events += if (data.getBoolean("ok")) {
                    "plan_done=" + data.getInt("done")
                } else {
                    check(data.getString("code") == "INVALID_ARGUMENT")
                    "plan_invalid"
                }
                AgentModelClient.ToolResult(output)
            },
            onEvent = { if (it is AgentEvent.CompletionReview) {
                assertEquals("last_tool_failed", it.reason)
                events += "review_failures=" + it.failures
            } },
        )
        val expected = fixture.getJSONArray("events")
        assertEquals((0 until expected.length()).map(expected::getString), events)
        assertEquals(turns.length(), provider.requests.size)
        assertEquals("计划已完成。", result.content)
        assertTrue(result.transcript.none { it.content.contains("交卷前复核") })
    }

    /** 10 号方案第二期：工具抛异常时，给模型的结果带异常类名、retryable、hint；同样的调用第二次失败加重复提醒。 */
    @Test
    fun failedToolResultsCarryHintsAndRepeatWarnings() {
        val provider = ScriptedProvider(
            assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("a", "get_current_context", """{"x":1}"""))),
            assistant(finishReason = "tool_calls", toolCalls = listOf(toolCall("b", "get_current_context", """{"x":1}"""))),
            assistant(content = "两次都超时，先到这里。", finishReason = "stop"),
        )
        AgentModelClient.complete(
            config = modelConfig(), prompt = "查一下", provider = provider,
            toolExecutor = AgentModelClient.ToolExecutor { throw java.net.SocketTimeoutException("read timed out") },
        )
        val toolMessages = provider.requests.last().filterIsInstance<AgentMessage.ToolResult>().map { JSONObject(it.content) }
        assertEquals(2, toolMessages.size)
        assertEquals("SocketTimeoutException: read timed out", toolMessages[0].getString("message"))
        assertTrue(toolMessages[0].getBoolean("retryable"))
        assertTrue(toolMessages[0].getString("hint").isNotBlank())
        assertFalse(toolMessages[0].has("repeat_failures"))
        assertEquals(2, toolMessages[1].getInt("repeat_failures"))
        assertTrue(toolMessages[1].getString("hint").startsWith(ToolFailureAnnotator.REPEAT_HINT))
    }

    /** 10 号方案第三期：同一轮里连续的只读查询一起跑，结果按原顺序回到上下文；中间夹着写操作就分成两批。 */
    @Test
    fun consecutiveReadOnlyCallsRunInParallelAndKeepTheirOrder() {
        val provider = ScriptedProvider(
            assistant(finishReason = "tool_calls", toolCalls = listOf(
                toolCall("r1", "read_file", """{"path":"a"}"""),
                toolCall("r2", "read_file", """{"path":"b"}"""),
                toolCall("r3", "list_directory", """{"path":"."}"""),
                toolCall("w1", "write_file", """{"path":"c","content":"x"}"""),
                toolCall("r4", "read_file", """{"path":"c"}"""),
            )),
            assistant(content = "读完了。", finishReason = "stop"),
        )
        val running = java.util.concurrent.atomic.AtomicInteger(0)
        val peak = java.util.concurrent.atomic.AtomicInteger(0)
        val firstReaders = java.util.concurrent.CountDownLatch(3)
        val order = java.util.Collections.synchronizedList(mutableListOf<String>())
        val started = System.nanoTime()
        AgentModelClient.complete(
            config = modelConfig().copy(terminalTools = true), prompt = "读几个文件", provider = provider,
            capabilitiesProvider = { AgentToolCapabilities(rootAvailable = true) },
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                val now = running.incrementAndGet()
                peak.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                if (call.id in listOf("r1", "r2", "r3")) {
                    firstReaders.countDown()
                    check(firstReaders.await(1, java.util.concurrent.TimeUnit.SECONDS)) { "三次只读操作没有并发运行" }
                }
                order += call.id
                running.decrementAndGet()
                AgentModelClient.ToolResult("""{"ok":true,"id":"${call.id}"}""")
            },
        )
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        // 前三个读取必须同时进入，后续的写、读保持顺序。
        assertEquals(3, peak.get())
        assertTrue("elapsed=$elapsedMs", elapsedMs < 1_300)
        // 写操作在前三个读之后、最后一个读之前执行。
        assertEquals(listOf("w1", "r4"), order.takeLast(2))
        val toolIds = provider.requests.last().filterIsInstance<AgentMessage.ToolResult>().map { it.toolCallId }
        assertEquals(listOf("r1", "r2", "r3", "w1", "r4"), toolIds)
    }

    private class ScriptedProvider(
        private val responses: List<(ProviderRequest, AgentRunController) -> AgentMessage.Assistant>,
    ) : AgentProviderClient {
        constructor(vararg responses: AgentMessage.Assistant) : this(
            responses.map { response -> { _, _ -> response } },
        )

        override val id: String = "scripted"
        override val capabilities: ProviderCapabilities = ProviderCapabilities(
            endpoint = EndpointKind.CHAT_COMPLETIONS,
            toolResultImages = false,
        )

        val requests = mutableListOf<List<AgentMessage>>()
        private var index = 0

        override fun complete(
            request: ProviderRequest,
            runController: AgentRunController,
            onEvent: (ProviderEvent) -> Unit,
        ): ProviderResponse {
            requests += request.messages.toList()
            val response = responses.getOrNull(index)
                ?: error("缺少第 ${index + 1} 个 scripted response")
            index += 1
            return ProviderResponse(response(request, runController))
        }
    }

    private fun modelConfig(): AgentModelClient.ModelConfig =
        AgentModelClient.ModelConfig(
            baseUrl = "https://example.invalid/v1",
            apiKey = "test-key",
            model = "test-model",
            contextWindow = 128_000,
            systemPrompt = "",
            browserTools = false,
        )

    private fun assistant(
        content: String = "",
        finishReason: String,
        toolCalls: List<AgentModelClient.ToolCall> = emptyList(),
        reasoning: String = "",
        refusalExplanation: String? = null,
    ): AgentMessage.Assistant = AgentMessage.assistant(
        content = content,
        reasoningContent = reasoning,
        toolCalls = toolCalls,
        stopReason = AssistantStopReason.fromWireValue(finishReason),
        rawStopReason = finishReason,
        refusalExplanation = refusalExplanation,
    )

    private fun toolCall(
        id: String,
        name: String,
        arguments: String,
    ): AgentModelClient.ToolCall = AgentModelClient.ToolCall(
        id = id,
        name = name,
        argumentsJson = arguments,
    )

    private fun List<AgentMessage>.roleSuffix(count: Int): List<String> =
        takeLast(count).map { message ->
            when (message) {
                is AgentMessage.System -> "system"
                is AgentMessage.User -> "user"
                is AgentMessage.Assistant -> "assistant"
                is AgentMessage.ToolResult -> "tool"
            }
        }

    private fun List<AgentMessage>.fromEnd(offset: Int): AgentMessage =
        this[size - offset]

    @Test
    fun steeringMarksInternalFlagAndOpenAiProjectionStripsIt() {
        val controller = AgentRunController()
        val provider = ScriptedProvider(
            responses = listOf(
                { _, _ ->
                    controller.steer("继续核对日志")
                    assistant(content = "第一阶段", finishReason = "stop")
                },
                { _, _ -> assistant(content = "已完成", finishReason = "stop") },
            ),
        )

        AgentModelClient.complete(
            config = modelConfig(),
            prompt = "开始",
            toolExecutor = AgentModelClient.ToolExecutor { error("不应调用工具") },
            provider = provider,
            runController = controller,
        )

        val steered = provider.requests[1].fromEnd(1) as AgentMessage.User
        assertEquals(AgentUserTurnOrigin.STEERING, steered.origin)
        val projected = OpenAiRequestMessages.forChatCompletions(provider.requests[1])
        assertFalse(projected.toString().contains("STEERING"))
        assertFalse(projected.toString().contains("_eta_steering"))
    }

    @Test
    fun steeringDuringScreenshotObservationStaysBeforeTransientImageForPrefixCache() {
        val controller = AgentRunController()
        val screenshot = AgentModelClient.ModelImage(
            reference = "data:image/png;base64,iVBORw0KGgo=",
            mimeType = "image/png",
            bytes = 8,
            width = 1,
            height = 1,
            source = "screen",
            preserveOriginal = true,
        )
        val provider = ScriptedProvider(
            responses = listOf(
                { _, _ ->
                    assistant(
                        finishReason = "tool_calls",
                        toolCalls = listOf(toolCall("obs_1", "observe_screen", """{"include_screenshot":true}""")),
                    )
                },
                { _, _ ->
                    assistant(
                        finishReason = "tool_calls",
                        toolCalls = listOf(toolCall("tap_1", "tap", """{"x":100,"y":200,"coordinate_space":"normalized"}""")),
                    )
                },
                { _, _ -> assistant(content = "操作完成", finishReason = "stop") },
            ),
        )

        AgentModelClient.complete(
            config = modelConfig(),
            prompt = "帮我看屏幕",
            toolExecutor = AgentModelClient.ToolExecutor { call ->
                if (call.name == "observe_screen") {
                    controller.steer("顺便点一下确认按钮")
                    AgentModelClient.ToolResult(
                        content = """{"ok":true,"observation_id":"o1"}""",
                        images = listOf(screenshot),
                    )
                } else {
                    AgentModelClient.ToolResult(content = """{"ok":true}""")
                }
            },
            provider = provider,
            runController = controller,
        )

        val round2 = provider.requests[1]
        val round3 = provider.requests[2]
        // Round 2 尾部顺序必须为 [ToolResult, User(STEERING), User(OBSERVATION)]，瞬态截图留在最末位。
        assertTrue(round2.fromEnd(3) is AgentMessage.ToolResult)
        assertEquals(AgentUserTurnOrigin.STEERING, (round2.fromEnd(2) as AgentMessage.User).origin)
        assertEquals(AgentUserTurnOrigin.OBSERVATION, (round2.fromEnd(1) as AgentMessage.User).origin)
        // Round 3 摘除瞬态截图后，到 STEERING 为止的整个前缀与 Round 2 逐条完全一致。
        val stablePrefixLength = round2.size - 1
        assertTrue(round3.size > stablePrefixLength)
        for (index in 0 until stablePrefixLength) {
            assertEquals(
                "第 $index 条消息前缀应保持稳定以命中缓存",
                round2[index],
                round3[index],
            )
        }
    }

    @Test
    fun toolCompletionEmitsUpdatedUsageAndToolOnlySteeringPreservesAccumulatedMetrics() {
        val controller = AgentRunController()
        val events = mutableListOf<AgentEvent>()
        var round = 0
        val provider = object : AgentProviderClient {
            override val id: String = "usage-scripted"
            override val capabilities: ProviderCapabilities = ProviderCapabilities(
                endpoint = EndpointKind.CHAT_COMPLETIONS,
                toolResultImages = false,
            )

            override fun complete(
                request: ProviderRequest,
                runController: AgentRunController,
                onEvent: (ProviderEvent) -> Unit,
            ): ProviderResponse {
                round += 1
                return if (round == 1) {
                    onEvent(
                        ProviderEvent.Usage(
                            usage = io.github.mangi.eta.agent.runtime.AgentTokenUsage(
                                contextTokens = 2_000,
                                inputTokens = 1_800,
                                outputTokens = 200,
                            ),
                            contextInputTokens = 1_800,
                        ),
                    )
                    ProviderResponse(
                        assistant(
                            finishReason = "tool_calls",
                            toolCalls = listOf(toolCall("call_1", "observe_screen", """{"include_screenshot":false}""")),
                        ),
                    )
                } else {
                    onEvent(
                        ProviderEvent.Usage(
                            usage = io.github.mangi.eta.agent.runtime.AgentTokenUsage(
                                contextTokens = 3_000,
                                inputTokens = 2_700,
                                outputTokens = 300,
                            ),
                            contextInputTokens = 2_700,
                        ),
                    )
                    ProviderResponse(assistant(content = "已完成", finishReason = "stop"))
                }
            }
        }

        AgentModelClient.complete(
            config = modelConfig(),
            prompt = "先查屏幕",
            toolExecutor = AgentModelClient.ToolExecutor {
                // 用和计时器相同的毫秒刻度，确保写回的时间非零。
                val enteredMs = System.nanoTime() / 1_000_000
                check(awaitFor(100, { System.nanoTime() / 1_000_000 > enteredMs }))
                controller.steer("继续收尾")
                AgentModelClient.ToolResult(content = """{"ok":true}""")
            },
            provider = provider,
            runController = controller,
            onEvent = { events += it },
        )

        val round1Usages = events.filterIsInstance<AgentEvent.UsageReceived>().filter { it.round == 1 }
        // 第 1 步先在模型返回后发一次，工具结束后再补发一次带 toolMs 的 UsageReceived。
        assertEquals(2, round1Usages.size)
        assertTrue((round1Usages.last().usage.toolMs ?: 0L) > 0L)

        // 第 1 步无正文气泡，Steering 不应清零累计；第 2 步累计 2 步、输入 4500、输出 500。
        val finalUsage = events.filterIsInstance<AgentEvent.UsageReceived>().last().usage
        assertEquals(2, finalUsage.stepCount)
        assertEquals(4_500, finalUsage.inputTokens)
        assertEquals(500, finalUsage.outputTokens)
        assertEquals(3_000, finalUsage.contextTokens)
        assertTrue((finalUsage.toolMs ?: 0L) > 0L)
    }

    private fun toolEnum(
        tools: List<AgentToolDefinition>,
        toolName: String,
        property: String,
    ): Set<String> {
        val tool = tools.firstOrNull { it.name == toolName } ?: return emptySet()
        val array = tool.parametersObject()
            .optJSONObject("properties")
            ?.optJSONObject(property)
            ?.optJSONArray("enum")
            ?: return emptySet()
        return (0 until array.length()).mapTo(linkedSetOf()) { array.getString(it) }
    }
}
