# D1 冷启动与长对话基准

正式应用的 `app/src/main/baseline-prof.txt` 含四个启动类和四个已知入口的手写 ART 规则，覆盖应用创建、启动页、首帧等待和会话加载。AGP 在发布构建中合并并重写这些规则。真机采样文件可以用下面的采集器生成。

在连接一台 Android 13 或更高版本的 ARM64 测试设备后，于仓库根目录运行：

```powershell
.\gradlew.bat "-Peta.benchmark=true" :macrobenchmark:connectedBenchmarkAndroidTest
```

该选项启用独立的 `io.github.mangi.etax.benchmark` 应用和测试模块。测试使用本地 debug 签名、不可调试的目标进程和独立数据库。准备阶段写入 500 条合成消息，再通过产品现有的会话入口打开记录。测试会检查最后一条消息可见，并检查上翻后该消息已离开视口。

`ChatBenchmark` 分别测量冷启动、冷启动打开长对话和已经打开后的滚动。每项五次，滚动的准备阶段不计入帧耗时。`ChatBaselineProfile` 采集启动、打开会话和滚动的实际 ART 规则。为了在正式构建中再次由 R8 重写，测量变体保留原始类名。两种测试可以分开运行：

```powershell
.\gradlew.bat "-Peta.benchmark=true" "-Pandroid.testInstrumentationRunnerArguments.class=io.github.mangi.eta.measure.ChatBenchmark" :macrobenchmark:connectedBenchmarkAndroidTest
.\gradlew.bat "-Peta.benchmark=true" "-Pandroid.testInstrumentationRunnerArguments.class=io.github.mangi.eta.measure.ChatBaselineProfile" :macrobenchmark:connectedBenchmarkAndroidTest
```

在 `macrobenchmark/build/outputs/connected_android_test_additional_output` 找到生成的 JSON、trace 和 `*-baseline-prof.txt`。将审核过的采样规则放到 `app/src/main/generated/baselineProfiles/baseline-prof.txt`，再运行 `:app:mergeReleaseArtProfile` 核对合并结果。宿主机的 500／1,200 条消息绘制对照见 [长对话测量](../etax/design/validation/long-chat-baseline.md)。
