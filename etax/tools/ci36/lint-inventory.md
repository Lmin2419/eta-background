来源为 [7a1a65e 的 Lint 原始报告](https://github.com/Lmin2419/eta-background/actions/runs/51530158709/job/159257974165)，只登记警告。错误不允许写入基线。新增或同一位置重复出现直接失败。

### Android Lint
- UnusedResources · 593
- UseKtx · 122
- PluralsCandidate · 98
- ModifierParameter · 29
- PrivateApi · 27
- TypographyEllipsis · 20
- TypographyDashes · 11
- SdCardPath · 10
- ObsoleteSdkInt · 10
- DiscouragedPrivateApi · 9
- GradleDependency · 8
- NewerVersionAvailable · 8
- StaticFieldLeak · 7
- InlinedApi · 6
- RequiresFeature · 6
- ConfigurationScreenWidthHeight · 5
- UsableSpace · 5
- ComposableNaming · 4
- LocalContextResourcesRead · 4
- ClickableViewAccessibility · 4
- UnusedAttribute · 3
- ExifInterface · 2
- MissingOnRenderProcessGone · 2
- ModifierFactoryExtensionFunction · 2
- CustomX509TrustManager · 2
- UnsafeDynamicallyLoadedCode · 2
- FrequentlyChangingValue · 2
- ApplySharedPref · 1
- DefaultLocale · 1
- BatteryLife · 1
- RedundantLabel · 1
- AndroidGradlePluginVersion · 1
- MutableCollectionMutableState · 1
- SwitchIntDef · 1
- UnnecessaryComposedModifier · 1
- DiscouragedApi · 1
- ChromeOsAbiSupport · 1
- InsecureBaseConfiguration · 1
- DataExtractionRules · 1
- HandlerLeak · 1
- UseOfNonLambdaOffsetOverload · 1
- ViewConstructor · 1
- UseTomlInstead · 1

### 留给合并 · 静态引用与权限兼容性

检查持有者生命周期，确认仅保存 application context，按 SDK 版本核对可见性和授权。未自动改业务模块。

- InlinedApi · app/src/main/kotlin/io/github/mangi/eta/core/AssistantContextFlags.kt:9
- InlinedApi · app/src/main/kotlin/io/github/mangi/eta/agent/remote/DesktopLinkService.kt:186
- InlinedApi · app/src/main/kotlin/io/github/mangi/eta/agent/voice/EtaVoiceInteractionSession.kt:47
- InlinedApi · app/src/main/kotlin/io/github/mangi/eta/ui/app/LocalNetworkPermissionUi.kt:71
- InlinedApi · app/src/main/kotlin/io/github/mangi/eta/agent/mcp/server/McpServerForegroundService.kt:64
- InlinedApi · app/src/main/kotlin/io/github/mangi/eta/agent/device/adb/WirelessAdbService.kt:203
- LocalContextResourcesRead · app/src/main/kotlin/io/github/mangi/eta/ui/screens/browser/BrowserLiveCanvas.kt:198
- LocalContextResourcesRead · app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopFileReferenceDialog.kt:33
- LocalContextResourcesRead · app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ProviderModelsTab.kt:589
- LocalContextResourcesRead · app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ProviderModelsTab.kt:628
- StaticFieldLeak · app/src/main/kotlin/io/github/mangi/eta/hook/system/AssistantManager.kt:30
- StaticFieldLeak · app/src/main/kotlin/io/github/mangi/eta/hook/system/AssistantManager.kt:71
- StaticFieldLeak · app/src/main/java/com/eta/shadow/Boot.java:37
- StaticFieldLeak · app/src/main/kotlin/io/github/mangi/eta/data/repository/CharacterRepository.kt:39
- StaticFieldLeak · app/src/main/kotlin/io/github/mangi/eta/data/repository/CharacterRepository.kt:43
- StaticFieldLeak · app/src/main/kotlin/io/github/mangi/eta/agent/skill/SkillRuntime.kt:685
- StaticFieldLeak · app/src/main/kotlin/io/github/mangi/eta/agent/voice/SpeechAudioLease.kt:75
