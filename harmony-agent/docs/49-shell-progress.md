# 49 外壳和设置

| 安卓文件 | 缺口 | 提交 | 场景 | 还差什么 |
| --- | --- | --- | --- | --- |
| layout/AdaptiveWorkspace.kt、app/AgentAppRoot.kt 的宽屏分类入口 | 左栏可用分类 4→9，前一文件扫描 0→0 | 0a1ec0d01 | shell49-settings-unfolded | 18 处分类图标与文字偏差最高 0.5dp。右侧说明、AgentAppRoot 其他入口另计 |
| screens/settings/AppearanceColorSection.kt | 28→0 | 65b538422 | shell49-appearance-colors、shell48-appearance-in-app | 411×896dp 下 11 个色块、5 个流光条位置与大小最大误差 0.5dp。真机壁纸取色和冷启动待验 |
