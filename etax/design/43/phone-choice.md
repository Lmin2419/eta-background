# 1.1 手机系统选择

手机任务第一行、运行提示的「胶囊放在」上方、权限页、上手引导共用同一份选择。设置能搜到「安卓手机」「卓易通」。两个位置选项各有示意图，手动选择放在状态栏下面时，切换系统仍尊重这个选择。

- 首次打开在应用内询问，不需要悬浮窗权限。明确是鸿蒙时预选鸿蒙，拿不准时沿用安卓默认值，普通安卓不弹。点任一项就保存，关掉不保存。旧版只见过问题但没有回答的人也能在升级后选一次。任务悬浮窗仍保留旧版误选安卓时的一次提醒。新版从任何入口选过后都不再问。
- 沿用本机的 `phone_system`，取值优先于识别结果。两个任务服务已有对这个键的监听，不要重启任务。应用内备份逐项导出，不包含这份偏好。系统备份、设备间迁移均已排除 `sharedpref`，无需迁移或清空已有选择。
- 旧的悬浮窗测试按「是，鸿蒙」「不是」点按钮。两个入口现在用完整的系统名，只更新了找按钮的文案，并补查任务里问过后启动时不重复问。
- 三语与接线检查通过。单测和截图随块 1 汇总，覆盖安装与卓易通真机没验过。

改动涉及 [设置分类](../../../app/src/main/kotlin/io/github/mangi/eta/ui/SettingsCategory.kt)、[首次打开](../../../app/src/main/kotlin/io/github/mangi/eta/agent/overlay/PhoneSystemQuestion.kt)、[系统选择](../../../app/src/main/kotlin/io/github/mangi/eta/ui/components/PhoneSystemPicker.kt)、[运行提示](../../../app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/RunIndicatorSettings.kt)。回归见 [首次询问及同步](../../../app/src/test/kotlin/io/github/mangi/eta/agent/overlay/PhoneSystemLaunchTest.kt)、[应用内备份](../../../app/src/test/kotlin/io/github/mangi/eta/data/repository/EtaBackupRepositoryTest.kt)、[系统备份](../../../app/src/main/res/xml/backup_rules.xml)、[换机](../../../app/src/main/res/xml/data_extraction_rules.xml)。
