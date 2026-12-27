# dsh-bridge：把电脑上的 DeepSeek Harness 同步到 PANG

`dsh-bridge` 是一个 DeepSeek Harness（DSH）插件。它运行在电脑上的 DSH 进程里，直接调用 DSH 自己的会话服务，然后在 `127.0.0.1:7788` 上提供一条 WebSocket 连接。手机上的 PANG 通过你的公网服务器（frp 中转）连到这里。

```
PANG ──wss──▶ 服务器 nginx(:8443, TLS) ──▶ frps ══隧道══ frpc ──▶ 127.0.0.1:7788 dsh-bridge（DSH 进程内）
```

- **会话由桌面执行**：Agent、模型、工具、MCP、Skills 都跑在电脑上，手机只负责查看和发送指令，能力和桌面完全一致。
- **同步快**：全程一条长连接。模型输出的 token 约每 30ms 合并推送一次；断线重连后按序号只补缺失的差量；手机网络切换时立即重连。
- **审批**：工具需要授权时，手机和桌面网页会同时收到；任意一边先回答就生效，另一边的提示自动撤回。
- **能看能管（0.8.0、0.9.0）**：工具详情和全文、整轮改动、推荐卡、工具返回的图片；手机上能切权限预设（完全访问要二次确认）、开关计划模式、设定和暂停目标、看和停后台任务、新建会话时选 Agent 预设。
- **已读同步（0.9.0，DSH 0.2.3）**：未读标记和桌面侧栏是同一份，手机上打开就算看过，也能手动标未读。
- **桌面工作台（1.0.0，DSH 0.2.3）**：在手机上管电脑的定时任务（新建、改、暂停、立即执行、删除、看投递记录），看 Agent Team 看板并开关团队，浏览和预览会话工作区里的文件，看上下文由系统提示、工具、消息各占多少，看每一轮的耗时和 token 账本。
- **DSH 0.2.1 兼容（1.0.1）**：在 DSH 0.2.1-rc.2 上实测。工作区文件改由插件自己找会话的工作区根目录，搜索改用 `@` 文件索引；定时任务按 0.2.1 的「会话提醒」处理——只能投到已有会话，可以新建、改、删、看投递记录，没有「立即执行」和「暂停」（手机上相应按钮会藏起来）；每轮耗时账本改用旧的分页接口，打开会话后可看。Agent Team、已读同步、推荐卡在 0.2.1 上没有，手机上不显示入口。
- **支持 DSH 0.4（1.1.5）**：0.4 换了取工作区路径和列文件的办法，旧插件在 0.4 上看不到工作区、打不开文件。现在 0.2.1 到 0.4.0-rc.1 都能用。电脑上的 DSH 还是 0.3 或更早的，不更新也不影响使用。
- **删掉鸿蒙调试转接（1.1.4）**：1.1.3 里给鸿蒙调试通道搬数据的入口拿掉了，其余不变。不更新也不影响使用。
- **工作区搬了位置也能新建对话（1.1.2）**：文件夹从一个盘挪到另一个盘后，电脑上登记的还是旧位置，DSH 会先把对话建好，再在挂进工作区那一步报错；以前手机只看到报错，再点一次又多建一个。现在插件直接把已经建好的对话交给手机打开，新位置在电脑上另有登记时顺手挂进去，没有就留在未分组。想从根上解决，在电脑 DSH 里重新「添加工作区」指到新位置，再删掉旧的。
- **分支不再带着上游转圈（1.1.1）**：电脑上「分支」出来的会话也记着它是从哪个会话分出来的，1.1.0 把这层关系当成了子代理，分支在跑时它上游的会话一路都显示运行中。现在只有真正的子代理才算进上级会话的「子代理还在跑」，分支是独立的会话，手机上照常列出、单独转圈、单独提醒。
- **子代理还在跑就算运行中（1.1.0）**：会话这一轮已经结束、派出去的子代理还在后台干活时，电脑上一直在转圈，手机以前却显示「已停」。现在插件把还在跑的子代理数随状态一起推给手机（孙代理也算），手机列表、会话页、电脑任务通知都按运行中显示，也不提前弹「已完成」；子代理全部停下、会话把结果收完才算做完。会话自己空着时手机照样能发消息。

协议细节见 [PROTOCOL.md](PROTOCOL.md)。

## 通道（0.5.0 起）

插件启动时会拉起 `~/.dsh-bridge/bin/frpc`（Windows 为 `frpc.exe`，配置 `~/.dsh-bridge/frpc.toml`，由 `deploy/desktop/setup-frpc.*` 写入），关闭插件或退出 DSH 时停止；frpc 异常退出会自动重启（间隔逐渐拉长）。所以只有 DSH 开着时手机才能连上。旧版注册的开机自启任务由安装脚本删除。

## 1. 电脑：安装插件（DSH 桌面版）

插件运行在 DeepSeek Harness 桌面版自己的进程里，读到的会话、工作区、归档与桌面侧栏完全一致。桌面版的插件只能在应用**完全退出**时修改（从任务栏托盘退出，关窗口不算）。

**Windows**（在仓库目录执行）：

```powershell
git clone -b claude/deepseek-mobile-sync-j54ub0 https://github.com/Lmin2419/eta-background.git
powershell -ExecutionPolicy Bypass -File eta-background\deploy\desktop\install-plugin.ps1 -Start
```

脚本会：确认桌面版 profile（`~/.dsh/profiles/desktop`）已初始化；找到桌面版自带的 `dsh` 命令（`…\resources\runtime\cli\bin\dsh.cmd`）；检查桌面版已退出、7788 端口没有被旧的 `dsh web` 占用；以链接方式安装插件；`-Start` 时启动桌面版并等到健康检查通过。桌面版或旧进程仍在运行时加 `-Force` 直接结束它们。

**macOS**：`bash eta-background/deploy/desktop/install-plugin.sh`

也可以手动安装：桌面版 → 侧栏「插件」→「安装第三方插件」→ 填 `dsh-bridge` 目录的绝对路径。

验证：`curl http://127.0.0.1:7788/v1/health`（Windows PowerShell 里写 `curl.exe`）应返回 `{"ok":true,"protocol":1,"version":"1.1.5","runtime":"desktop","dsh":{"version":"…","api":[…]},"tunnel":{"state":"connected",…}}`。`tunnel` 是插件管理的 frpc 通道状态（`connected` 已连上服务器、`starting`、`error`、`absent` 表示这台电脑没配置 frpc）。`dsh.api` 列出这个 DSH 版本提供的会话接口；插件同时支持 DSH 0.2.1、0.2.2 和 0.2.3，缺少的接口自动换用替代接口。`runtime` 为 `node` 说明回应来自另外启动的 `dsh` 进程，而不是桌面版。

### 总开关

桌面版侧栏「插件」→ dsh-bridge 的开关就是电脑端的总开关：关掉后插件不再监听，手机连不上；打开后恢复。手机端另有自己的开关（设置 → 电脑）。

### 更新插件

插件以链接方式安装，更新只需拉取代码后重启桌面版。新版插件目前只在开发分支上（默认分支 `main` 上还是 0.6.1，在那里 `git pull` 拿不到新版），所以写明分支：

```sh
cd eta-background
git fetch origin claude/deepseek-mobile-sync-j54ub0
git checkout -B claude/deepseek-mobile-sync-j54ub0 FETCH_HEAD
# 从托盘完全退出 DeepSeek Harness，再打开
curl http://127.0.0.1:7788/v1/health   # version 应为新版本
```

### 只用网页版（dsh web）时

```sh
dsh plugin --profile web add ./eta-background/dsh-bridge
dsh web
```

不要同时运行装了插件的 `dsh web` 和桌面版：两边会抢 7788 端口，而且是两个独立进程，手机看到的会话会不全。

### 其他说明

- token 保存在 `~/.dsh-bridge/token`（文件权限 600）。使用部署脚本时，脚本会写入服务器生成的 token；不使用脚本时，插件首次启动会自动生成一个随机 token。
- 也可以用环境变量 `DSH_BRIDGE_TOKEN` 指定 token，或在 profile 的 `cordis.patch.yml` 里改监听端口：

```yaml
- id: dsh-bridge
  name: dsh-bridge
  config:
    host: 127.0.0.1
    port: 7788
```

## 2. 服务器、电脑 frpc 与手机配对

用一键脚本完成，步骤见 [deploy/README.md](../deploy/README.md)：

1. 服务器：`sudo bash deploy/server/setup.sh`，会安装 frps 和 nginx（自签证书），并打印配对信息；
2. 电脑：`bash deploy/desktop/setup-frpc.sh 'pxd://…'`（Windows 用 `setup-frpc.ps1`），会安装 frpc 并写入 token；
3. 手机：设置 → 电脑 → 粘贴 `pxp://` 配对码。

App 内置了中转服务器 `8.163.249.159:8443`。配对码里带有证书指纹，App 只信任这一把公钥，因此服务器只有 IP、使用自签证书也能安全连接。

### 有域名时（可选）

服务器有域名时，也可以用 Caddy 自动申请公网证书，代替自签证书：

```caddyfile
desk.example.com {
    reverse_proxy 127.0.0.1:17788
}
```

frps 和 frpc 的配置与脚本生成的相同。手机端在「手动填写」里输入 `https://desk.example.com` 和 token 即可，不需要证书指纹。

## 安全说明

这条连接能让电脑执行命令，等同于远程 shell，请注意：

- 插件只监听 `127.0.0.1`，外部访问必须经过 frp 和 Caddy；
- 手机到服务器全程走 WSS，App 按配对码里的指纹固定服务器公钥；frpc 到 frps 之间强制 TLS，frps 映射的端口只绑定在服务器本机；
- token 长度 43 字符（256 位随机数），比较时使用常量时间算法，错误 token 会被记录；
- 想更换 token 和证书：在服务器上执行 `sudo bash setup.sh --rotate`，然后重新配对电脑和手机。

## 开发

```sh
cd dsh-bridge
npm test        # node --test，72 个用例
```

`lib/translate.js` 把 DSH 会话事件转换成手机端使用的条目；`lib/bridge.js` 负责连接、订阅与审批；`lib/ws.js` 是一个最小的 RFC 6455 服务端实现。
