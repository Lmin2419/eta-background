# 工具、模型与安卓测试对照

对照安卓 bc970716 的 app/src/test/kotlin/io/github/mangi/eta/agent。这里记录测试对应关系，云端结果以对应提交的 Harmony Check 为准。

## 对话与工具

- tests/pang/tools/protocolMatrix.test.ts 逐格运行四种协议的文字、图片、单次工具、多轮工具、停止、失败后重试，核对重开。
- tests/pang/tools/toolRoundTrip.test.ts 与 tests/pang/media/imageGen.test.ts 核对模型发起、步骤卡、审批、回复和重开，以及拒绝、超时、长结果和连续调用。网络和系统端口使用合成数据。
- tests/pang/tools/tools45-workspace.json 保留原始步骤并在小屏实际滚动，tools48-workspace-full.json 在默认内屏检查入口可见并走到删除后空状态。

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
| mcp/BackgroundToolResultTest | 待逐项核对 | 手机控制相关用例依交接范围排除。 |
| mcp/McpOAuthClientTest | 待逐项核对 | mcpOAuth.test.ts 已测授权、重开、刷新、清除和状态不符。尚缺完整服务发现等对照。 |
| mcp/McpProtocolValidationTest | mcpCatalogLimits.test.ts、mcpProtocol.test.ts |  |
| mcp/McpRunContextTest | mcpCatalogLimits.test.ts、mcpProtocol.test.ts | mcpChatTools.test.ts 已测 64 项直连、目录尾部、同名消歧、拒绝、取消、超长结果和不重放，仍需逐条对照。 |
| mcp/server/McpServerDispatcherTest | 待逐项核对 | localMcp.test.ts 覆盖本机现代头部、旧版握手与调用。当前仅支持回环地址。 |
| mcp/server/McpServerForegroundServiceTest | 待逐项核对 | 鸿蒙当前随应用前后台暂停和恢复，不假定等同安卓前台服务。 |
| mcp/server/McpServerToolPolicyTest | 待逐项核对 |  |
| browser/BrowserActionArgumentsTest | browserReceipts.test.ts |  |
| browser/BrowserActionBatchTest | browserReceipts.test.ts |  |
| browser/BrowserDocumentStateTest | browserReceipts.test.ts |  |
| browser/BrowserDomScriptsTest | 待逐项核对 |  |
| browser/BrowserEngine20Test | 待逐项核对 | toolRoundTrip.test.ts 可测网页打开、读取、输入、点击和网页截图。未等同设备 WebView 全套测试。 |
| browser/BrowserMergeContractTest | 待逐项核对 |  |
| browser/BrowserPayloadLimiterTest | browserReceipts.test.ts |  |
| browser/BrowserScreenshotTest | browserPanelState.test.ts |  |
| browser/BrowserScriptReceiptTest | browserReceipts.test.ts |  |
| browser/BrowserSessionRegistryTest | browserPanelState.test.ts | chatBrowser.test.ts 已测当前可见面板及最近站点。未等同安卓多会话注册表。 |
| skill/GitHubSkillRepositoryParserTest | 待逐项核对 |  |
| skill/PublicGitHubSkillSourceTest | 待逐项核对 | 本地 Skill 确认页只读取用户选择的 ZIP，未请求外部账号或下载真实仓库。 |
| skill/SkillPackageInstallerTest | skillPackageInstaller.test.ts、skillResources.test.ts | 已测本地包复核和安装。分享链接及带资源的安装包导出另列。 |
| skill/SkillRecoveryJournalTest | skillRecovery.test.ts、skillResources.test.ts |  |
| skill/SkillResourceReaderTest | skillResources.test.ts |  |
| skill/SkillRuntimeTest | skillRuntime.test.ts | 保留旧版交付的内置技能测试。安卓已移除旧内置项目，需同时保留用户自行安装的同名技能。 |
| skill/SkillTransferImageTest | 待逐项核对 |  |

## 尚缺同名用例或有平台差异

### web/ScraplingRuntimeCancellationTest

- lazilyInitializedAfterOwnerCancellationRejectsBothProbesBeforePreflight

### web/WebFetchUpgradeTest

- challengeSignalUsesCloudflareRouteAndCannotReturnVerificationAsSuccess

### mcp/BackgroundToolResultTest

- feedbackImagesReachTheModelWithoutBecomingCoordinatesOrRawHistoryText
- engineAndObserverFailureHintsCannotAppearAsSuccessfulCompletion
- structuredEvidenceAndSpecificEngineCodesArePreserved

### mcp/McpOAuthClientTest

- fullDiscoveryDcrPkceAuthorizationCallRefreshAndRevokeFlow
- preRegisteredConfidentialClientUsesBasicAuthAndSkipsDcr
- discoveryUrlsAndSecurityChecksFollowMcpSpec
- rejectsServerWithoutPkceS256Support
- loopbackReceiverEnforcesRequiredIssuerForRfc9207

### mcp/McpRunContextTest

- snapshotUsesFrozenTokenAndReportsTruncatedOrUnsupportedContent
- closedExecutorDoesNotStartFirstRemoteCall
- upToDirectLimitProjectsAllToolsDirectlyWithoutCatalogMetaTools
- exceedingDirectLimitSwitchesToCatalogModeAndKeepsTailToolsReachable
- catalogSearchPaginatesRespectsByteBudgetAndDisambiguatesDuplicateNames

### mcp/server/McpServerDispatcherTest

- etaOwnClientDiscoversAndCallsToolsWithModernProtocol
- legacyClientsUseInitializeAndSessions
- modernRequestsValidateMirroredHeadersAndVersion
- accessPolicyRejectsBrowsersForeignHostsAndBadTokens
- lanRequestsMustArriveOnLanInterface
- repeatedAuthFailuresAreRateLimited
- chunkedRequestBodiesAreAccepted

### mcp/server/McpServerForegroundServiceTest

- notificationDisplaysEndpointUrlOpensHostScreenAndExposesStopAction
- hostLifecycleStartsDedicatedForegroundServiceAndStopsCleanlyWithoutLeakingToken

### mcp/server/McpServerToolPolicyTest

- everyLocalToolIsClassifiedOrExplicitlyExcluded
- toolResultMapsErrorsAndDataUrlImages

### browser/BrowserActionBatchTest

- validatesAllStepsBeforeAnyActionCanRun
- stopAtUncertainSubmitAndNeverExecuteFollowingAction
- lostSubmitContextStopsBatchDespiteAChangedCurrentUrl
- pendingDelayedFeedbackStopsBeforeNextInput
- returnsFinalReadAndOnlyLastImageWithoutRepeatingEarlierBody

### browser/BrowserDomScriptsTest

- readable extraction is bounded and preserves absolute urls
- target resolution does not apply visibility or hit target guards
- scroll script uses instant behavior and reports boundary metrics

### browser/BrowserEngine20Test

- compactTreeFormatsMainAndCrossOriginFramesAndRedactsSensitiveFields
- externalAppSchemeDetectionBlocksThirdPartyAppRedirectsOnly
- mobileUserAgentNormalizerStripsWebViewToken
- defaultSessionSnapshotStartsInDesktop1280x800Mode
- liveViewportSpecMatchesCanvasWidthAndKeepsStandardCssViewport
- setViewportModeWithoutOpenPageReportsHasPageFalseClearly
- setOfMarksAndCropOperateOnCopiesWithoutMutatingSourceBitmap
- nativeKeyCodeMappingCoversCommonNavigationKeys
- newBrowserActionsValidateArgumentsBeforeTouchingWebView
- jsConfirmDialogSuspendsAndCanBeResolvedFromUser

### browser/BrowserMergeContractTest

- catalogActionsMatchEngineActionsAndBatchStaysTopLevelOnly
- batchStepsAcceptSnapshotRefsAndNewEngineActions
- fillWithoutTextOrTargetIsRejectedBeforeAnyStepRuns
- selectorBasedSnapshotScriptsResolveOpenShadowPaths
- companionPaneUsesChatAreaWidthSoTheDockedConversationListDoesNotSqueezeChat

### browser/BrowserScreenshotTest

- uncertainActionTimeoutDoesNotStopOrPretendToFinishPendingNavigation
- offscreenCapturesPreserveRenderingMode
- failedOffscreenCapturePreservesRenderingMode
- modelScreenshotRetainsViewportPixelsWhilePreviewStaysIndependent

### browser/BrowserSessionRegistryTest

- conversationsOwnIndependentPagesAndCancellation
- memoryPressureKeepsRunningAndAttachedPages
- deletionWaitsForTheRunAndAttachedPageToRelease
- attachingAnOffscreenPageRestoresWindowRenderingWithoutReplacingThePage
- resettingOnePageKeepsOtherPagesCookiesAndSharedCache
- progressCallbacksCannotFinishOrRestartMainPageLoading
- cancellingAnAgentWaitingForThePageLockDoesNotExecuteItsAction
- globalClearingInterruptsNavigationAndResetsEveryPageAndCookie
- navigationTotalDeadlineStopsOwnedLoadWithoutReplayingIt

### skill/GitHubSkillRepositoryParserTest

- parses slug and repository URLs
- parses tree and skill blob URLs into explicit candidate root
- explicit values fill missing URL fields but cannot contradict them
- rejects non GitHub hosts credentials ports and traversal
- repository root has no implicit ref or path
- slash refs are accepted only when structurally safe

### skill/PublicGitHubSkillSourceTest

- inspection pins ref to commit tree and filters candidates by prefix
- download uses fixed commit codeload host and deletes temporary archive
- redirects are rejected instead of following an untrusted host
- download skips redundant commit api call when ref is already a commit sha
- download cache rejects directory symlink
- inspect falls back to git smart http and codeload archive on api rate limit and reuses staged zip
- close deletes unused staged fallback archive
- inspect revalidates commit metadata with etag 304 and reuses immutable tree cache
- rate limit error reports reset wait time and distinguishes non rate limit 403
- git smart http resolves annotated tag peeled commit and maps 401 to not found

### skill/SkillPackageInstallerTest

- installedSkillExportsWithAssetsAndImportsFromTheReviewedLink

### skill/SkillRuntimeTest

- seedBuiltinSkillsRemovesRetiredBuiltinsWithoutTouchingUserSkills

### skill/SkillTransferImageTest

- selectedQrPinsItsLinkAndRejectsOtherPayloads
