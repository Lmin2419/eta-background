# 48 号逐页对图

## 复跑

在隔离的 Linux Previewer 环境中先按 45 号运行原有预览，保留本次编译目录。额外需要 Pillow 10.1 以上、g++ 和 Xvfb。指定 Android 解压图目录和一个新输出目录。和 run.sh 一样使用预览器专用 /data，不能和别的预览共用这个目录。

```bash
bash scripts/ui-preview/review.sh "$ANDROID_SHOTS" dist/visual-1
REVIEW_FIXTURE=PangMemoryInAppPreview bash scripts/ui-preview/review.sh "$ANDROID_SHOTS" dist/visual-memory
REVIEW_FIXTURE=PangCharacterOriginalLayoutPreview bash scripts/ui-preview/review.sh "$ANDROID_SHOTS" dist/visual-character
python3 scripts/ui-preview/compare-pages.py "$ANDROID_SHOTS" dist/visual-1/screens dist/pairs
```

- 附加采集器走界面点击，记录每页末帧、控件树、各模式路径结果 review.json 和预览器实际送达的帧。SDK 可能合并帧，不能据此声称真机每帧都稳定。REVIEW_GROUPS 可指定调用的入口组，例如 Models,Conversation,Tools。它不影响原有场景。
- 按 320 dpi 设置外屏 600×1540、内屏 1560×1800、深色和大字 822×1792。仅附加采集的大字进程在首次 vsync 调用 ArkUI 的 SetFontScale(2.0)，未收到确认则报错。不会加载到原测试、设备或应用中。
- pairs/index.csv 每页列四种。exact 表示有该后缀的安卓图，reference-only 是其他条件下的参照，no-reference 和 no-capture 分别表示缺安卓图和缺鸿蒙图。拼图保留全幅，不拉伸。图片存在不等于审阅通过。页面及状态的四项均需人工核对。
