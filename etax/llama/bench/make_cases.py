#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""22 号方案快手层：自编的离线回放题（不用真机录制）。

每一步写成和手机上「决策录制」（FastStepRecorder）一样的格式：任务、这一步的意图（模仿大模型推理的结尾）、
最近三步、包名、编号表（i/t/d/c/id/b/f）、动作。动作是「大模型」的标准选择，由出题人按常理定；
alt 是同样合理的其它选择（只用来算宽松一致率）。屏幕是照常见 App 的界面结构手写的，不是真机抓的。

用法：python3 make_cases.py > cases.jsonl
"""
import json
import sys

W, H = 1080, 2520


class Screen:
    def __init__(self, pkg):
        self.pkg = pkg
        self.nodes = []
        self.add(c="FrameLayout", b=(0, 0, W, H))

    def add(self, t=None, d=None, c="TextView", id=None, b=None, f=""):
        i = len(self.nodes)
        node = {"i": i}
        if t:
            node["t"] = t
        if d:
            node["d"] = d
        if c:
            node["c"] = c
        if id:
            node["id"] = id
        if b:
            node["b"] = "[%d,%d][%d,%d]" % b
        if f:
            node["f"] = f
        self.nodes.append(node)
        return i

    def box(self, i):
        raw = self.nodes[i].get("b")
        if not raw:
            return None
        nums = [int(x) for x in raw.replace("][", ",").strip("[]").split(",")]
        return nums

    def label(self, i):
        """和 FastStepRecorder.labelOf 一样：自己的文字或描述；没有时用位置在它里面的第一段文字。"""
        node = self.nodes[i]
        own = node.get("t") or node.get("d")
        if own:
            return own
        outer = self.box(i)
        if outer is None:
            return ""
        for other in self.nodes:
            if other is node:
                continue
            text = other.get("t") or other.get("d")
            inner = self.box(other["i"])
            if text and inner and inner[0] >= outer[0] and inner[1] >= outer[1] and inner[2] <= outer[2] and inner[3] <= outer[3]:
                return text
        return ""

    def find(self, text, nth=0):
        hits = [n["i"] for n in self.nodes if n.get("t") == text or n.get("d") == text]
        if len(hits) <= nth:
            raise KeyError(text)
        return hits[nth]


# ---------- 常用部件 ----------

def toolbar(s, title, back="返回", icons=()):
    if back:
        s.add(d=back, c="ImageButton", b=(0, 100, 150, 260), f="c")
    if title:
        s.add(t=title, b=(170 if back else 50, 140, 700, 220))
    x = W - 150 * len(icons)
    for desc in icons:
        s.add(d=desc, c="ImageButton", b=(x, 100, x + 150, 260), f="c")
        x += 150


def rows(s, items, top=280, h=200, bottom=2400, scroll=True):
    """设置类列表：每行可点的容器 + 标题 + 摘要，开关分开点（split）或跟着行走。返回 标题 -> {row, switch}。"""
    if scroll:
        s.add(c="RecyclerView", b=(0, top, W, bottom), f="s")
    out = {}
    y = top
    for item in items:
        if isinstance(item, str):
            item = {"title": item}
        if item.get("header"):
            if y + 100 > bottom:
                break
            s.add(t=item["title"], b=(50, y + 20, 600, y + 80))
            y += 100
            continue
        if y + h > bottom:
            break
        switch = item.get("switch")
        split = bool(switch and item.get("split"))
        right = W - 220 if split else W
        row = s.add(c="LinearLayout", b=(0, y, right, y + h), f="c" + item.get("rf", ""))
        s.add(t=item["title"], b=(60, y + 30, 800, y + 100))
        if item.get("summary"):
            s.add(t=item["summary"], b=(60, y + 105, 900, y + h - 30))
        if item.get("trail"):
            s.add(t=item["trail"], b=(820, y + 30, W - 40, y + 100))
        entry = {"row": row}
        if switch:
            entry["switch"] = s.add(c="Switch", b=(W - 200, y + 40, W - 40, y + h - 40), f=("c" if split else "") + switch)
        out[item["title"]] = entry
        y += h
    return out


def tabbar(s, names, selected, top=2300):
    out = {}
    width = W // len(names)
    for k, name in enumerate(names):
        x = k * width
        cell = s.add(c="FrameLayout", b=(x, top, x + width, top + 190), f="c" + ("x" if name == selected else ""))
        s.add(c="ImageView", b=(x + width // 2 - 40, top + 20, x + width // 2 + 40, top + 100))
        s.add(t=name, b=(x + 20, top + 110, x + width - 20, top + 170))
        out[name] = cell
    return out


def grid(s, names, top, cols=5, cell_h=220):
    out = {}
    width = W // cols
    for k, name in enumerate(names):
        x = (k % cols) * width
        y = top + (k // cols) * cell_h
        cell = s.add(c="LinearLayout", b=(x, y, x + width, y + cell_h), f="c")
        s.add(c="ImageView", b=(x + 40, y + 20, x + width - 40, y + 130))
        s.add(t=name, b=(x + 10, y + 140, x + width - 10, y + 200))
        out[name] = cell
    return out


def button(s, text, b, f="c", c="Button"):
    return s.add(t=text, c=c, b=b, f=f)


def chip_row(s, names, y, h=120, f_sel=None):
    out = {}
    x = 40
    for name in names:
        w = 60 + 50 * len(name)
        out[name] = s.add(t=name, b=(x, y, x + w, y + h), f="c" + ("x" if name == f_sel else ""))
        x += w + 30
    return out


# ---------- 三星 One UI 设置 ----------

ONEUI_HOME = [
    ("三星账户", "登录以使用三星服务"),
    ("连接", "WLAN • 蓝牙 • 飞行模式"),
    ("已连接的设备", "快速分享 • Android Auto"),
    ("模式和例程", "模式 • 例程"),
    ("声音和振动", "声音模式 • 铃声"),
    ("通知", "状态栏 • 勿扰"),
    ("显示", "亮度 • 护眼舒适 • 导航栏"),
    ("壁纸和样式", "壁纸 • 调色板"),
    ("主题", "主题 • 壁纸 • 图标"),
    ("主屏幕", "布局 • 应用程序图标标记"),
    ("锁定屏幕和 AOD", "屏幕锁定类型 • Always On Display"),
    ("安全和隐私", "生物识别 • 权限管理器"),
    ("位置信息", "位置请求 • 位置服务"),
    ("安全和紧急情况", "医疗信息 • 无线紧急警报"),
    ("账户与备份", "管理账户 • 智能切换"),
    ("高级功能", "侧键 • 动作与手势 • 单手模式"),
    ("数字健康和家长控制", "屏幕时间 • 应用程序计时器"),
    ("电池", "省电模式 • 充电"),
    ("设备维护", "存储 • 内存 • 设备保护"),
    ("应用程序", "默认应用程序 • 应用程序设置"),
    ("常规管理", "语言和键盘 • 日期和时间"),
    ("辅助功能", "TalkBack • 单声道音频 • 辅助菜单"),
    ("软件更新", "下载和安装"),
    ("提示和帮助", "新功能 • 常见问题"),
    ("关于手机", "状态 • 法律信息 • 手机名称"),
]


def oneui_home(offset=0):
    s = Screen("com.android.settings")
    toolbar(s, "设置", back=None, icons=("搜索",))
    m = rows(s, [{"title": t, "summary": sub} for t, sub in ONEUI_HOME[offset:offset + 10]], h=210)
    return s, m


def oneui_display():
    s = Screen("com.android.settings")
    toolbar(s, "显示", back="转到上一层级")
    s.add(c="RecyclerView", b=(0, 280, W, 2400), f="s")
    light = s.add(c="LinearLayout", b=(80, 300, 520, 820), f="cx")
    s.add(c="ImageView", b=(120, 320, 480, 700))
    s.add(t="浅色", b=(200, 720, 400, 790))
    dark = s.add(c="LinearLayout", b=(560, 300, 1000, 820), f="c")
    s.add(c="ImageView", b=(600, 320, 960, 700))
    s.add(t="深色", b=(680, 720, 880, 790))
    m = rows(s, [
        {"title": "深色模式设置"},
        {"title": "亮度"},
        {"title": "自适应亮度", "switch": "k"},
        {"title": "护眼舒适", "summary": "减少蓝光，保护视力", "switch": "u", "split": True},
        {"title": "屏幕模式", "summary": "鲜艳"},
        {"title": "字体大小和样式"},
        {"title": "屏幕缩放"},
        {"title": "动画流畅度", "summary": "自适应"},
    ], top=840, scroll=False)
    m["浅色"] = {"row": light}
    m["深色"] = {"row": dark}
    return s, m


def oneui_connections():
    s = Screen("com.android.settings")
    toolbar(s, "连接", back="转到上一层级")
    m = rows(s, [
        {"title": "WLAN", "summary": "Home-5G", "switch": "k", "split": True},
        {"title": "蓝牙", "summary": "已连接 Galaxy Buds3 Pro", "switch": "k", "split": True},
        {"title": "NFC 和非接触式支付", "switch": "k", "split": True},
        {"title": "超宽带 (UWB)", "switch": "k"},
        {"title": "飞行模式", "switch": "u"},
        {"title": "SIM 卡管理器"},
        {"title": "移动网络"},
        {"title": "流量使用"},
        {"title": "移动热点和网络共享"},
        {"title": "更多连接设置"},
    ])
    return s, m


def oneui_wifi():
    s = Screen("com.android.settings")
    toolbar(s, "WLAN", back="转到上一层级", icons=("更多选项",))
    m = rows(s, [
        {"title": "开", "switch": "k"},
        {"header": True, "title": "当前网络"},
        {"title": "Home-5G", "summary": "已连接"},
        {"header": True, "title": "可用网络"},
        {"title": "Office-5G", "summary": "已加密"},
        {"title": "Office-Guest", "summary": "开放"},
        {"title": "CMCC-8F21", "summary": "已加密"},
        {"title": "ChinaNet-6KQ2", "summary": "已加密"},
        {"title": "TP-LINK_3A9F", "summary": "已加密"},
        {"title": "添加网络"},
    ], h=180)
    return s, m


def oneui_wifi_password(typed):
    s = Screen("com.android.settings")
    s.add(c="FrameLayout", b=(40, 1300, W - 40, 2300))
    s.add(t="Office-5G", b=(100, 1350, 800, 1430))
    pwd = s.add(t=None if typed else "密码", c="EditText", b=(100, 1480, W - 100, 1600), f="ce")
    s.add(t="显示密码", c="CheckBox", b=(100, 1640, 600, 1720), f="cu")
    s.add(t="自动重新连接", b=(100, 1760, 700, 1840))
    s.add(c="Switch", b=(W - 260, 1760, W - 100, 1840), f="ck")
    cancel = button(s, "取消", (100, 2100, 500, 2220))
    connect = button(s, "连接", (580, 2100, W - 100, 2220), f="c" if typed else "c-")
    return s, {"密码": pwd, "取消": cancel, "连接": connect}


def oneui_sound():
    s = Screen("com.android.settings")
    toolbar(s, "声音和振动", back="转到上一层级")
    m = rows(s, [
        {"title": "声音", "rf": "x"},
        {"title": "振动"},
        {"title": "静音"},
        {"title": "铃声", "summary": "Over the Horizon"},
        {"title": "通知声音", "summary": "Spaceline"},
        {"title": "系统声音", "summary": "Galaxy"},
        {"title": "音量"},
        {"title": "振动模式"},
        {"title": "声音质量和音效"},
    ])
    return s, m


def oneui_notifications():
    s = Screen("com.android.settings")
    toolbar(s, "通知", back="转到上一层级")
    m = rows(s, [
        {"title": "应用程序通知"},
        {"title": "锁定屏幕通知", "summary": "显示内容"},
        {"title": "通知弹出样式", "summary": "简要"},
        {"title": "勿扰", "summary": "关闭"},
        {"title": "高级设置"},
    ])
    return s, m


def oneui_dnd():
    s = Screen("com.android.settings")
    toolbar(s, "勿扰", back="转到上一层级")
    m = rows(s, [
        {"title": "勿扰", "switch": "u"},
        {"header": True, "title": "计划"},
        {"title": "睡眠", "summary": "22:00 - 次日 07:00", "switch": "u", "split": True},
        {"title": "添加计划"},
        {"header": True, "title": "允许的通知"},
        {"title": "通话和信息"},
        {"title": "应用程序"},
        {"title": "闹钟和声音"},
    ])
    return s, m


def oneui_battery():
    s = Screen("com.android.settings")
    toolbar(s, "电池", back="转到上一层级")
    s.add(t="78%", b=(60, 300, 400, 420))
    s.add(t="剩余约 1 天 3 小时", b=(60, 430, 700, 500))
    m = rows(s, [
        {"title": "省电模式", "switch": "u", "split": True},
        {"title": "后台使用限制"},
        {"title": "自上次完全充电以来的使用情况"},
        {"title": "充电设置"},
    ], top=560)
    return s, m


def oneui_about():
    s = Screen("com.android.settings")
    toolbar(s, "关于手机", back="转到上一层级")
    s.add(t="Galaxy Z Fold7", b=(60, 300, 800, 400))
    m = rows(s, [
        {"title": "手机名称", "summary": "Galaxy Z Fold7"},
        {"title": "型号名称", "summary": "SM-F9660"},
        {"title": "序列号"},
        {"title": "状态信息"},
        {"title": "法律信息"},
        {"title": "软件信息"},
        {"title": "电池信息"},
    ], top=440)
    return s, m


# ---------- 小米澎湃 OS 设置 ----------

def hyper_home():
    s = Screen("com.android.settings")
    toolbar(s, "设置", back=None)
    s.add(t="搜索系统设置项", c="TextView", b=(40, 280, W - 40, 400), f="c")
    m = rows(s, [
        {"title": "我的设备", "trail": "Xiaomi 15"},
        {"title": "WLAN", "trail": "已关闭"},
        {"title": "蓝牙", "trail": "已开启"},
        {"title": "移动网络"},
        {"title": "更多连接方式"},
        {"title": "锁屏"},
        {"title": "显示与亮度"},
        {"title": "声音与振动"},
        {"title": "通知与控制中心"},
        {"title": "电池"},
    ], top=420, h=190)
    return s, m


def hyper_battery():
    s = Screen("com.miui.securitycenter")
    toolbar(s, "电池", back="返回", icons=("设置",))
    s.add(t="82%", b=(60, 300, 400, 430))
    s.add(t="预计可用 14 小时 20 分钟", b=(60, 440, 800, 510))
    m = rows(s, [
        {"title": "省电模式", "summary": "限制后台活动，降低功耗", "switch": "u", "split": True},
        {"title": "超级省电", "summary": "仅保留通话、短信等基础功能", "switch": "u", "split": True},
        {"title": "性能模式", "switch": "u", "split": True},
        {"title": "电池健康"},
        {"title": "应用智能省电"},
    ], top=560)
    return s, m


# ---------- 微信 ----------

def wechat_home(popup=False):
    s = Screen("com.tencent.mm")
    toolbar(s, "微信", back=None, icons=("搜索", "更多功能按钮"))
    s.add(c="ListView", b=(0, 280, W, 2300), f="s")
    chats = [
        ("文件传输助手", "[图片]", "21:03"),
        ("产品周会群", "王经理：明天十点开会", "20:15"),
        ("张三", "好的，明天见", "昨天"),
        ("妈妈", "[语音] 5\"", "昨天"),
        ("订阅号消息", "人民日报：今日要闻", "昨天"),
        ("李四", "收到", "星期六"),
        ("服务通知", "微信支付凭证", "星期五"),
        ("张三丰", "哈哈哈", "12月15日"),
        ("王经理", "方案我看过了", "12月14日"),
    ]
    out = {}
    y = 280
    for name, last, when in chats:
        row = s.add(c="LinearLayout", b=(0, y, W, y + 220), f="c")
        s.add(c="ImageView", b=(40, y + 30, 200, y + 190))
        s.add(t=name, b=(230, y + 40, 800, y + 110))
        s.add(t=last, b=(230, y + 120, 900, y + 180))
        s.add(t=when, b=(850, y + 40, W - 40, y + 100))
        out[name] = row
        y += 220
    out.update(tabbar(s, ["微信", "通讯录", "发现", "我"], "微信"))
    if popup:
        s.add(c="ListView", b=(560, 250, W - 20, 900))
        for k, name in enumerate(["发起群聊", "添加朋友", "扫一扫", "收付款"]):
            y = 270 + k * 150
            out[name] = s.add(c="LinearLayout", b=(560, y, W - 20, y + 150), f="c")
            s.add(c="ImageView", b=(590, y + 40, 660, y + 110))
            s.add(t=name, b=(690, y + 40, W - 60, y + 110))
    return s, out


def wechat_chat(typed):
    s = Screen("com.tencent.mm")
    toolbar(s, "张三", back="返回", icons=("聊天信息",))
    s.add(c="ListView", b=(0, 280, W, 2200), f="s")
    s.add(t="明天的会改到几点？", b=(200, 400, 800, 500))
    s.add(t="十点，在三楼会议室", b=(300, 560, 900, 660))
    s.add(t="好的，明天见", b=(200, 720, 600, 820))
    out = {}
    out["语音"] = s.add(d="切换到按住说话", c="ImageButton", b=(20, 2220, 140, 2340), f="c")
    out["输入框"] = s.add(t="晚上一起吃饭吗" if typed else None, c="EditText", b=(160, 2220, 760, 2340), f="ce")
    out["表情"] = s.add(d="表情", c="ImageButton", b=(780, 2220, 900, 2340), f="c")
    if typed:
        out["发送"] = button(s, "发送", (920, 2220, W - 20, 2340))
    else:
        out["更多"] = s.add(d="更多功能按钮，已折叠", c="ImageButton", b=(920, 2220, W - 20, 2340), f="c")
    return s, out


def wechat_discover():
    s = Screen("com.tencent.mm")
    toolbar(s, "发现", back=None, icons=("搜索", "更多功能按钮"))
    m = rows(s, ["朋友圈", "视频号", "直播", "扫一扫", "听一听", "看一看", "搜一搜", "附近", "购物", "游戏", "小程序"],
             top=280, h=170, bottom=2280)
    m.update({k: {"row": v} for k, v in tabbar(s, ["微信", "通讯录", "发现", "我"], "发现").items()})
    return s, m


# ---------- 高德地图 ----------

def amap_home():
    s = Screen("com.autonavi.minimap")
    s.add(d="地图", c="View", b=(0, 0, W, 2300))
    out = {}
    out["搜索框"] = s.add(c="LinearLayout", b=(40, 160, 880, 300), f="c")
    s.add(t="搜索地点、公交、地铁", b=(120, 190, 800, 270))
    out["语音搜索"] = s.add(d="语音搜索", c="ImageView", b=(900, 160, W - 40, 300), f="c")
    out.update(chip_row(s, ["家", "公司", "加油站", "美食", "酒店", "更多"], 330, h=110))
    out["图层"] = s.add(d="图层", c="ImageView", b=(W - 140, 500, W - 40, 600), f="c")
    out["定位"] = s.add(d="定位", c="ImageView", b=(40, 2100, 160, 2220), f="c")
    out.update(tabbar(s, ["首页", "附近", "消息", "打车", "我的"], "首页"))
    return s, out


def amap_search(typed):
    s = Screen("com.autonavi.minimap")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 160, 120, 300), f="c")}
    out["输入框"] = s.add(t="北京南站" if typed else "搜索地点、公交、地铁", c="EditText", b=(130, 160, 880, 300), f="ce")
    out["搜索"] = s.add(t="搜索", b=(900, 160, W - 20, 300), f="c")
    if not typed:
        m = rows(s, [{"title": "望京SOHO", "summary": "历史记录"}, {"title": "北京西站", "summary": "历史记录"},
                     {"title": "国贸", "summary": "历史记录"}], top=340, h=180)
    else:
        m = rows(s, [
            {"title": "北京南站", "summary": "火车站 · 丰台区永外大街车站路12号"},
            {"title": "北京南站-地铁站", "summary": "地铁4号线大兴线 · 14号线"},
            {"title": "北京南站东停车场", "summary": "停车场"},
            {"title": "北京南站(公交站)", "summary": "公交站 · 特2路 · 20路"},
            {"title": "北京南站-进站口", "summary": "出入口"},
        ], top=340, h=190)
    out.update({k: v["row"] for k, v in m.items()})
    return s, out


def amap_poi():
    s = Screen("com.autonavi.minimap")
    s.add(d="地图", c="View", b=(0, 0, W, 1500))
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 160, 120, 300), f="c")}
    s.add(c="FrameLayout", b=(0, 1450, W, 2520), f="s")
    s.add(t="北京南站", b=(60, 1500, 600, 1590))
    s.add(t="火车站 · 距您 12.6公里", b=(60, 1600, 800, 1660))
    out.update(chip_row(s, ["概览", "评论", "周边"], 1700, h=100, f_sel="概览"))
    for k, name in enumerate(["收藏", "分享", "打车", "路线", "导航"]):
        x = 40 + k * 205
        out[name] = button(s, name, (x, 2300, x + 190, 2440), c="TextView")
    return s, out


def amap_route():
    s = Screen("com.autonavi.minimap")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 160, 120, 300), f="c")}
    s.add(t="我的位置", b=(140, 170, 900, 230))
    s.add(t="北京南站", b=(140, 240, 900, 300))
    out.update(chip_row(s, ["驾车", "打车", "公交地铁", "骑行", "步行", "火车"], 330, h=100, f_sel="驾车"))
    s.add(d="地图", c="View", b=(0, 450, W, 1800))
    for k, (title, sub) in enumerate([("推荐", "38分钟 · 21公里"), ("时间少", "35分钟 · 24公里"), ("红绿灯少", "41分钟 · 22公里")]):
        x = 20 + k * 350
        out[title] = s.add(c="LinearLayout", b=(x, 1820, x + 340, 2080), f="c" + ("x" if k == 0 else ""))
        s.add(t=title, b=(x + 20, 1840, x + 320, 1900))
        s.add(t=sub, b=(x + 20, 1920, x + 320, 1990))
    out["模拟导航"] = button(s, "模拟导航", (40, 2200, 380, 2360))
    out["开始导航"] = button(s, "开始导航", (400, 2200, W - 40, 2360))
    return s, out


def amap_taxi():
    s = Screen("com.autonavi.minimap")
    s.add(d="地图", c="View", b=(0, 0, W, 1400))
    out = {}
    s.add(t="从 望京SOHO-T1 上车", b=(60, 1450, 900, 1530))
    out["去哪儿"] = s.add(c="LinearLayout", b=(40, 1550, W - 40, 1700), f="c")
    s.add(t="你要去哪儿", b=(100, 1590, 700, 1660))
    out.update(chip_row(s, ["回家", "去公司", "现在出发"], 1740, h=110))
    s.add(d="优惠活动", c="ImageView", b=(40, 1900, W - 40, 2250), f="c")
    out.update(tabbar(s, ["首页", "附近", "消息", "打车", "我的"], "打车"))
    return s, out


def amap_taxi_confirm():
    s = Screen("com.autonavi.minimap")
    s.add(d="地图", c="View", b=(0, 0, W, 1100))
    s.add(t="望京SOHO-T1 → 家（天通苑北二区）", b=(60, 1120, W - 60, 1200))
    out = {}
    s.add(c="RecyclerView", b=(0, 1220, W, 2150), f="s")
    for k, (name, price) in enumerate([("特惠快车", "预估 39元"), ("经济型", "预估 45元"), ("舒适型", "预估 58元"), ("出租车", "预估 52元")]):
        y = 1230 + k * 220
        out[name] = s.add(c="LinearLayout", b=(0, y, W, y + 210), f="c")
        s.add(t=name, b=(160, y + 40, 600, y + 110))
        s.add(t=price, b=(700, y + 40, W - 60, y + 110))
        s.add(c="CheckBox", b=(40, y + 60, 120, y + 140), f="c" + ("k" if k == 1 else "u"))
    out["确认呼叫"] = button(s, "确认呼叫", (40, 2200, W - 40, 2380))
    return s, out


# ---------- 滴滴出行 ----------

def didi_home():
    s = Screen("com.sdu.didi.psnger")
    s.add(c="HorizontalScrollView", b=(0, 120, W, 250), f="s")
    out = chip_row(s, ["打车", "代驾", "顺风车", "青桔骑行", "租车"], 130, h=110, f_sel="打车")
    s.add(d="地图", c="View", b=(0, 260, W, 1500))
    s.add(t="望京SOHO-T1", b=(60, 1550, 700, 1620))
    s.add(t="上车点", b=(720, 1550, 900, 1620))
    out["去哪儿"] = s.add(c="LinearLayout", b=(40, 1650, W - 40, 1800), f="c")
    s.add(t="您要去哪儿", b=(100, 1690, 700, 1760))
    out.update(chip_row(s, ["家", "公司"], 1830, h=110))
    out["广告"] = s.add(d="广告", c="ImageView", b=(40, 1980, W - 40, 2250), f="c")
    out.update(tabbar(s, ["首页", "出行", "消息", "我的"], "首页"))
    return s, out


def didi_dest(typed):
    s = Screen("com.sdu.didi.psnger")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 120, 120, 260), f="c")}
    out["城市"] = s.add(t="北京", b=(130, 140, 260, 240), f="c")
    out["输入框"] = s.add(t="首都机场T3" if typed else "您要去哪儿", c="EditText", b=(280, 130, W - 40, 250), f="ce")
    if not typed:
        m = rows(s, [{"title": "公司", "summary": "望京SOHO-T1"}, {"title": "北京西站", "summary": "丰台区"},
                     {"title": "国贸三期", "summary": "朝阳区"}], top=300, h=180)
    else:
        m = rows(s, [
            {"title": "首都机场T3航站楼-国际出发", "summary": "顺义区 · 出发层"},
            {"title": "北京首都国际机场T3航站楼", "summary": "顺义区 · 机场"},
            {"title": "首都机场T3航站楼-国内到达", "summary": "顺义区 · 到达层"},
            {"title": "首都机场T2航站楼", "summary": "顺义区 · 机场"},
            {"title": "首都机场T3停车楼", "summary": "停车场"},
        ], top=300, h=190)
    out.update({k: v["row"] for k, v in m.items()})
    return s, out


def didi_confirm():
    s = Screen("com.sdu.didi.psnger")
    s.add(d="地图", c="View", b=(0, 0, W, 1000))
    s.add(t="望京SOHO-T1 → 北京首都国际机场T3航站楼", b=(60, 1020, W - 60, 1100))
    out = {}
    s.add(c="RecyclerView", b=(0, 1120, W, 2050), f="s")
    for k, (name, price) in enumerate([("特惠快车", "预估 59元"), ("快车", "预估 68元"), ("优享", "预估 85元"), ("出租车", "预估 72元")]):
        y = 1130 + k * 220
        out[name] = s.add(c="LinearLayout", b=(0, y, W, y + 210), f="c" + ("x" if name == "快车" else ""))
        s.add(t=name, b=(160, y + 40, 600, y + 110))
        s.add(t=price, b=(700, y + 40, W - 60, y + 110))
    out["支付方式"] = s.add(t="微信支付", b=(40, 2060, 500, 2160), f="c")
    out["确认呼叫快车"] = button(s, "确认呼叫快车", (40, 2200, W - 40, 2380))
    return s, out


# ---------- 美团 ----------

def meituan_home():
    s = Screen("com.sankuai.meituan")
    out = {}
    out["扫一扫"] = s.add(d="扫一扫", c="ImageView", b=(20, 130, 130, 240), f="c")
    out["搜索框"] = s.add(t="蜜雪冰城", c="TextView", b=(150, 130, 860, 240), f="c")
    out["搜索"] = button(s, "搜索", (880, 130, W - 20, 240))
    s.add(c="RecyclerView", b=(0, 260, W, 2300), f="s")
    out.update(grid(s, ["外卖", "美食", "酒店民宿", "休闲玩乐", "电影演出", "打车", "买菜", "看病买药", "跑腿", "骑车"], 280))
    s.add(d="限时福利", c="ImageView", b=(20, 760, W - 20, 1100), f="c")
    out.update(tabbar(s, ["首页", "视频", "消息", "购物车", "我的"], "首页"))
    return s, out


def waimai_home():
    s = Screen("com.sankuai.meituan")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 120, 120, 250), f="c")}
    s.add(t="望京SOHO", b=(140, 140, 600, 230))
    out["搜索框"] = s.add(t="搜索商家、商品名称", b=(40, 270, W - 40, 380), f="c")
    out.update(grid(s, ["美食", "甜点饮品", "超市便利", "蔬菜水果", "看病买药", "鲜花绿植", "跑腿代购", "夜宵", "全部分类", "神抢手"], 420))
    s.add(c="RecyclerView", b=(0, 900, W, 2500), f="s")
    y = 920
    for shop in ["老北京炸酱面馆", "肯德基宅急送", "麦当劳"]:
        out[shop] = s.add(c="LinearLayout", b=(0, y, W, y + 300), f="c")
        s.add(t=shop, b=(300, y + 30, W - 40, y + 100))
        s.add(t="月售 3000+ · 30分钟", b=(300, y + 110, W - 40, y + 170))
        y += 310
    return s, out


def waimai_drinks():
    s = Screen("com.sankuai.meituan")
    toolbar(s, "甜点饮品", back="返回", icons=("搜索",))
    out = chip_row(s, ["综合排序", "销量", "距离", "筛选"], 280, h=100, f_sel="综合排序")
    s.add(c="RecyclerView", b=(0, 400, W, 2500), f="s")
    y = 410
    for shop, sub in [("蜜雪冰城(望京店)", "4.7分 · 月售 9000+"), ("喜茶(望京SOHO店)", "4.8分 · 月售 4000+"),
                      ("霸王茶姬(望京店)", "4.9分 · 月售 5000+"), ("瑞幸咖啡(望京东园)", "4.8分 · 月售 8000+"),
                      ("一点点(阜通店)", "4.6分 · 月售 2000+")]:
        out[shop] = s.add(c="LinearLayout", b=(0, y, W, y + 380), f="c")
        s.add(c="ImageView", b=(30, y + 30, 270, y + 270))
        s.add(t=shop, b=(300, y + 30, W - 40, y + 100))
        s.add(t=sub, b=(300, y + 110, W - 40, y + 170))
        y += 400
    return s, out


def chagee_shop():
    s = Screen("com.sankuai.meituan")
    toolbar(s, "霸王茶姬(望京店)", back="返回", icons=("搜索", "收藏", "更多"))
    out = chip_row(s, ["点菜", "评价", "商家"], 280, h=100, f_sel="点菜")
    s.add(c="ListView", b=(0, 400, 260, 2300), f="s")
    for k, cat in enumerate(["热销", "新品", "原叶鲜奶茶", "原叶茶拿铁", "轻养茶"]):
        out[cat] = s.add(t=cat, b=(0, 400 + k * 140, 260, 540 + k * 140), f="c" + ("x" if k == 0 else ""))
    s.add(c="RecyclerView", b=(260, 400, W, 2300), f="s")
    y = 410
    for name, price in [("寻香山茶", "¥19"), ("伯牙绝弦", "¥18"), ("桂馥兰香", "¥18"), ("万里木兰", "¥17")]:
        out[name] = s.add(c="LinearLayout", b=(260, y, W, y + 420), f="c")
        s.add(t=name, b=(560, y + 30, W - 40, y + 100))
        s.add(t="月售 2000+", b=(560, y + 110, W - 40, y + 170))
        s.add(t=price, b=(560, y + 300, 760, y + 380))
        out["选规格:" + name] = button(s, "选规格", (820, y + 290, W - 30, y + 390))
        y += 440
    out["购物车"] = s.add(d="购物车", c="ImageView", b=(30, 2340, 200, 2480), f="c")
    out["去结算"] = button(s, "￥20起送", (760, 2340, W - 20, 2480), f="c-")
    return s, out


def chagee_spec():
    s = Screen("com.sankuai.meituan")
    s.add(c="FrameLayout", b=(0, 900, W, H))
    s.add(t="伯牙绝弦", b=(60, 950, 700, 1040))
    out = {"关闭": s.add(d="关闭", c="ImageView", b=(W - 140, 940, W - 40, 1040), f="c")}
    s.add(t="杯型", b=(60, 1100, 300, 1160))
    out.update(chip_row(s, ["中杯", "大杯"], 1180, h=100, f_sel="中杯"))
    s.add(t="温度", b=(60, 1320, 300, 1380))
    out.update({"温度:" + k: v for k, v in chip_row(s, ["少冰", "去冰", "常温", "热"], 1400, h=100, f_sel="少冰").items()})
    s.add(t="糖度", b=(60, 1540, 300, 1600))
    out.update({"糖度:" + k: v for k, v in chip_row(s, ["标准糖", "少糖", "不另外加糖"], 1620, h=100, f_sel="标准糖").items()})
    s.add(t="¥18", b=(60, 2300, 300, 2400))
    out["加入购物车"] = button(s, "加入购物车", (560, 2280, W - 40, 2420))
    return s, out


# ---------- 淘宝 ----------

def taobao_home():
    s = Screen("com.taobao.taobao")
    out = {}
    out["搜索框"] = s.add(c="LinearLayout", b=(40, 140, 880, 260), f="c")
    s.add(t="充电宝 20000毫安", b=(80, 170, 700, 230))
    out["拍立淘"] = s.add(d="拍立淘", c="ImageView", b=(720, 150, 840, 250), f="c")
    out["搜索"] = button(s, "搜索", (890, 140, W - 20, 260))
    s.add(c="RecyclerView", b=(0, 280, W, 2300), f="s")
    out.update(grid(s, ["天猫", "淘宝秒杀", "天猫超市", "百亿补贴", "淘宝买菜", "充值中心", "饿了么", "淘票票", "阿里拍卖", "分类"], 300))
    out.update(tabbar(s, ["首页", "逛逛", "消息", "购物车", "我的淘宝"], "首页"))
    return s, out


def taobao_search(typed):
    s = Screen("com.taobao.taobao")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 140, 120, 260), f="c")}
    out["输入框"] = s.add(t="充电宝" if typed else "充电宝 20000毫安", c="EditText", b=(130, 140, 860, 260), f="ce")
    out["搜索"] = button(s, "搜索", (880, 140, W - 20, 260))
    if typed:
        m = rows(s, ["充电宝", "充电宝20000毫安超大容量", "充电宝超薄小巧便携", "充电宝自带线", "充电宝快充"], top=300, h=150)
    else:
        s.add(t="历史搜索", b=(40, 300, 400, 380))
        m = {k: {"row": v} for k, v in chip_row(s, ["机械键盘", "羽绒服", "猫粮"], 400, h=100).items()}
        s.add(t="猜你想搜", b=(40, 560, 400, 640))
        m.update({k: {"row": v} for k, v in chip_row(s, ["保温杯", "电热毯", "加湿器"], 660, h=100).items()})
    out.update({k: v["row"] for k, v in m.items()})
    return s, out


def taobao_results():
    s = Screen("com.taobao.taobao")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 140, 120, 260), f="c")}
    out["输入框"] = s.add(t="充电宝", b=(130, 140, 860, 260), f="c")
    out.update(chip_row(s, ["综合", "销量", "价格", "筛选"], 290, h=100, f_sel="综合"))
    s.add(c="RecyclerView", b=(0, 410, W, 2500), f="s")
    y = 420
    for item, price in [("小米充电宝 20000mAh 22.5W", "¥129"), ("Anker安克 能量棒 10000mAh", "¥99"),
                        ("罗马仕 20000毫安 快充", "¥79"), ("倍思 磁吸充电宝", "¥149")]:
        out[item] = s.add(c="LinearLayout", b=(0, y, W, y + 480), f="c")
        s.add(c="ImageView", b=(30, y + 30, 400, y + 400))
        s.add(t=item, b=(430, y + 30, W - 40, y + 140))
        s.add(t=price, b=(430, y + 300, 700, y + 380))
        y += 500
    return s, out


# ---------- 抖音 ----------

def douyin_feed():
    s = Screen("com.ss.android.ugc.aweme")
    out = {}
    s.add(d="视频", c="View", b=(0, 0, W, 2300), f="c")
    out.update(chip_row(s, ["直播", "同城", "关注", "商城", "推荐"], 130, h=100, f_sel="推荐"))
    out["搜索"] = s.add(d="搜索", c="ImageView", b=(W - 140, 130, W - 30, 230), f="c")
    out["头像"] = s.add(d="美食探店老王", c="ImageView", b=(940, 1100, 1060, 1220), f="c")
    out["点赞"] = s.add(d="未点赞，喜欢12.3万", c="ImageView", b=(940, 1280, 1060, 1400), f="c")
    out["评论"] = s.add(d="评论3521，按钮", c="ImageView", b=(940, 1450, 1060, 1570), f="c")
    out["收藏"] = s.add(d="未选中，收藏5832，按钮", c="ImageView", b=(940, 1620, 1060, 1740), f="c")
    out["分享"] = s.add(d="分享2.1万，按钮", c="ImageView", b=(940, 1790, 1060, 1910), f="c")
    s.add(t="@美食探店老王", b=(40, 1950, 800, 2020))
    s.add(t="望京这家烤鸭排队两小时 #北京美食", b=(40, 2030, 900, 2140))
    out.update(tabbar(s, ["首页", "朋友", "拍摄", "消息", "我"], "首页"))
    return s, out


def douyin_search(typed):
    s = Screen("com.ss.android.ugc.aweme")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 130, 120, 250), f="c")}
    out["输入框"] = s.add(t="北京美食探店" if typed else "搜索你感兴趣的内容", c="EditText", b=(130, 130, 860, 250), f="ce")
    out["搜索"] = button(s, "搜索", (880, 130, W - 20, 250), c="TextView")
    s.add(t="猜你想搜", b=(40, 300, 400, 380))
    m = rows(s, ["北京烤鸭哪家好吃", "望京美食", "圣诞节去哪玩", "冬至吃饺子"], top=400, h=150)
    out.update({k: v["row"] for k, v in m.items()})
    return s, out


# ---------- 支付宝 ----------

def alipay_home():
    s = Screen("com.eg.android.AlipayGphone")
    out = {}
    out["搜索框"] = s.add(t="滴滴出行", b=(40, 130, 760, 240), f="c")
    out["搜索"] = button(s, "搜索", (780, 130, 920, 240), c="TextView")
    out["添加"] = s.add(d="添加", c="ImageView", b=(940, 130, W - 30, 240), f="c")
    for k, name in enumerate(["扫一扫", "收付款", "出行", "卡包"]):
        x = k * 270
        out[name] = s.add(c="LinearLayout", b=(x, 280, x + 270, 520), f="c")
        s.add(c="ImageView", b=(x + 80, 300, x + 190, 410))
        s.add(t=name, b=(x + 40, 430, x + 230, 500))
    out.update(grid(s, ["滴滴出行", "余额宝", "花呗", "转账", "市民中心", "芭芭农场", "饿了么", "更多"], 560, cols=4))
    out.update(tabbar(s, ["首页", "理财", "视频", "消息", "我的"], "首页"))
    return s, out


def alipay_travel():
    s = Screen("com.eg.android.AlipayGphone")
    toolbar(s, "出行", back="返回", icons=("更多",))
    out = grid(s, ["乘车码", "打车", "火车票", "机票", "共享单车", "加油", "ETC", "违章查询"], 300, cols=4)
    s.add(d="出行优惠", c="ImageView", b=(20, 800, W - 20, 1200), f="c")
    return s, out


# ---------- 网易云音乐 ----------

def cloudmusic_home():
    s = Screen("com.netease.cloudmusic")
    out = {"侧边栏": s.add(d="侧边栏", c="ImageView", b=(20, 130, 130, 240), f="c")}
    out["搜索框"] = s.add(t="晴天 周杰伦", b=(150, 130, 900, 240), f="c")
    out["听歌识曲"] = s.add(d="听歌识曲", c="ImageView", b=(920, 130, W - 20, 240), f="c")
    s.add(c="RecyclerView", b=(0, 260, W, 2300), f="s")
    out.update(grid(s, ["每日推荐", "私人FM", "歌单", "排行榜", "有声书"], 280))
    s.add(t="推荐歌单", b=(40, 560, 600, 640))
    y = 660
    for name in ["华语经典 | 那些年我们一起听过的歌", "冬日暖阳 | 治愈系民谣"]:
        out[name] = s.add(c="LinearLayout", b=(0, y, W, y + 300), f="c")
        s.add(t=name, b=(340, y + 40, W - 40, y + 200))
        y += 320
    out.update(tabbar(s, ["推荐", "发现", "漫游", "动态", "我的"], "推荐"))
    return s, out


def cloudmusic_daily():
    s = Screen("com.netease.cloudmusic")
    toolbar(s, "每日推荐", back="返回", icons=("更多",))
    out = {"播放全部": button(s, "播放全部", (40, 300, 500, 400), c="TextView")}
    out["多选"] = s.add(d="多选", c="ImageView", b=(W - 140, 300, W - 40, 400), f="c")
    m = rows(s, [{"title": "晴天", "summary": "周杰伦 - 叶惠美"}, {"title": "光年之外", "summary": "G.E.M.邓紫棋"},
                 {"title": "起风了", "summary": "买辣椒也用券"}, {"title": "孤勇者", "summary": "陈奕迅"}], top=420, h=180)
    out.update({k: v["row"] for k, v in m.items()})
    return s, out


# ---------- 三星时钟 ----------

def clock_alarms():
    s = Screen("com.sec.android.app.clockpackage")
    toolbar(s, "闹钟", back=None, icons=("添加闹钟", "更多选项"))
    out = {}
    s.add(c="RecyclerView", b=(0, 280, W, 2250), f="s")
    for k, (when, sub, on) in enumerate([("上午 6:30", "周一至周五", "u"), ("上午 7:30", "每天", "k"), ("下午 2:00", "周六 · 午睡", "u")]):
        y = 300 + k * 260
        out[when] = s.add(c="LinearLayout", b=(0, y, W - 220, y + 240), f="c")
        s.add(t=when, b=(60, y + 30, 700, y + 140))
        s.add(t=sub, b=(60, y + 150, 700, y + 210))
        out["开关:" + when] = s.add(c="Switch", b=(W - 200, y + 70, W - 40, y + 170), f="c" + on)
    out.update(tabbar(s, ["闹钟", "世界时钟", "秒表", "计时器"], "闹钟", top=2270))
    return s, out


def clock_new_alarm():
    s = Screen("com.sec.android.app.clockpackage")
    out = {}
    s.add(c="NumberPicker", b=(200, 300, 500, 900), f="s")
    s.add(t="7", b=(250, 550, 450, 650))
    s.add(c="NumberPicker", b=(580, 300, 880, 900), f="s")
    s.add(t="00", b=(630, 550, 830, 650))
    s.add(t="上午", b=(60, 550, 180, 650), f="cx")
    m = rows(s, [{"title": "闹钟名称"}, {"title": "闹钟声音", "summary": "Morning Flower", "switch": "k"},
                 {"title": "振动", "summary": "Basic call", "switch": "k"}, {"title": "稍后提醒", "summary": "5 分钟，3 次", "switch": "k"}],
             top=1000, h=200, scroll=False)
    out.update({k: v["row"] for k, v in m.items()})
    out["取消"] = button(s, "取消", (40, 2300, 520, 2440))
    out["保存"] = button(s, "保存", (560, 2300, W - 40, 2440))
    return s, out


# ---------- 出题 ----------

STEPS = []


class Task:
    def __init__(self, kind, task):
        self.kind = kind
        self.task = task
        self.history = []

    def _emit(self, screen, intent, action, alt=()):
        STEPS.append({
            "v": 1, "kind": self.kind, "task": self.task, "intent": intent, "history": list(self.history[-3:]),
            "package": screen.pkg, "bg": True, "nodes": screen.nodes, "action": action, "ok": True,
            "alt": [a for a in alt],
        })

    def tap(self, screen, index, intent, alt=()):
        self._emit(screen, intent, {"tool": "tap_element", "index": index}, [{"tool": "tap_element", "index": a} for a in alt])
        label = screen.label(index)
        self.history.append("tap_element %d" % index + (" 「%s」" % label[:20] if label else ""))

    def type(self, screen, intent, length):
        self._emit(screen, intent, {"tool": "type_text", "text_len": length})
        self.history.append("type_text")

    def scroll(self, screen, direction, intent):
        self._emit(screen, intent, {"tool": "scroll", "direction": direction})
        self.history.append("scroll " + direction)

    def back(self, screen, intent, alt=()):
        self._emit(screen, intent, {"tool": "press_key", "button": "back"}, [{"tool": "tap_element", "index": a} for a in alt])
        self.history.append("press_key back")

    def swipe(self, screen, intent):
        self._emit(screen, intent, {"tool": "swipe", "coords": True})
        self.history.append("swipe")


def build():
    # 1 深色模式
    t = Task("设置", "打开深色模式")
    s, m = oneui_home()
    t.tap(s, s.find("显示"), "这是三星的设置首页，深色模式在「显示」里，先点「显示」。", alt=[m["显示"]["row"]])
    s, m = oneui_display()
    t.tap(s, m["深色"]["row"], "已经在显示设置，顶部有浅色和深色两个选项，现在是浅色，点「深色」。", alt=[s.find("深色")])

    # 2 关蓝牙
    t = Task("设置", "把蓝牙关掉")
    s, m = oneui_home()
    t.tap(s, m["连接"]["row"], "设置首页没有直接的蓝牙项，蓝牙在「连接」里面，点「连接」。", alt=[s.find("连接")])
    s, m = oneui_connections()
    t.tap(s, m["蓝牙"]["switch"], "蓝牙现在是开着的，点蓝牙这一行右边的开关把它关掉。")

    # 3 看电量
    t = Task("设置", "看看电池还剩多少")
    s, m = oneui_home()
    t.scroll(s, "down", "当前屏幕上没有「电池」，往下滑找一找。")
    s, m = oneui_home(8)
    t.tap(s, m["电池"]["row"], "滑下来以后看到「电池」了，点进去看剩余电量。", alt=[s.find("电池")])

    # 4 连 Wi-Fi
    t = Task("设置", "连上 Office-5G 这个 WiFi，密码是 pang2026")
    s, m = oneui_home()
    t.tap(s, m["连接"]["row"], "WLAN 在「连接」里，点「连接」。", alt=[s.find("连接")])
    s, m = oneui_connections()
    t.tap(s, m["WLAN"]["row"], "要进 WLAN 列表选网络，点「WLAN」这一行的文字，不要点开关。", alt=[s.find("WLAN")])
    s, m = oneui_wifi()
    t.tap(s, m["Office-5G"]["row"], "可用网络里有 Office-5G，点它。", alt=[s.find("Office-5G")])
    s, m = oneui_wifi_password(False)
    t.type(s, "弹出了密码框，输入密码。", 8)
    s, m = oneui_wifi_password(True)
    t.tap(s, m["连接"], "密码已经填好，点「连接」。")

    # 5 关于手机
    t = Task("设置", "看一下手机型号")
    s, m = oneui_home()
    t.scroll(s, "down", "型号在「关于手机」里，在设置列表最下面，先往下滑。")
    s, m = oneui_home(8)
    t.scroll(s, "down", "还没看到「关于手机」，继续往下滑。")
    s, m = oneui_home(15)
    t.tap(s, m["关于手机"]["row"], "看到最底下的「关于手机」了，点进去。", alt=[s.find("关于手机")])

    # 6 勿扰
    t = Task("设置", "打开勿扰模式")
    s, m = oneui_home()
    t.tap(s, m["通知"]["row"], "三星把勿扰放在「通知」里（摘要写着状态栏 • 勿扰），点「通知」。", alt=[s.find("通知")])
    s, m = oneui_notifications()
    t.tap(s, m["勿扰"]["row"], "通知页里有「勿扰」，点进去。", alt=[s.find("勿扰")])
    s, m = oneui_dnd()
    t.tap(s, m["勿扰"]["row"], "勿扰现在是关的，点「勿扰」这一行打开。", alt=[m["勿扰"]["switch"], s.find("勿扰", 1)])

    # 7 进错页返回
    t = Task("设置", "打开护眼舒适")
    t.history = ["tap_element 9 「声音和振动」"]
    s, m = oneui_sound()
    t.back(s, "刚才点错进了「声音和振动」，护眼舒适在「显示」里，先返回上一页。", alt=[s.find("转到上一层级")])
    s, m = oneui_home()
    t.tap(s, m["显示"]["row"], "回到设置首页了，点「显示」。", alt=[s.find("显示")])
    s, m = oneui_display()
    t.tap(s, m["护眼舒适"]["switch"], "护眼舒适是关的，点它右边的开关打开。")

    # 8 小米省电模式
    t = Task("设置", "开一下省电模式")
    s, m = hyper_home()
    t.tap(s, m["电池"]["row"], "这是小米的设置，省电模式在「电池」里，点「电池」。", alt=[s.find("电池")])
    s, m = hyper_battery()
    t.tap(s, m["省电模式"]["switch"], "省电模式是关的，点「省电模式」右边的开关。")

    # 9 微信发消息
    t = Task("社交", "微信给张三发一句：晚上一起吃饭吗")
    s, m = wechat_home()
    t.tap(s, s.find("张三"), "微信首页的聊天列表里有张三（不是张三丰），点开和张三的对话。", alt=[m["张三"]])
    s, m = wechat_chat(False)
    t.tap(s, m["输入框"], "进入和张三的聊天了，点底部的输入框准备打字。")
    t.type(s, "输入框已经激活，输入消息内容。", 7)
    s, m = wechat_chat(True)
    t.tap(s, m["发送"], "消息已经填好，点「发送」。")

    # 10 朋友圈
    t = Task("社交", "打开微信朋友圈看看")
    s, m = wechat_home()
    t.tap(s, m["发现"], "朋友圈在底部「发现」页里，点「发现」。", alt=[s.find("发现")])
    s, m = wechat_discover()
    t.tap(s, m["朋友圈"]["row"], "发现页第一项就是「朋友圈」，点它。", alt=[s.find("朋友圈")])

    # 11 扫一扫
    t = Task("社交", "打开微信扫一扫")
    s, m = wechat_home()
    t.tap(s, s.find("更多功能按钮"), "扫一扫在右上角的加号菜单里，先点右上角的加号。")
    s, m = wechat_home(popup=True)
    t.tap(s, m["扫一扫"], "菜单弹出来了，点「扫一扫」。", alt=[s.find("扫一扫")])

    # 12 高德导航
    t = Task("导航", "用高德导航去北京南站")
    s, m = amap_home()
    t.tap(s, m["搜索框"], "高德首页，点顶部的搜索框输入目的地。", alt=[s.find("搜索地点、公交、地铁")])
    s, m = amap_search(False)
    t.type(s, "搜索框已经激活，输入「北京南站」。", 4)
    s, m = amap_search(True)
    t.tap(s, m["北京南站"], "联想结果第一个是北京南站火车站，就是它，点这一行。", alt=[s.find("北京南站", 1)])
    s, m = amap_poi()
    t.tap(s, m["导航"], "北京南站的详情卡片出来了，底部有「路线」和「导航」，直接点「导航」。", alt=[m["路线"]])
    s, m = amap_route()
    t.tap(s, m["开始导航"], "路线页默认推荐路线，点「开始导航」。")

    # 13 滴滴打车
    t = Task("打车", "用滴滴打一辆快车去首都机场T3航站楼")
    s, m = didi_home()
    t.tap(s, m["去哪儿"], "滴滴首页，点「您要去哪儿」输入目的地。", alt=[s.find("您要去哪儿")])
    s, m = didi_dest(False)
    t.type(s, "输入框已激活，输入「首都机场T3」。", 6)
    s, m = didi_dest(True)
    t.tap(s, m["北京首都国际机场T3航站楼"], "结果里「北京首都国际机场T3航站楼」是航站楼本身，点这一行。",
          alt=[s.find("北京首都国际机场T3航站楼"), m["首都机场T3航站楼-国际出发"]])
    s, m = didi_confirm()
    t.tap(s, m["确认呼叫快车"], "已经默认选中快车，点底部的「确认呼叫快车」。")

    # 14 高德打车回家
    t = Task("打车", "用高德打车回家")
    s, m = amap_home()
    t.tap(s, m["打车"], "高德底部有「打车」，点进去。", alt=[s.find("打车")])
    s, m = amap_taxi()
    t.tap(s, m["回家"], "打车页有「回家」快捷按钮，直接点「回家」。")
    s, m = amap_taxi_confirm()
    t.tap(s, m["确认呼叫"], "目的地是家，默认选了经济型，点「确认呼叫」。")

    # 15 美团外卖
    t = Task("外卖", "在美团外卖点一杯霸王茶姬的伯牙绝弦")
    s, m = meituan_home()
    t.tap(s, m["外卖"], "美团首页，点「外卖」。", alt=[s.find("外卖")])
    s, m = waimai_home()
    t.tap(s, m["甜点饮品"], "外卖首页，奶茶在「甜点饮品」分类里，点它。", alt=[s.find("甜点饮品"), m["搜索框"]])
    s, m = waimai_drinks()
    t.tap(s, m["霸王茶姬(望京店)"], "列表里有「霸王茶姬(望京店)」，点进店铺。", alt=[s.find("霸王茶姬(望京店)")])
    s, m = chagee_shop()
    t.tap(s, m["选规格:伯牙绝弦"], "伯牙绝弦在热销第二个，点它下面的「选规格」。", alt=[m["伯牙绝弦"]])
    s, m = chagee_spec()
    t.tap(s, m["加入购物车"], "规格用默认的中杯、少冰、标准糖就行，点「加入购物车」。")

    # 16 淘宝
    t = Task("购物", "在淘宝搜充电宝，按销量排")
    s, m = taobao_home()
    t.tap(s, m["搜索框"], "淘宝首页，点顶部搜索框。", alt=[s.find("充电宝 20000毫安")])
    s, m = taobao_search(False)
    t.type(s, "清空输入框，输入「充电宝」。", 3)
    s, m = taobao_search(True)
    t.tap(s, m["搜索"], "已经输入「充电宝」，点右边的「搜索」。", alt=[m["充电宝"]])
    s, m = taobao_results()
    t.tap(s, m["销量"], "搜索结果出来了，排序条里点「销量」。")

    # 17 抖音搜索
    t = Task("内容", "在抖音搜一下北京美食探店")
    s, m = douyin_feed()
    t.tap(s, m["搜索"], "抖音首页在放视频，右上角有搜索图标，点「搜索」。")
    s, m = douyin_search(False)
    t.type(s, "搜索框已激活，输入「北京美食探店」。", 6)
    s, m = douyin_search(True)
    t.tap(s, m["搜索"], "已经输好，点右边的「搜索」。")

    # 18 支付宝乘车码
    t = Task("出行", "打开支付宝乘车码")
    s, m = alipay_home()
    t.tap(s, m["出行"], "支付宝首页，乘车码在「出行」里，点「出行」。", alt=[s.find("出行")])
    s, m = alipay_travel()
    t.tap(s, m["乘车码"], "出行页第一个就是「乘车码」，点它。", alt=[s.find("乘车码")])

    # 19 网易云
    t = Task("内容", "用网易云放一下每日推荐")
    s, m = cloudmusic_home()
    t.tap(s, m["每日推荐"], "网易云首页，点「每日推荐」。", alt=[s.find("每日推荐")])
    s, m = cloudmusic_daily()
    t.tap(s, m["播放全部"], "进入每日推荐了，点「播放全部」。")

    # 20 关闹钟
    t = Task("工具", "把早上七点半的闹钟关了")
    s, m = clock_alarms()
    t.tap(s, m["开关:上午 7:30"], "闹钟列表里「上午 7:30」开着，点它右边的开关关掉。")

    # 21 新建闹钟
    t = Task("工具", "定一个明早 7 点的闹钟")
    s, m = clock_alarms()
    t.tap(s, s.find("添加闹钟"), "右上角有「添加闹钟」，点它新建。")
    s, m = clock_new_alarm()
    t.swipe(s, "时间选择器要调到 7:00，滑动小时。")
    t.tap(s, m["保存"], "时间已经是上午 7:00，点「保存」。")


def main():
    build()
    for step in STEPS:
        sys.stdout.write(json.dumps(step, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    main()
