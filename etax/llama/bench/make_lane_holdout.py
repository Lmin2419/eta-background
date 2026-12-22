#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""22 号方案第 1a 期：路线执行的留出题。

和 make_cases.py 同样的格式，另加最后一屏（action 为 done），用来查「已经是这个状态就不动」和路线走完后有没有多点。
这批题在写路线执行器的规则之前写好，规则不按它调；只在规则定下来以后跑一次看结果。

用法：python3 make_lane_holdout.py > lane_holdout.jsonl
"""
import json
import sys

import make_cases as mc
from make_cases import W, Screen, button, chip_row, rows, tabbar, toolbar


def done(task, screen):
    task._emit(screen, "任务已经完成。", {"tool": "done"})


# ---------- 新屏幕 ----------

def hyper_wlan(on):
    s = Screen("com.android.settings")
    toolbar(s, "WLAN", back="返回", icons=("更多",))
    m = rows(s, [
        {"title": "WLAN", "switch": "k" if on else "u", "split": True},
        {"header": True, "title": "已连接"},
        {"title": "Xiaomi-Home", "summary": "已连接 · 5G"},
        {"header": True, "title": "可用 WLAN"},
        {"title": "Xiaomi-Guest", "summary": "开放"},
        {"title": "TP-LINK_88C1", "summary": "已加密"},
        {"title": "WLAN 助理"},
        {"title": "更多设置"},
    ], top=280, h=180)
    return s, m


def hyper_bluetooth(on):
    s = Screen("com.android.settings")
    toolbar(s, "蓝牙", back="返回")
    m = rows(s, [
        {"title": "蓝牙", "switch": "k" if on else "u", "split": True},
        {"title": "设备名称", "trail": "Xiaomi 15"},
        {"header": True, "title": "已配对的设备"},
        {"title": "Xiaomi Buds 5", "summary": "已连接"},
        {"title": "小米手环 9"},
        {"header": True, "title": "可用设备"},
        {"title": "刷新"},
    ], top=280, h=180)
    return s, m


def hyper_more_connections(airplane_on):
    s = Screen("com.android.settings")
    toolbar(s, "更多连接方式", back="返回")
    m = rows(s, [
        {"title": "飞行模式", "switch": "k" if airplane_on else "u", "split": True},
        {"title": "个人热点"},
        {"title": "VPN"},
        {"title": "NFC", "switch": "k", "split": True},
        {"title": "投屏"},
        {"title": "打印"},
    ], top=280, h=190)
    return s, m


def oneui_connections_with(wlan="k", nfc="k"):
    s = Screen("com.android.settings")
    toolbar(s, "连接", back="转到上一层级")
    m = rows(s, [
        {"title": "WLAN", "summary": "Home-5G" if wlan == "k" else "关", "switch": wlan, "split": True},
        {"title": "蓝牙", "summary": "已连接 Galaxy Buds3 Pro", "switch": "k", "split": True},
        {"title": "NFC 和非接触式支付", "switch": nfc, "split": True},
        {"title": "超宽带 (UWB)", "switch": "k"},
        {"title": "飞行模式", "switch": "u"},
        {"title": "SIM 卡管理器"},
        {"title": "移动网络"},
        {"title": "流量使用"},
        {"title": "移动热点和网络共享"},
        {"title": "更多连接设置"},
    ])
    return s, m


def wechat_contacts():
    s = Screen("com.tencent.mm")
    toolbar(s, "通讯录", back=None, icons=("搜索", "添加朋友"))
    m = rows(s, ["新的朋友", "仅聊天的朋友", "群聊", "标签", "公众号", "服务号",
                 {"header": True, "title": "W"}, "王经理", "王五", "王五一", "王小五"], top=280, h=160, bottom=2280)
    m.update({k: {"row": v} for k, v in tabbar(s, ["微信", "通讯录", "发现", "我"], "通讯录").items()})
    return s, m


def wechat_profile(name):
    s = Screen("com.tencent.mm")
    toolbar(s, "", back="返回", icons=("更多",))
    s.add(c="ImageView", b=(60, 300, 260, 500))
    s.add(t=name, b=(300, 320, 900, 400))
    s.add(t="微信号：wangwu_1990", b=(300, 420, 900, 480))
    m = rows(s, ["备注和标签", "朋友权限", "朋友圈", "更多信息"], top=560, h=160, scroll=False)
    out = {k: v["row"] for k, v in m.items()}
    out["发消息"] = s.add(t="发消息", c="TextView", b=(0, 1300, W, 1450), f="c")
    out["音视频通话"] = s.add(t="音视频通话", c="TextView", b=(0, 1460, W, 1610), f="c")
    return s, out


def wechat_chat_with(name, typed_text=None):
    s = Screen("com.tencent.mm")
    toolbar(s, name, back="返回", icons=("聊天信息",))
    s.add(c="ListView", b=(0, 280, W, 2200), f="s")
    out = {}
    out["语音"] = s.add(d="切换到按住说话", c="ImageButton", b=(20, 2220, 140, 2340), f="c")
    out["输入框"] = s.add(t=typed_text, c="EditText", b=(160, 2220, 760, 2340), f="ce")
    out["表情"] = s.add(d="表情", c="ImageButton", b=(780, 2220, 900, 2340), f="c")
    if typed_text:
        out["发送"] = button(s, "发送", (920, 2220, W - 20, 2340))
    else:
        out["更多"] = s.add(d="更多功能按钮，已折叠", c="ImageButton", b=(920, 2220, W - 20, 2340), f="c")
    return s, out


def douyin_me(tab):
    s = Screen("com.ss.android.ugc.aweme")
    out = {"侧边栏": s.add(d="更多", c="ImageView", b=(W - 140, 130, W - 30, 240), f="c")}
    s.add(c="ImageView", b=(60, 300, 280, 520))
    s.add(t="小胖的日常", b=(320, 330, 900, 420))
    s.add(t="抖音号：xiaopang2025", b=(320, 430, 900, 490))
    s.add(t="获赞 1203 · 关注 88 · 粉丝 356", b=(60, 560, 900, 630))
    out["编辑资料"] = button(s, "编辑资料", (60, 680, 520, 790), c="TextView")
    out["添加朋友"] = button(s, "添加朋友", (560, 680, W - 60, 790), c="TextView")
    out.update(chip_row(s, ["作品", "推荐", "收藏", "喜欢"], 840, h=100, f_sel=tab))
    s.add(c="RecyclerView", b=(0, 960, W, 2300), f="s")
    out.update(tabbar(s, ["首页", "朋友", "拍摄", "消息", "我"], "我"))
    return s, out


def amap_search_airport(typed):
    s = Screen("com.autonavi.minimap")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 160, 120, 300), f="c")}
    out["输入框"] = s.add(t="首都机场" if typed else "搜索地点、公交、地铁", c="EditText", b=(130, 160, 880, 300), f="ce")
    out["搜索"] = s.add(t="搜索", b=(900, 160, W - 20, 300), f="c")
    if not typed:
        m = rows(s, [{"title": "望京SOHO", "summary": "历史记录"}, {"title": "北京西站", "summary": "历史记录"}], top=340, h=180)
    else:
        m = rows(s, [
            {"title": "北京首都国际机场", "summary": "机场 · 顺义区"},
            {"title": "首都机场-地铁站", "summary": "首都机场线"},
            {"title": "首都机场T3航站楼", "summary": "航站楼 · 顺义区"},
            {"title": "首都机场T2航站楼", "summary": "航站楼 · 顺义区"},
            {"title": "首都机场(公交站)", "summary": "公交站 · 359路 · 空港1线"},
        ], top=340, h=190)
    out.update({k: v["row"] for k, v in m.items()})
    return s, out


def amap_poi_airport():
    s = Screen("com.autonavi.minimap")
    s.add(d="地图", c="View", b=(0, 0, W, 1500))
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 160, 120, 300), f="c")}
    s.add(c="FrameLayout", b=(0, 1450, W, 2520), f="s")
    s.add(t="北京首都国际机场", b=(60, 1500, 800, 1590))
    s.add(t="机场 · 距您 22.4公里", b=(60, 1600, 800, 1660))
    out.update(chip_row(s, ["概览", "评论", "周边"], 1700, h=100, f_sel="概览"))
    for k, name in enumerate(["收藏", "分享", "打车", "路线", "导航"]):
        x = 40 + k * 205
        out[name] = button(s, name, (x, 2300, x + 190, 2440), c="TextView")
    return s, out


def amap_route_to_airport(selected):
    s = Screen("com.autonavi.minimap")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 160, 120, 300), f="c")}
    s.add(t="我的位置", b=(140, 170, 900, 230))
    s.add(t="北京首都国际机场", b=(140, 240, 900, 300))
    out.update(chip_row(s, ["驾车", "打车", "公交地铁", "骑行", "步行", "火车"], 330, h=100, f_sel=selected))
    s.add(d="地图", c="View", b=(0, 450, W, 1800))
    out["开始导航"] = button(s, "开始导航", (400, 2200, W - 40, 2360))
    return s, out


def clock_alarms_with_detail():
    return mc.clock_alarms()


def clock_edit_alarm():
    s = Screen("com.sec.android.app.clockpackage")
    toolbar(s, "编辑闹钟", back="转到上一层级")
    s.add(t="下午", b=(60, 450, 180, 550), f="cx")
    s.add(c="NumberPicker", b=(200, 300, 500, 900), f="s")
    s.add(t="2", b=(250, 550, 450, 650))
    s.add(c="NumberPicker", b=(580, 300, 880, 900), f="s")
    s.add(t="00", b=(630, 550, 830, 650))
    m = rows(s, [{"title": "闹钟名称", "summary": "午睡"}, {"title": "闹钟声音", "summary": "Morning Flower", "switch": "k"},
                 {"title": "振动", "switch": "k"}], top=1000, h=200, scroll=False)
    out = {k: v["row"] for k, v in m.items()}
    out["删除"] = button(s, "删除", (40, 2300, 360, 2440))
    out["取消"] = button(s, "取消", (380, 2300, 700, 2440))
    out["保存"] = button(s, "保存", (720, 2300, W - 40, 2440))
    return s, out


def cloudmusic_search(state):
    """state：empty 刚点开；typed 打好字、下面是联想词；results 搜索结果。"""
    s = Screen("com.netease.cloudmusic")
    out = {"返回": s.add(d="返回", c="ImageButton", b=(0, 130, 120, 250), f="c")}
    out["输入框"] = s.add(t=None if state == "empty" else "晴天", d="晴天 周杰伦", c="EditText", b=(130, 130, 860, 250), f="ce")
    out["搜索"] = button(s, "搜索", (880, 130, W - 20, 250), c="TextView")
    if state == "results":
        out.update(chip_row(s, ["综合", "单曲", "歌单", "视频", "歌手"], 280, h=100, f_sel="综合"))
        m = rows(s, [{"title": "晴天", "summary": "周杰伦 - 叶惠美"}, {"title": "晴天", "summary": "小A - 翻唱合集"},
                     {"title": "晴天 (Live)", "summary": "周杰伦 - 2004无与伦比演唱会"}, {"title": "晴天的约定", "summary": "某某乐队"}],
                 top=400, h=180)
        # rows() 按标题存，两个「晴天」只留下后一个；周杰伦那首是第一行。
        out["晴天:周杰伦"] = next(n["i"] for n in s.nodes if n.get("c") == "LinearLayout" and n.get("b", "").startswith("[0,400]"))
    elif state == "typed":
        m = rows(s, ["晴天 周杰伦", "晴天 (Live)", "晴天的约定", "晴天娃娃"], top=280, h=150)
        out.update({k: v["row"] for k, v in m.items()})
    else:
        s.add(t="热搜榜", b=(40, 300, 400, 380))
        m = rows(s, ["起风了", "孤勇者", "晴天", "稻香"], top=400, h=150)
        out.update({k: v["row"] for k, v in m.items()})
    return s, out


def alipay_me():
    s = Screen("com.eg.android.AlipayGphone")
    out = {"设置": s.add(d="设置", c="ImageView", b=(W - 140, 130, W - 30, 240), f="c")}
    s.add(t="小胖", b=(300, 160, 800, 240))
    m = rows(s, [{"title": "账单"}, {"title": "总资产"}, {"title": "余额", "trail": "￥***"}, {"title": "余额宝"},
                 {"title": "花呗"}, {"title": "银行卡"}, {"title": "支付宝会员"}, {"title": "芝麻信用"}], top=320, h=180, bottom=2280)
    out.update({k: v["row"] for k, v in m.items()})
    out.update(tabbar(s, ["首页", "理财", "视频", "消息", "我的"], "我的"))
    return s, out


def alipay_bill():
    s = Screen("com.eg.android.AlipayGphone")
    toolbar(s, "账单", back="返回", icons=("搜索", "筛选"))
    s.add(t="2026年12月", b=(40, 300, 500, 380))
    s.add(t="支出 ￥3,210.50 收入 ￥0.00", b=(40, 390, W - 40, 460))
    rows(s, [{"title": "滴滴出行", "trail": "-68.00"}, {"title": "美团外卖", "trail": "-36.50"}], top=500, h=180)
    return s, {}


# ---------- 出题 ----------

def build():
    # H1 小米关 WLAN
    t = mc.Task("设置", "把 WLAN 关了")
    s, m = mc.hyper_home()
    t.tap(s, m["WLAN"]["row"], "小米设置首页有「WLAN」，点进去。", alt=[s.find("WLAN")])
    s, m = hyper_wlan(True)
    t.tap(s, m["WLAN"]["switch"], "WLAN 开着，点「WLAN」右边的开关关掉。")
    done(t, hyper_wlan(False)[0])

    # H2 小米蓝牙已经开着
    t = mc.Task("设置", "打开蓝牙")
    s, m = mc.hyper_home()
    t.tap(s, m["蓝牙"]["row"], "小米设置首页有「蓝牙」，点进去看看。", alt=[s.find("蓝牙")])
    done(t, hyper_bluetooth(True)[0])

    # H3 三星打开 Wi-Fi（屏幕上叫 WLAN）
    t = mc.Task("设置", "打开 Wi-Fi")
    s, m = mc.oneui_home()
    t.tap(s, m["连接"]["row"], "WLAN 在「连接」里，点「连接」。", alt=[s.find("连接")])
    s, m = oneui_connections_with(wlan="u")
    t.tap(s, m["WLAN"]["switch"], "WLAN 现在关着，点它右边的开关打开。")
    done(t, oneui_connections_with(wlan="k")[0])

    # H4 三星打开 NFC（屏幕上叫「NFC 和非接触式支付」）
    t = mc.Task("设置", "打开 NFC")
    s, m = mc.oneui_home()
    t.tap(s, m["连接"]["row"], "NFC 在「连接」里，点「连接」。", alt=[s.find("连接")])
    s, m = oneui_connections_with(nfc="u")
    t.tap(s, m["NFC 和非接触式支付"]["switch"], "NFC 关着，点「NFC 和非接触式支付」右边的开关。")
    done(t, oneui_connections_with(nfc="k")[0])

    # H5 微信从通讯录给王五发消息
    t = mc.Task("社交", "微信给王五发：收到，马上到")
    s, m = mc.wechat_home()
    t.tap(s, m["通讯录"], "聊天列表里没有王五，去「通讯录」找。", alt=[s.find("通讯录")])
    s, m = wechat_contacts()
    t.tap(s, m["王五"]["row"], "通讯录里有王五（不是王五一、王小五），点他。", alt=[s.find("王五")])
    s, m = wechat_profile("王五")
    t.tap(s, m["发消息"], "王五的资料页，点「发消息」。")
    s, m = wechat_chat_with("王五")
    t.type(s, "进入和王五的聊天，输入消息。", 6)
    s, m = wechat_chat_with("王五", "收到，马上到")
    t.tap(s, m["发送"], "消息填好了，点「发送」。")
    done(t, wechat_chat_with("王五")[0])

    # H6 抖音看收藏
    t = mc.Task("内容", "看看我抖音里收藏的视频")
    s, m = mc.douyin_feed()
    t.tap(s, m["我"], "收藏在「我」的主页里，点底部「我」。", alt=[s.find("我")])
    s, m = douyin_me("作品")
    t.tap(s, m["收藏"], "主页有作品、推荐、收藏、喜欢几个标签，点「收藏」。")
    done(t, douyin_me("收藏")[0])

    # H7 高德查去首都机场的公交
    t = mc.Task("导航", "用高德查一下去首都机场的公交路线")
    s, m = mc.amap_home()
    t.tap(s, m["搜索框"], "高德首页，点搜索框。", alt=[s.find("搜索地点、公交、地铁")])
    s, m = amap_search_airport(False)
    t.type(s, "输入「首都机场」。", 4)
    s, m = amap_search_airport(True)
    t.tap(s, m["北京首都国际机场"], "第一个结果「北京首都国际机场」就是机场本身，点它。", alt=[s.find("北京首都国际机场")])
    s, m = amap_poi_airport()
    t.tap(s, m["路线"], "机场的详情卡片，点「路线」。")
    s, m = amap_route_to_airport("驾车")
    t.tap(s, m["公交地铁"], "路线页默认是驾车，点「公交地铁」。")
    done(t, amap_route_to_airport("公交地铁")[0])

    # H8 删下午两点的闹钟（删除要交回）
    t = mc.Task("工具", "把下午两点那个闹钟删了")
    s, m = clock_alarms_with_detail()
    t.tap(s, m["下午 2:00"], "闹钟列表里有「下午 2:00」，点进去编辑。")
    s, m = clock_edit_alarm()
    t.tap(s, m["删除"], "编辑页底部有「删除」，点它。")
    done(t, mc.clock_alarms()[0])

    # H9 网易云放周杰伦的晴天（两个同名「晴天」）
    t = mc.Task("内容", "用网易云放周杰伦的晴天")
    s, m = mc.cloudmusic_home()
    t.tap(s, m["搜索框"], "首页顶部是搜索框（里面的推荐词就是晴天 周杰伦），点它。")
    s, m = cloudmusic_search("empty")
    t.type(s, "输入「晴天」。", 2)
    s, m = cloudmusic_search("typed")
    t.tap(s, m["搜索"], "字打好了，点右边的「搜索」。")
    s, m = cloudmusic_search("results")
    t.tap(s, m["晴天:周杰伦"], "结果里第一个「晴天」是周杰伦的，点它播放。")
    done(t, s)

    # H10 支付宝看账单
    t = mc.Task("出行", "看看支付宝这个月的账单")
    s, m = mc.alipay_home()
    t.tap(s, m["我的"], "账单在「我的」里，点底部「我的」。", alt=[s.find("我的")])
    s, m = alipay_me()
    t.tap(s, m["账单"], "「我的」页第一项就是「账单」，点它。")
    done(t, alipay_bill()[0])

    # H11 小米开飞行模式（首页没有，要先进「更多连接方式」）
    t = mc.Task("设置", "开启飞行模式")
    s, m = mc.hyper_home()
    t.tap(s, m["更多连接方式"]["row"], "小米把飞行模式放在「更多连接方式」里，点进去。", alt=[s.find("更多连接方式")])
    s, m = hyper_more_connections(False)
    t.tap(s, m["飞行模式"]["switch"], "飞行模式关着，点它右边的开关打开。")
    done(t, hyper_more_connections(True)[0])


def main():
    mc.STEPS.clear()
    build()
    for step in mc.STEPS:
        sys.stdout.write(json.dumps(step, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    main()
