package io.github.mangi.eta

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.ChatMessageItem
import io.github.mangi.eta.ui.markdown.*
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.theme.EtaTheme

@Composable
internal fun AnswerScene38(index: Int) {
    val (question, answer) = answerSamples38[index]
    val style = rememberMarkdownStyle(MarkdownTone.Answer)
    // Warm the static cache so a screenshot never captures unparsed source.
    remember(answer, style.inline) { staticMarkdownDocumentCache.parse(answer, style.inline) }
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(vertical = 24.dp)) {
        ChatMessageItem(UserMessageUi("question-$index", question), {}, {}, {}, false)
        Spacer(Modifier.height(24.dp))
        ChatMessageItem(AgentMessageUi("answer-$index", answer), {}, {}, {}, false, showMessageActions = true)
    }
}

internal val answerSamples38 = listOf(
    "换了手机，照片怎么搬过去？" to """
# 先拿五张照片试一下

挑一张原图、一张截图、一张实况照片和两段视频。用两部手机自带的迁移工具传一遍，确认拍摄时间、分辨率和声音都还在，再搬整个相册。

## 迁移前
1. 检查新手机剩余空间。原相册占45GB，至少再多留5GB。
2. 两部手机都接电，暂时关掉省电模式。
3. 如果相册开了云同步，先确认原件存在哪儿。

### 什么时候清空旧机

> 新机离线也能打开原图，再考虑清理旧机。先留一份独立备份。
""".trim(),
    "怎么把读书会录音做成纪要？" to """
# 先给录音分段

一小时的讨论里，真正需要找回的通常是**决定和分歧**。先做目录，再逐段核对原话。

## 第一遍只记时间

- 00:00　选书理由，保留书名和推荐人。
- 08:30　第二章的两种理解，各记一句。
- 43:20　下次分工，核实日期和负责人。

## 第二遍补证据

听不清的姓名先写「待确认」。保留对应时间点，发给本人核对，不凭上下文猜测。分享前先征得发言人同意。
""".trim(),
    "如何做一杯不发苦的手冲？" to """
# 先固定水量和时间

用15g咖啡粉、240mL水，水温从90°C开始。今天只调整研磨粗细，其他条件都保持一样。

## 分三次注水

1. 先注45mL，让所有粉都湿透，等30秒。
2. 继续注到150mL，尽量别冲到滤纸。
3. 等水面略低，再补到240mL。

---

如果放凉后仍然发苦，下次把研磨调粗一格。流速太快又发酸，再往回调半格。
""".trim(),
    "家里的 Wi-Fi 总在书房断开。" to """
# 先区分信号和网络

站到路由器旁边，用同一部手机分别打开两个常用网站。如果这里也慢，先检查宽带状态。

## 只有书房很慢

把路由器从金属柜里拿出来，尽量放到高处。中间隔两堵墙时，可以试试2.4GHz频段。

### 怎么判断有没有改善

每次只改一项。在书桌前连续打两次视频电话，记下断开次数和时间，比只看信号格更有用。
""".trim(),
    "通勤 8 公里，选折叠车还是普通单车？" to """
# 需要换乘才优先折叠车

要是全程骑完8km，普通单车的坐姿和通过性通常更合适。先确认停车条件，再看重量。

| 场景 | 折叠车 | 普通单车 |
| --- | --- | --- |
| 上楼 | 方便收拢 | 占空间 |
| 碎石路 | 较颠 | 更稳 |
| 短途接驳 | 灵活 | 看车位 |

## 试车时

背上平常的包骑十分钟。试着推过窄门、抬上两级楼梯，再决定要不要为折叠结构多花钱。
""".trim(),
    "电子书选 6 英寸还是 10 英寸？" to """
# 看你读的文件

**小说选小屏，整页论文选大屏。** 关键区别在于文字能否重新排版。

## 6 英寸适合通勤

EPUB可以调字号，放大以后段落会自动换行。单手握持也更轻松。

## 10 英寸适合标注

扫描版PDF需要保留原页布局。在小屏上，一行公式可能要来回拖动才能读完。

> 去店里带一份自己的双栏论文，试着读完一页，再看图表的小字。
""".trim(),
    "两款移动电源，哪款适合带出门？" to """
# 日常背包选轻的

以下按你给的参数比较。标称容量基于电芯电压，转换损耗会影响实际充电次数。

| 型号 | 标称容量 | 重量 | 最高输出 | 价格 |
| --- | ---: | ---: | ---: | ---: |
| A | 10000mAh | 185g | 20W | ¥99 |
| B | 20000mAh | 365g | 65W | ¥219 |

## 哪种情况选 B

如果笔记本支持USB-C充电，且经常在没有插座的地方工作两小时以上，再考虑较大款。记得核对线材规格。
""".trim(),
    "周末只有半天，去博物馆还是植物园？" to """
# 下雨去博物馆，晴天去植物园

两边往返时间接近。按你说的孩子午后要睡觉，**上午只排一个地方**会轻松很多。

## 博物馆

优先看常设展，先查预约时段，选两件展品慢慢看。别把临展也塞进去。

## 植物园

沿水边走短环线，约1.6km。带放大镜找三种叶脉，回来把它们画在同一张纸上。

---

最晚十一点半离开，可以赶在午餐高峰前回家。
""".trim(),
    "搬家前最后一天还有什么要做？" to """
# 把第一晚要用的单独装箱

这一箱自己带走，放到新家门边。封箱前用手机拍一张，省得晚上翻找。

## 随身带

- [ ] 钥匙、门禁卡、证件
- [ ] 充电器、眼镜和常用药
- [ ] 一套床品、毛巾、换洗衣服

## 交接前

1. 抄下水电表读数，连同日期拍照。
2. 逐个拉开抽屉，检查门后和柜顶。
3. 和房东核对押金退还方式，留好书面记录。
""".trim(),
    "明早第一次出摊，帮我列清单。" to """
# 开摊前试卖一次

请朋友当第一位顾客，走一遍挑选、付款、装袋和找零。缺什么当场补上。

## 放在手边

- 标价牌、收款码、记号笔
- 小号和中号纸袋各20只
- 夹子、胶带、一块干布

## 收摊要留的记录

| 项目 | 数量 |
| --- | ---: |
| 带出 | 50 |
| 售出 | 32 |
| 余货 | 18 |

把赠品和损坏的商品另外记一笔，方便核对。
""".trim(),
    "租房看房时容易漏什么？" to """
# 带着这张清单走一圈

约在下班高峰看房，顺便体验通勤路线。离开前站在关着窗的卧室里听一分钟。

## 当场检查

- 同时开厨房和浴室的水龙头，看看水压。
- 看窗框、床头和柜子背面有无水渍。
- 问清燃气、物业和网络费用。

### 留下文字记录

> 口头说好的维修项目，写清谁负责、哪天修好以及没有修好怎么办。
""".trim(),
    "给 30 人的线下讲座做个开场检查表。" to """
# 开场前留二十分钟

## 提前 20 分钟

1. 用讲者自己的电脑接投影，确认16:9画面没有裁边。
2. 从最后一排看最小一行字，试听麦克风。
3. 备份一份PDF到会场电脑。

## 提前 5 分钟

- 给迟到的人留侧边座位。
- 把手机调成勿扰，关闭屏幕通知。
- 在白板上写好提问方式和结束时间。

最后确认疏散通道畅通，再开门。
""".trim(),
    "周六从上海出发，下午三点到西湖。" to """
# 留半小时给西湖边的步道

建议坐早上八点左右从上海虹桥出发的高铁。以下按九点到杭州东估算，车次以[铁路售票网站](https://www.12306.cn/)为准。

## 上午先去湖滨

1. 换乘地铁1号线，在龙翔桥下车。
2. 沿平海路向西步行约400米，到湖滨公园。
3. 在附近吃午饭。

## 下午去断桥

沿湖走到断桥约2km，拍照休息算在内，留出50分钟。下雨时直接在湖滨等朋友。
""".trim(),
    "带父母去苏州，两天怎么安排？" to """
# 每天只逛一座园子

把容易排队的地方放到上午。下午留给喝茶和休息，不在巷子里赶路。

## 第一天，拙政园和平江路

- 09:00　从已预约的入口进园。
- 11:30　附近吃面，回住处休息。
- 16:00　沿河走一小段，找有靠背的座位。

## 第二天，留园附近

午饭前结束游览。下午的返程车提前一小时到站，给检查行李和找电梯留时间。
""".trim(),
    "在厦门转车有四个小时，能去海边吗？" to """
# 先扣掉返程时间

如果两趟车都在厦门站，可以考虑短暂停留。若要跨站去厦门北，建议留在车站附近。

| 安排 | 预留 |
| --- | ---: |
| 寄存和取包 | 30分钟 |
| 往返交通 | 90分钟 |
| 进站候车 | 60分钟 |
| 海边散步 | 60分钟 |

## 什么时候往回走

到海边就设闹钟。路上已经用掉一小时，散步时间就缩短十五分钟。
""".trim(),
    "Plan a quiet morning in Kyoto with no long walks." to """
# Start by the river

Take a short walk along the Kamo River before the streets fill up. Pick a spot near a bridge so you can turn back easily.

## Keep the route short

1. **08:30** Take a taxi to the river.
2. **09:00** Walk about 500m on level ground.
3. **09:30** Stop for tea and a light breakfast.

### If it rains

Skip the riverbank. Choose a café with a window seat and stay until the rain passes.
""".trim(),
    "Kotlin 里怎样算出一周的平均步数？" to """
# 先区分零和没记录

0表示当天确实没有走路。空值表示手机没有记录，计算平均数时可以先跳过。

~~~kotlin
val days = listOf(3500, null, 0, 4200)
val known = days.filterNotNull()
val mean = known.takeIf { it.isNotEmpty() }
    ?.average()
~~~

## 为什么先判断空列表

所有天都缺记录时，界面应显示「暂无数据」。把空值当零会把平均数拉低，也会让用户误以为记录完整。
""".trim(),
    "解释一下 Python 中的切片。" to """
# 右边界不包含在内

拿周一到周五的排班举例。下标从0开始，取第二天到第四天时，结束位置写4。

~~~python
days = ["一", "二", "三", "四", "五"]
middle = days[1:4]
last_two = days[-2:]
~~~

## 两种常用写法

- 省略左边，从开头开始。
- 省略右边，一直取到末尾。

想要隔一天取一次，在第二个冒号后面写2。原列表不会改变。
""".trim(),
    "怎么找出订单数最多的三个城市？" to """
# 按城市分组，再排序

先排除取消的订单。假定订单表里每行对应一个订单，城市名已经统一。

~~~sql
SELECT city, COUNT(*) AS n
FROM orders
WHERE status = 'paid'
GROUP BY city
ORDER BY n DESC, city ASC
LIMIT 3;
~~~

## 并列怎么办

示例用城市名作第二个排序条件，所以结果最多三行。希望并列第三的城市都保留时，可以用窗口函数计算名次。
""".trim(),
    "浏览器里如何显示文件大小？" to """
# 先把字节换成合适的单位

这里用十进制单位，1MB等于一百万字节。小于1MB的文件显示KB，避免小文件全写成0MB。

~~~javascript
function sizeLabel(bytes) {
  if (bytes < 1000) return bytes + " B";
  if (bytes < 1000000) return (bytes / 1000).toFixed(1) + " KB";
  return (bytes / 1000000).toFixed(1) + " MB";
}
~~~

## 试两个边界

输入999应显示999 B，输入1000应显示1.0 KB。实际上传时，仍然用原始字节数比较大小限制。
""".trim(),
)
