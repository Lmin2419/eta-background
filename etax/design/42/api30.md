# 42 号附表：在安卓 11 上没有的接口

2026-12-26 在提交 `c581a5ce` 上把 `minSdk` 从 33 改成 30、放行模糊库后跑 `:app:lintDebug` 得到。行号按那一次提交。改的时候重新跑一遍，以新结果为准。

同一次还有 9 条 `UnusedAttribute`（清单和小组件里的新属性，旧系统会忽略），用 `tools:targetApi` 标一下即可。

## 会直接崩的（NewApi，140 处，50 个文件）

| 文件 | 要的版本 · 接口（行） |
| --- | --- |
| `agent/accessibility/AgentAccessibilityService.kt` | 31 · `SurroundingText.getSelectionEnd`（1106, 1107）；31 · `SurroundingText.getSelectionStart`（1106, 1107）；31 · `SurroundingText.getText`（1107, 1113）；33 · `AccessibilityNodeInfo.getUniqueId`（421, 1795, 1806, 2042, 2528, 2568, 2592, 2685）；33 · `AccessibilityRecord.getSource`（401）；33 · `AccessibilityService.getInputMethod`（1093）；33 · `InputMethod`（1072）；33 · `InputMethod.AccessibilityInputConnection.commitText`（1111）；33 · `InputMethod.AccessibilityInputConnection.deleteSurroundingText`（1105）；33 · `InputMethod.AccessibilityInputConnection.getSurroundingText`（1103, 1113）；33 · `InputMethod.AccessibilityInputConnection.performContextMenuAction`（1104）；33 · `InputMethod.AccessibilityInputConnection.performEditorAction`（1124）；33 · `InputMethod.AccessibilityInputConnection.sendKeyEvent`（1125）；33 · `InputMethod.getCurrentInputConnection`（1096）；33 · `InputMethod.getCurrentInputEditorInfo`（1094）；33 · `InputMethod.getCurrentInputStarted`（1093） |
| `agent/voice/EtaSpeechInput.kt` | 33 · `RecognitionSupport.getInstalledOnDeviceLanguages`（40）；33 · `RecognitionSupport.getOnlineLanguages`（40）；33 · `RecognitionSupport.getPendingOnDeviceLanguages`（43）；33 · `RecognitionSupport.getSupportedOnDeviceLanguages`（44）；33 · `RecognitionSupportCallback`（201）；33 · `SpeechRecognizer.checkRecognitionSupport`（201）；33 · `SpeechRecognizer.triggerModelDownload`（245） |
| `agent/runtime/AgentRuntimeWire.kt` | 33 · `Bundle.getParcelable`（420, 453）；33 · `Bundle.getParcelableArrayList`（419, 452, 567, 682, 703） |
| `data/repository/LanguageSettingsRepository.kt` | 33 · `LocaleConfig`（16）；33 · `LocaleConfig.getSupportedLocales`（16）；33 · `LocaleManager`（13）；33 · `LocaleManager.getApplicationLocales`（29, 37）；33 · `LocaleManager.setApplicationLocales`（38） |
| `agent/voice/EtaAssistantOverlayService.kt` | 31 · `AudioManager.addOnModeChangedListener`（595）；31 · `AudioManager.removeOnModeChangedListener`（972）；33 · `OnBackInvokedDispatcher.registerOnBackInvokedCallback`（630）；33 · `OnBackInvokedDispatcher.unregisterOnBackInvokedCallback`（644）；33 · `ValueAnimator.getDurationScale`（1059）；33 · `View.findOnBackInvokedDispatcher`（624） |
| `agent/voice/SystemSpeechRecognizer.kt` | 31 · `SpeechRecognizer.createOnDeviceSpeechRecognizer`（49）；31 · `SpeechRecognizer.isOnDeviceRecognitionAvailable`（58）；33 · `PackageManager.ResolveInfoFlags.of`（68, 81）；33 · `PackageManager.queryIntentActivities`（79）；33 · `PackageManager.queryIntentServices`（66） |
| `agent/runtime/AgentRuntimeService.kt` | 31 · `Display.getRoundedCorner`（2024）；31 · `RoundedCorner.getRadius`（2024）；33 · `OnBackInvokedDispatcher.registerOnBackInvokedCallback`（1855）；33 · `OnBackInvokedDispatcher.unregisterOnBackInvokedCallback`（1862）；33 · `View.findOnBackInvokedDispatcher`（1849） |
| `agent/overlay/TaskIsland.kt` | 31 · `View.getRootSurfaceControl`（445, 448）；33 · `AttachedSurfaceControl.setTouchableRegion`（445, 448） |
| `agent/remote/DesktopLinkService.kt` | 31 · `Display.getRoundedCorner`（447）；31 · `Notification.Action.Builder.setAuthenticationRequired`（302）；31 · `Notification.Builder.setForegroundServiceBehavior`（311）；31 · `RoundedCorner.getRadius`（447） |
| `hook/system/AccessibilityServiceEnforcer.kt` | 33 · `PackageManager.ApplicationInfoFlags.of`（768）；33 · `PackageManager.ComponentInfoFlags.of`（741）；33 · `PackageManager.getApplicationInfo`（766）；33 · `PackageManager.getServiceInfo`（739） |
| `agent/device/adb/Ed25519Point.kt` | 33 · `BigInteger.TWO`（60, 62, 63） |
| `agent/phone/PhoneProviderAccess.kt` | 31 · `AttributionSource.Builder`（70）；31 · `AttributionSource.Builder.build`（70）；31 · `AttributionSource.Builder.setPackageName`（70） |
| `agent/runtime/AgentWireText.kt` | 33 · `Bundle.getParcelable`（40, 70, 84） |
| `agent/voice/SystemSpeechProbe.kt` | 31 · `SpeechRecognizer.isOnDeviceRecognitionAvailable`（98）；33 · `PackageManager.ResolveInfoFlags.of`（174）；33 · `PackageManager.queryIntentActivities`（172） |
| `res/values-night/styles.xml` | 31 · `android:windowSplashScreenAnimatedIcon`（9）；31 · `android:windowSplashScreenAnimationDuration`（10）；31 · `android:windowSplashScreenBackground`（8） |
| `res/values/styles.xml` | 31 · `android:windowSplashScreenAnimatedIcon`（9）；31 · `android:windowSplashScreenAnimationDuration`（10）；31 · `android:windowSplashScreenBackground`（8） |
| `agent/overlay/AgentHapticFeedback.kt` | 31 · `VibratorManager`（45）；31 · `VibratorManager.getDefaultVibrator`（46） |
| `agent/runtime/AgentExecutionService.kt` | 31 · `Notification.Action.Builder.setAuthenticationRequired`（903, 953） |
| `agent/tool/AgentLocalTools.kt` | 33 · `PackageManager.ResolveInfoFlags.of`（1161）；33 · `PackageManager.queryIntentActivities`（1159） |
| `agent/tool/AgentPersonalContextTools.kt` | 33 · `PackageManager.ApplicationInfoFlags.of`（161）；33 · `PackageManager.getApplicationInfo`（161） |
| `agent/tool/AppInspectionTool.kt` | 33 · `PackageManager.PackageInfoFlags.of`（27）；33 · `PackageManager.getPackageInfo`（27） |
| `agent/tool/DeviceStateMutations.kt` | 33 · `PackageManager.ApplicationInfoFlags.of`（135）；33 · `PackageManager.getApplicationInfo`（135） |
| `agent/voice/EtaRecognitionService.kt` | 33 · `RecognitionService.Callback.endOfSegmentedSession`（119）；33 · `RecognitionService.Callback.segmentResults`（115） |
| `core/DexKitNativeLibraryFile.kt` | 33 · `InputStream.readNBytes`（19, 29） |
| `data/db/ChunkMaintenance.kt` | 31 · `JobParameters.getStopReason`（99, 100） |
| `agent/device/adb/AdbTls.kt` | 31 · `SSLSockets.exportKeyingMaterial`（22） |
| `agent/overlay/CameraHole.kt` | 31 · `DisplayCutout.getCutoutPath`（73） |
| `agent/phone/PhoneCommandMain.kt` | 33 · `InputStream.readNBytes`（19） |
| `agent/project/ProjectRunContext.kt` | 33 · `InputStream.readNBytes`（190） |
| `agent/remote/DesktopReminders.kt` | 31 · `Notification.Action.Builder.setAuthenticationRequired`（141） |
| `agent/runtime/StartupTrace.kt` | 33 · `Process.getStartRequestedUptimeMillis`（93） |
| `agent/scheduler/ScheduledTaskAlarmScheduler.kt` | 31 · `AlarmManager.canScheduleExactAlarms`（38） |
| `agent/scheduler/ScheduledTaskEvents.kt` | 33 · `Intent.getParcelableExtra`（206） |
| `agent/scheduler/ScheduledTaskHealthChecker.kt` | 31 · `AlarmManager.canScheduleExactAlarms`（36） |
| `agent/voice/EtaVoiceInteractionSession.kt` | 33 · `Bundle.getParcelableArrayList`（47） |
| `agent/voice/SpeechPcmOutput.kt` | 31 · `AudioTrack.setStartThresholdInFrames`（64） |
| `assistant/NativeAssistantRootMain.kt` | 33 · `InputStream.readNBytes`（29） |
| `core/ColorOsMemoryDatabaseFormat.kt` | 33 · `InputStream.readNBytes`（8） |
| `data/importer/ExternalChatReader.kt` | 33 · `InputStream.readNBytes`（57） |
| `data/library/LibraryIndex.kt` | 33 · `InputStream.readNBytes`（170） |
| `data/repository/CommonTaskRepository.kt` | 33 · `InputStream.readNBytes`（88） |
| `hook/colordirect/ColorDirectHooks.kt` | 33 · `Intent.getParcelableExtra`（165） |
| `ui/MainActivity.kt` | 31 · `UiModeManager.setApplicationNightMode`（253） |
| `ui/NativeAssistantPreference.kt` | 33 · `StatusBarManager.requestAddTileService`（517） |
| `ui/app/PermissionHealthStore.kt` | 31 · `AlarmManager.canScheduleExactAlarms`（67） |
| `ui/components/LanguagePreference.kt` | 33 · `LocaleList.matchesLanguageAndScript`（55） |
| `ui/export/LongImageGallerySave.kt` | 33 · `InputStream.readNBytes`（74） |
| `ui/layout/EtaTabletop.kt` | 31 · `Context.createWindowContext`（26） |
| `ui/screens/permissions/EngineSmokeReportPreference.kt` | 33 · `InputStream.readNBytes`（33） |
| `ui/voice/SpeechRecognitionScreen.kt` | 31 · `SpeechRecognizer.isOnDeviceRecognitionAvailable`（290） |

## 不崩但可能不生效的（InlinedApi，44 处，21 个文件）

常量编进了包里，旧系统不认识就当没有。逐个看要不要换做法。

| 文件 | 要的版本 · 接口（行） |
| --- | --- |
| `agent/voice/EtaSpeechInput.kt` | 31 · `SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED`（371）；31 · `SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE`（209, 212, 372）；31 · `SpeechRecognizer.ERROR_SERVER_DISCONNECTED`（145, 368）；33 · `SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT`（373） |
| `agent/remote/DesktopLinkService.kt` | 31 · `Notification.FOREGROUND_SERVICE_IMMEDIATE`（311）；31 · `RoundedCorner.POSITION_BOTTOM_LEFT`（452）；31 · `RoundedCorner.POSITION_BOTTOM_RIGHT`（451）；31 · `RoundedCorner.POSITION_TOP_LEFT`（449）；31 · `RoundedCorner.POSITION_TOP_RIGHT`（450）；34 · `ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE`（186） |
| `agent/runtime/AgentRuntimeService.kt` | 31 · `RoundedCorner.POSITION_BOTTOM_LEFT`（2029）；31 · `RoundedCorner.POSITION_BOTTOM_RIGHT`（2028）；31 · `RoundedCorner.POSITION_TOP_LEFT`（2026）；31 · `RoundedCorner.POSITION_TOP_RIGHT`（2027）；33 · `Context.RECEIVER_NOT_EXPORTED`（224）；33 · `OnBackInvokedDispatcher.PRIORITY_OVERLAY`（1855） |
| `hook/system/AccessibilityServiceEnforcer.kt` | 33 · `Context.RECEIVER_EXPORTED`（157）；33 · `Context.RECEIVER_NOT_EXPORTED`（207, 242） |
| `agent/accessibility/AgentAccessibilityService.kt` | 33 · `ClipDescription.EXTRA_IS_SENSITIVE`（999） |
| `agent/voice/EtaVoiceInteractionSession.kt` | 33 · `Context.RECEIVER_NOT_EXPORTED`（36）；35 · `VoiceInteractionSession.KEY_FOREGROUND_ACTIVITIES`（47） |
| `data/db/ChunkMaintenance.kt` | 31 · `JobParameters.STOP_REASON_CONSTRAINT_CHARGING`（99）；31 · `JobParameters.STOP_REASON_CONSTRAINT_DEVICE_IDLE`（100） |
| `ui/NativeAssistantPreference.kt` | 33 · `StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED`（520）；33 · `StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED`（521） |
| `ui/screens/mcp/McpServerHostScreen.kt` | 33 · `ClipDescription.EXTRA_IS_SENSITIVE`（158） |
| `agent/device/adb/WirelessAdbService.kt` | 34 · `ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE`（203） |
| `agent/mcp/server/McpServerForegroundService.kt` | 34 · `ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE`（64） |
| `agent/overlay/AgentHapticFeedback.kt` | 31 · `VibrationEffect.Composition.PRIMITIVE_LOW_TICK`（27） |
| `agent/scheduler/ScheduledTaskHealthChecker.kt` | 31 · `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM`（52） |
| `agent/voice/EtaAssistantOverlayService.kt` | 33 · `OnBackInvokedDispatcher.PRIORITY_OVERLAY`（631） |
| `agent/voice/SpeechAudioLease.kt` | 33 · `Context.RECEIVER_NOT_EXPORTED`（46） |
| `agent/voice/SpeechInputController.kt` | 31 · `SpeechRecognizer.ERROR_SERVER_DISCONNECTED`（244） |
| `agent/voice/VoiceInterrupt.kt` | 31 · `AudioDeviceInfo.TYPE_BLE_HEADSET`（135） |
| `core/AssistantContextFlags.kt` | 37 · `VoiceInteractionSession.SHOW_WITH_ASSIST_STRUCTURE_SCREEN_CONTENT`（9） |
| `ui/app/EtaRefreshRate.kt` | 31 · `FrameMetrics.GPU_DURATION`（98） |
| `ui/app/ExecutionNotificationPermission.kt` | 33 · `Manifest.permission.POST_NOTIFICATIONS`（26） |
| `ui/app/LocalNetworkPermissionUi.kt` | 37 · `Manifest.permission.ACCESS_LOCAL_NETWORK`（71） |
