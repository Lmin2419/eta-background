# 原生验收场景

在 GitHub 云端开一次性的公开 OpenHarmony 模拟器，装上真的安装包，按场景点 PANG，用完销毁。

**状态：用户 2026-12-31 同意别的 agent 也在云端跑它。能不能拿它勾清单，用户还没定，先不要勾。**

## 怎么跑、怎么看

| 分支 | 什么时候跑 | 跑什么 |
| --- | --- | --- |
| `harmony/pang`、`harmony/pang-claude` | 每次推送（只改文档不跑） | 全部场景，14 台，约 50 分钟 |
| `harmony/pang-41-<线>` | 最后一条提交说明里写了 `[native]` | 只跑这一线，3 台 |
| `harmony/pang-41-base` | 同上 | 全部场景，14 台 |

- 同一条分支再推一次，会顶掉正在跑的那一轮。等结果时先别推，或只推文档。子分支没写 `[native]` 的推送不会顶掉它。
- 一次推送改了三百多个文件时，GitHub 可能不触发，也可能迟到。合并大改动后看一眼有没有跑起来，没有就再推一个小提交。
- 结果在 `native-report`：`summary.md` 是总表，`native-part-*/scenes/<场景>/` 里有 `没走通.jpeg`、`没走通-界面.txt` 和 `没走通-日志.txt`。先看图再下结论。
- 云端同时能跑的机器有限，几条子分支不要一起写 `[native]`，会把预览检查堵住。先在子分支跑自己那一线，合回主线再跑全部。
- 没走通先分清是应用的错还是场景的错。不改松断言，不跳过，不加大等待时间来遮住毛病。
- 截图会让应用以为用户截了屏。验收包平时不响应，专门检查的场景在顶层写 `"shotPrompt": true`。
- `harmony-trial.yml`（试一试、手机操作）仍只在 `harmony/pang-claude` 上跑。

## 它做什么、不做什么

- 界面树由 PANG 自己写出来。长按菜单开在另一个小窗里，这时改用系统的 `uitest dumpLayout` 读一次：最前的窗口不是 PANG 就停手，是 PANG 也只留它自己的小窗，别的内容不存。
- PANG 不在最前面就停手，不点系统设置和别的应用。
- 不登录账号，没有真实密钥和用户数据；模拟器关在只有回环的网络里，模型是旁边的假服务 `model_server.py`。
- 只给一次性工程副本加入示例模型、试画服务和界面树。test_native.py 检查这些入口没有进入产品代码，验收安装包与交付包不同。
- 会用 shell 清空、重启模拟器里 PANG 自己的数据，并截整个屏幕。
- 会打开系统设置的是另一条 `harmony-trial.yml`，和这里无关。

## 场景怎么写

写法和 `tests/ui` 一样。只在模拟器里跑的放 `tests/device/<线>/`。多出来的写法：

- `{"restart": true}` 杀掉进程重开，数据留着
- `{"homeWant":"tasks"}` 在当前应用内接收系统启动事件。只向 PANG 发送四种固定样本，tasks 和 new_chat 为启动参数，share 和 empty 为 OpenHarmony 文本分享和空分享。它不点桌面或分享面板，不能验证华为 ShareKit 的文件授权。预览夹具需要在设备打开正式首页时，场景顶层加 `"devicePage":"pages/Index"`。
- `{"background": 20}` 回桌面待 20 秒再回来
- `"only": "device"` 只在模拟器里断言，`"only": "preview"` 只在预览里断言：两边本来就不同的地方（比如预览没有文件选择器）各写一句，不能拿来绕开没过的步骤
- 预览里会话、回合的编号固定是 `c1`、`r2`，真的安装包是随机编号；选择器方括号里的这两处会自动对上
- 场景顶层 `"reasoningModel": true` 仅为正式首页的示例模型声明可关闭的低、中、高思考档。独立预览宿主需同时指定 `"devicePage": "pages/Index"`，冷启动继续读已保存的设置。
- 场景 98 的 `"syntheticProfileKeys": true` 只用于独立测试安装，从正式首页进入设置。在首次空白安装中生成两个仅本次会话使用的临时值，第二个超过 ASSET 的 1024 字节写入限制。测试只点开关、保存和取消，既不传入具体值，也不连接模型。重启时不再预置任何值，检查保存成功的项目能恢复，保存失败的项目保持空白。
- `chat49-file-preview`、`chat49-file-full` 和 `device-chat-workspace-draft` 的 `"sampleDocument": true` 只在独立测试包首次空白安装时放入 14 行示例文档 `Notes.md`，走正式首页和真实工作区读取。重启不补文件。复核出错用 `chat49-review`，读取不存在的文件并手动重试。
- `model49-catalog-empty` 模拟带着最近一次缓存升级。全新测试安装首次启动时，把原版 `models-dev-api.json` 原封不动写入该测试包的目录缓存。正式首页必须读出「本地缓存目录」和 173 家，重启不再写缓存。预览使用同一份原版资源。
- `device-model51-bundled-catalog` 不预置缓存或示例模型。离线打开全新安装，正式应用从两份随包资源组合出安卓同版的 186 家。搜索、取消、选择和重开动作与旧缓存场景相同，重开前后都要求看到完整的思考档位。联网刷新后的实时目录会变化，不能代替这里的离线检查。
- 场景顶层 `"trialImages": true` 只在正式首页初装试画场景有效。图片服务按次返回拒绝、截断的 PNG、黑色和白色像素。手动输入的 galleryexample 是这个本机示例专用的固定文字。重启后不再注入响应，图片和索引全部由应用自己处理。
- 场景顶层 `"seed": false` 空白安装，不放示例模型

结果表分两种：**整机**从真的首页点进去；**部件**是单独一块预览页，不能算功能完成。

## 图表文件验收

仅 tests/device/data/chart-save.json 使用 trialArtifact。首页发送示例请求后，第一次保存模拟拒绝，第二次只给出独立装包内部地址。由应用生成并保存图表，expectTrialChart 检查拒绝前后未写入、保存后的 PNG 分块以及重开后内容不变。报告保留 exported-chart.png。系统选取目录、授权与分享仍要在手机上手工核对。

## 第 52 轮新增样本

下表仅用于脚本构建的一次性安装包。按脚本里登记的名称和入口运行，使用本地样本。杀进程重开时不重新写入业务数据。

| 场景 | 提供的本地输入 | 仍由应用完成的操作 |
| --- | --- | --- |
| 64、87、91 和 device-chat52-search-failure | 只对两种固定查询返回天气 RSS 或连续两次 503 | 解析、切换查询来源、显示成功与失败的步数、保存和重开 |
| device-chat52-stop-en 和 device-chat52-stop-tool-en | trialLocale 选择英文，模型在部分正文后等待 | 从首页按停止，分别核对正文和结果卡片。重开时仍应只出现一次 Stopped |
| library49-subagent-in-app | 模型请求派生只读分身，分别查询预报、请求只读工具范围外的写入、等待更新 | 启动、拒绝写入、生成实时报告、停止和读取历史 |
| chat49-paths、chat49-photos、data49-image-omission、tools49-skill-share | trialPicker 提供测试目录、图片或技能包 | 读取文件、添加附件、保存、重新打开或核对错误 |
| library49-character 四条 | trialRole 提供角色卡、头像或接收实际分享链接 | 从正式首页处理已有角色，导入、删除、保存、读取和生成链接 |
| media49-account-voices-in-app、media49-browser-receipts-in-app | mediaSample 提供分页目录、空列表、拒绝响应或空白页上的输入框 | 请求、保存、确认输入和生成操作回执 |
| device-media53-browser-narrow | 只在正式首页首次启动启用 refresh。副本为 first.example 和 again.example 返回本地正文，其他请求拒绝。第一页只在浏览器报告 reload 时跳到第二页 | 打开、加载回调、菜单禁用和启用、实际刷新、关闭页面、空地址报错和重开 |
| task49-health、task49-preset-editor、task49-update | trialTask 提供系统通知设置返回、拒绝授权或本机更新服务 | 实际请求权限、刷新、处理拒绝、保存任务或比较版本 |
| task49-storage、task49-storage-dark | trialTask 首次写入独立的文件和记录 | 分类计量、取消、清理。expectStorageFiles 另查文件长度及应删除的文件是否消失 |

现场验收时需另用真实的照片、目录、系统分享和通知授权面板。模拟器的执行器不代用户点击这些窗口。
