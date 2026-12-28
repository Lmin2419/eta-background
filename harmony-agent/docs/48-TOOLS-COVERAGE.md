# 工具、模型与安卓测试对照

对照安卓 bc970716 的 app/src/test/kotlin/io/github/mangi/eta/agent。这里记录测试对应关系，云端结果以对应提交的 Harmony Check 为准。

## 对话与工具

- tests/pang/tools/protocolMatrix.test.ts 逐格运行四种协议的文字、图片、单次工具、多轮工具、停止、失败后重试，核对重开。
- tests/pang/tools/toolRoundTrip.test.ts 与 tests/pang/media/imageGen.test.ts 核对模型发起、步骤卡、审批、回复和重开，以及拒绝、超时、长结果和连续调用。网络和系统端口使用合成数据。
- tests/pang/tools/memoryToolRoundTrip.test.ts 从首页进入个人对话和角色对话。四组读写核对模型调用、实时步骤卡、同意或拒绝、模型收到的结果、最终回复和重开后的内容。拒绝时不写入，剧情只保留在当前角色的笔记，步骤历史不含记忆正文。
- tests/pang/tools/browserActionJourney.test.ts 已覆盖有界正文、滚动和同页批量操作。tests/eta/browserActions.test.ts 核对 400 个控件的分页、不同页面、取消和未知结果不重放。
- tests/pang/tools/chatSkills.test.ts、chatSkillInstaller.test.ts 对六种技能调用核对进行中、结果、应答和重开。启用后仅按需读取已复核的 UTF-8 参考资料，安装默认关闭。
- tests/pang/tools/toolCapabilities.test.ts 核对 32 种端口组合下的分组投影、浏览器和生图开关关闭后重开、工具注册与实际调用。tools48-capabilities.json 从首页进入，切换当前设备和全部能力，关闭、重开、确认恢复后再启用。
- tests/pang/tools/tools45-workspace.json 保留原始步骤并在小屏实际滚动，tools48-workspace-full.json 在默认内屏检查入口可见并走到删除后空状态。

## 从正式首页取消、退出与重开

下面六条共用 FoundationPreview 与设备脚本。预览走正式首页、返回、重开和状态检查。标为 only:device 的步骤还会重启应用进程，再从首页进入相同入口。进程重启结果须看对应的设备报告，预览通过不能证明设备已运行。

| 范围 | tests/pang/tools 文件 | 核对内容 |
|---|---|---|
| F1、F2 | tools48-web-browser-restart.json | 浏览器地址错误、退出，搜索、读网页、浏览器连续关闭，核对重开后的三项及恢复。 |
| F3 | tools48-mcp-client-restart.json | 认证方式切换保留草稿，无效地址、离线失败、取消，核对重开后空目录和空表单。预览使用离线传输，不登录。 |
| F4 | tools48-skills-restart.json | 启用内置技能，在离线链接错误后取消，重开后仍启用且旧输入已清空，禁用并复核。 |
| F5 | tools48-subagents-restart.json | 分身开启、关闭各重开一次，核对真实开关和保存结果。 |
| F6 | tools48-file-restart.json | 保存、重名失败保留草稿、取消删除，重开读取、取消编辑、再次读取和清理测试文件。 |
| F12 | tools48-mcp-host-restart.json | 本机回环服务启用，打开重置确认后取消，重开检查运行与空记录，再关闭并重开。脚本不复制、不轮换密钥。 |

另有 tools48-mcp-invalid-port.json 从同一入口编辑非法端口，核对提示、服务未启用、复制和重置仍不可用。退出后再进入会恢复原端口，设备版还会重启应用。复制配置失败直接提示保存到剪贴板失败，不显示未填的格式参数或系统异常。

## 用户技能分享

- skillTransfer.test.ts 按安卓上限验证 12 KiB 的离线链接、规范编码、二进制资源和审批前后的目录。设置页只对用户审核过、完整保留的单技能包提供复制链接。仓库安装、旧版只留文本的技能和含未审核文件的压缩包没有分享入口。
- tools48-skill-link.json 从首页进入技能管理，验证粘贴、错误反馈、取消、重开和返回。链接来自输入框，不后台读取剪贴板。大包导出和系统二维码图片选择尚未接入。安卓 CharacterQr 使用 ZXing。公开 OpenHarmony API 26 的 QRCode 组件只负责显示，超过 512 个字符会直接截断。当前不生成不完整的二维码，也未引入新的解码依赖。

## 从首页进入 MCP

- mcpCatalogRoundTrip.test.ts 在同一个 84 项合成目录中，从对话运行时发起检索，用结果中最后一项的标识调用。分别检查同意、拒绝、实时卡片、模型收到的结果、最终答复和重开。仅保留固定的「检索 MCP 工具」「调用 MCP 工具」标识，服务器动态别名继续按通用 MCP 步骤保存。

- localMcpLifecycle.test.ts 通过本地监听接口的延迟回调，验证切换到后台立刻停用，回到前台等上一轮监听完全关闭才重启。改端口时同时恢复，服务只使用新端口。绑定失败可重试，停用后保持关闭。设置页打开时同步暂停、恢复失败、重试成功，不需要退出再进入。
- tools48-mcp-confirm.json 通过工具与扩展进入本地服务，核对启用前后端口及敏感操作的可用性、重置确认取消、两次返回重开。仅监听回环的正式实现另有自动测试。
- tools48-mcp-saved.json 通过内存中的真实 MCP 客户端和服务端保存两项工具并进入详情，切换服务器，返回重开，取消删除。
- tools48-mcp-refresh.json 与 mcpSavedRefresh.test.ts 从停用的空目录进入，点击刷新工具，再次进入后核对列表。刷新不自动启用服务器和工具，断网保留旧目录。预览只用内存数据，未连接外部服务器。
- tools48-mcp-add.json 与 mcpAdd.test.ts 在新增页切换不需要、令牌和浏览器授权。名称和地址在切换时保留，未选令牌时不发送已填的令牌。检查地址报错、取消后清空、发现工具、保存和重开。预览只在内存中发现示例目录，浏览器授权在正式应用使用系统入口。原生公开客户端的高级选项仅提供客户端 ID。

## 浏览器调用与网页失败

- webOwnerCancellation.test.ts 对照安卓取消后不能启动预检的要求，在鸿蒙的直接读取、搜索、同页 ArkWeb 读取各入口验证。测试覆盖暂停后关闭、立即停止、迟到的正文、用户确认返回前停止，以及关闭后阻止切换到第二个来源。没有启动安卓工作进程，也没有探测外部站点。

- browserConfirmation.test.ts 按安卓 jsConfirmDialogSuspendsAndCanBeResolvedFromUser 核对用户亲自确认网页提示、取消、页面替换、不可见和回调异常。确认只属于弹窗所在的可见网页，网址变化或退出会取消。对话历史不保存弹窗消息，模型没有代点入口。
- browserExternalScheme.test.ts 按安卓 externalAppSchemeDetectionBlocksThirdPartyAppRedirectsOnly 区分应用跳转与普通地址。分类不改变网址限制，仍只在本窗口打开可接受的公开 HTTPS 地址。
- browserProgress.test.ts 按安卓 progressCallbacksCannotFinishOrRestartMainPageLoading 覆盖进度到 100 和回退，只有主文档完成、失败或用户点击停止才结束加载。停止后迟到的回调不会记为访问成功，原生停止失败可重试。
- tools48-browser-back.json 按安卓 ui/screens/browser/BrowserBarLayoutTest 的返回行为核对外屏，检查空白页和地址报错后的返回都能退出浏览器。有历史时仍优先返回上一页。地址输入框留足 48vp 触控高度。
- tools48-browser-companion.json 验证聊天区剩余宽度足够时，浏览器在右边打开。按安卓 AgentChatBody 的计算，聊天区小于 840vp 时改用输入框上方布局。开关、错误提示和关闭后重开从同一个首页进入。
- browserContracts.test.ts 核对滚动后面的无效点击坐标会在第一步之前拒绝，审批和网页脚本均不触发。取消旧页面的读取时，停止余下操作，下一页仍能读取。
- 同一文件覆盖主文档加载失败、迟到的旧页面与子资源报错、同网址重试。ArkWeb 回调只在当前主文档失败时显示提示，失败后的结束回调不会把错误页保存为最近站点。

## 原生接口异常

- modelScreenshotRetainsViewportPixelsWhilePreviewStaysIndependent 复用安卓 1700 × 2600 视口和红色方块坐标。使用合成像素与返回 PNG 的 ImageKit 替身，经鸿蒙可见面板的模型调用链，逐行检查预览缩放和释放前后两份截图。没有调用真机 ImageKit，也没有复现安卓后台页面 JPEG 编码。

- browserAwait.test.ts 通过用户允许的本地模拟页面和真实动作等待期限，检查迟到回调、对话暂停后取消及取消中的截图，未访问外部网页。
- nativeToolErrors.test.ts 以离线替身触发 ArkWeb 导航、脚本、截图、像素释放，以及技能文件打开、读取、短读和关闭失败。核对错误不带文件 URI、脚本参数或网页正文，切换面板或旋转后不展示旧截图，关闭旧视图不会影响当前页面。模拟接口测试不替代手机上的真实浏览器和文件选择器。

## 逐组核对

下表按安卓用例名列出对应鸿蒙测试。文件名以 tests/eta 或 tests/pang/tools 为根，缺少同名测试的用例逐项列在后面。相近行为不自动视为通过。

| 安卓目录及测试组 | 鸿蒙同名用例所在文件 | 适用范围 |
|---|---|---|
| web/AgentWebToolsTest | agentWebTools.test.ts |  |
| web/BuiltInWebSearchTest | webSearch.test.ts |  |
| web/PublicWebSearchTest | webSearch.test.ts |  |
| web/ScraplingProtocolTest | webFetchUpgrade.test.ts | 鸿蒙同页 ArkWeb 只接收本次请求的完整响应，未启动安卓进程。 |
| web/ScraplingRuntimeCancellationTest | webFetchUpgrade.test.ts | 鸿蒙取消在读取前检查会话和页面，取消后不再读取。没有安卓工作进程的两个探测操作。 |
| web/SearchRelevanceTest | webSearch.test.ts |  |
| web/WebFetchUpgradeTest | webFetchUpgrade.test.ts | 鸿蒙遇验证或拒绝直接报错，不尝试改指纹或越过验证。动态正文限定用户已启用且再次确认的同一网址。 |
| web/WebHttpTransportTest | webHttpTransport.test.ts |  |
| web/WebPageContentTest | webPageContent.test.ts |  |
| web/WebReadQualityTest | webPageContent.test.ts |  |
| web/WebResponseDecoderTest | webResponseDecoder.test.ts |  |
| mcp/BackgroundToolResultTest | 范围外 | 已逐项核对，三项依赖 screen_tap、screen_open 或 screen_swipe，按手机操作范围排除。 |
| mcp/McpOAuthClientTest | mcpOAuthMetadata.test.ts | 仅原生公开客户端、HTTPS 及原生回调。已测服务发现、S256、必填 issuer、重开、刷新、清除。未实现需保密密钥的客户端或安卓回环监听。 |
| mcp/McpProtocolValidationTest | mcpCatalogLimits.test.ts、mcpProtocol.test.ts |  |
| mcp/McpRunContextTest | mcpCatalogLimits.test.ts、mcpProtocol.test.ts、mcpRunContext.test.ts | 已测 64 项直连、84 项目录尾部、同名消歧、48 KiB 分页、停止与迟到确认。调用前重查授权，已撤销的配置不再使用。 |
| mcp/server/McpServerDispatcherTest | mcpDispatcher.test.ts | 客户端和服务端经真实本机回环测试，覆盖新旧协议、分块及跨块 UTF-8。仅启用本机回环地址。 |
| mcp/server/McpServerForegroundServiceTest | localMcpLifecycle.test.ts、localMcp.test.ts | 鸿蒙随应用前后台暂停和恢复，覆盖切换时端口的关闭、重绑、设置变更和失败重试。尚无安卓常驻通知与跳转。 |
| mcp/server/McpServerToolPolicyTest | mcpServerToolPolicy.test.ts | 已逐项分类本机对话工具，回环服务只提供状态和时间，随工具开关即时更新并复查。结果保留错误与图片，忽略本地路径，预算同安卓 4 MiB。 |
| browser/BrowserActionArgumentsTest | browserReceipts.test.ts |  |
| browser/BrowserActionBatchTest | browserActions.test.ts、browserReceipts.test.ts | 同一可见网页最多 8 步，先验参。写入仍须有效观察及用户确认。未对任意选择器、跨域内容或隐藏页面执行操作。 |
| browser/BrowserDocumentStateTest | browserReceipts.test.ts |  |
| browser/BrowserDomScriptsTest | browserActions.test.ts | 可见文本按节点和字数预算读取，滚动返回边界。保留鸿蒙已有的遮挡和点击保护。 |
| browser/BrowserEngine20Test | nativeToolErrors.test.ts、browserContracts.test.ts、browserConfirmation.test.ts、browserExternalScheme.test.ts | 实测 ArkWeb 适配层 1280×800 初始视口、画布尺寸、旋转与可见性。toolRoundTrip.test.ts 测网页打开、读取、输入、点击和网页截图。仍缺安卓 WebView 专有行为，见下表。 |
| browser/BrowserMergeContractTest | browserActions.test.ts、browserContracts.test.ts、browserCompanion.test.ts | 核对八种单步的实际注册和逐步验参，拒绝批中再嵌套批。顶层采用独立的 browser_batch 接口。 |
| browser/BrowserPayloadLimiterTest | browserReceipts.test.ts |  |
| browser/BrowserScreenshotTest | browserPanelState.test.ts、browserAwait.test.ts、nativeToolErrors.test.ts | 真实等待 8 秒超时，网页继续加载，不重放动作。折叠瞬间若画布宽高四舍五入为 0，保留原视口，不用无效尺寸截图。 |
| browser/BrowserScriptReceiptTest | browserReceipts.test.ts |  |
| browser/BrowserSessionRegistryTest | browserPanelState.test.ts、browserProgress.test.ts | browserSites.test.ts 已测逐会话隔离、重新打开、清空及 5000 个站点。仅存来源，不恢复网页和登录状态。旧 rememberSite 的六条窗口只供兼容测试，界面已不使用。 |
| skill/GitHubSkillRepositoryParserTest | githubSkillRepository.test.ts |  |
| skill/PublicGitHubSkillSourceTest | publicGitHubSkillSource.test.ts | 公开来源用合成响应验证。仅启用 skill-installer 后经确认读取，固定提交，压缩包只在内存中复核，不使用账号。遇到限流直接告知等待时间，不再走其他下载通道。 |
| skill/SkillPackageInstallerTest | skillPackageInstaller.test.ts、skillResources.test.ts、skillTransfer.test.ts | 已测本地包审核、重开、离线链接分享、带资源的安装包转存和导入。 |
| skill/SkillRecoveryJournalTest | skillRecovery.test.ts、skillResources.test.ts |  |
| skill/SkillResourceReaderTest | skillResources.test.ts |  |
| skill/SkillRuntimeTest | skillRetirement.test.ts、skillRuntime.test.ts | 新清单移除旧内置技能时归档原目录，保留同名用户技能。测试使用安卓两项清单验证升级，保留鸿蒙随包交付的三项和原测试。 |
| skill/SkillTransferImageTest | 尚缺扫码入口 | 已测链接审核，二维码选图、解码及内容锁定仍缺，见用户技能分享。 |

## 尚缺同名用例或有平台差异

### web/ScraplingRuntimeCancellationTest

- lazilyInitializedAfterOwnerCancellationRejectsBothProbesBeforePreflight

### web/WebFetchUpgradeTest

- challengeSignalUsesCloudflareRouteAndCannotReturnVerificationAsSuccess

### mcp/BackgroundToolResultTest（用户排除的手机操作）

- feedbackImagesReachTheModelWithoutBecomingCoordinatesOrRawHistoryText
- engineAndObserverFailureHintsCannotAppearAsSuccessfulCompletion
- structuredEvidenceAndSpecificEngineCodesArePreserved

### mcp/McpOAuthClientTest

- fullDiscoveryDcrPkceAuthorizationCallRefreshAndRevokeFlow
- preRegisteredConfidentialClientUsesBasicAuthAndSkipsDcr
- loopbackReceiverEnforcesRequiredIssuerForRfc9207

### mcp/server/McpServerDispatcherTest

- accessPolicyRejectsBrowsersForeignHostsAndBadTokens
- lanRequestsMustArriveOnLanInterface
- repeatedAuthFailuresAreRateLimited

### mcp/server/McpServerForegroundServiceTest

- notificationDisplaysEndpointUrlOpensHostScreenAndExposesStopAction
- hostLifecycleStartsDedicatedForegroundServiceAndStopsCleanlyWithoutLeakingToken

### browser/BrowserDomScriptsTest

- target resolution does not apply visibility or hit target guards

### browser/BrowserEngine20Test

- compactTreeFormatsMainAndCrossOriginFramesAndRedactsSensitiveFields
- mobileUserAgentNormalizerStripsWebViewToken
- defaultSessionSnapshotStartsInDesktop1280x800Mode
- liveViewportSpecMatchesCanvasWidthAndKeepsStandardCssViewport
- setViewportModeWithoutOpenPageReportsHasPageFalseClearly
- setOfMarksAndCropOperateOnCopiesWithoutMutatingSourceBitmap
- nativeKeyCodeMappingCoversCommonNavigationKeys
- newBrowserActionsValidateArgumentsBeforeTouchingWebView

### browser/BrowserMergeContractTest

- batchStepsAcceptSnapshotRefsAndNewEngineActions
- selectorBasedSnapshotScriptsResolveOpenShadowPaths

### browser/BrowserScreenshotTest

- offscreenCapturesPreserveRenderingMode
- failedOffscreenCapturePreservesRenderingMode

### browser/BrowserSessionRegistryTest

- conversationsOwnIndependentPagesAndCancellation
- memoryPressureKeepsRunningAndAttachedPages
- deletionWaitsForTheRunAndAttachedPageToRelease
- attachingAnOffscreenPageRestoresWindowRenderingWithoutReplacingThePage
- resettingOnePageKeepsOtherPagesCookiesAndSharedCache
- cancellingAnAgentWaitingForThePageLockDoesNotExecuteItsAction
- globalClearingInterruptsNavigationAndResetsEveryPageAndCookie
- navigationTotalDeadlineStopsOwnedLoadWithoutReplayingIt

### skill/PublicGitHubSkillSourceTest

- download uses fixed commit codeload host and deletes temporary archive
- download cache rejects directory symlink
- inspect falls back to git smart http and codeload archive on api rate limit and reuses staged zip
- close deletes unused staged fallback archive
- git smart http resolves annotated tag peeled commit and maps 401 to not found

### skill/SkillTransferImageTest

- selectedQrPinsItsLinkAndRejectsOtherPayloads
