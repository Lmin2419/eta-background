// Android render fixture, ScheduledTeamPagesRenderTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// The preview SDK stubs getStringSync. Match the zh-Hans render samples in
// pang_line_tasks.json. scheduleDelivery49.test.ts guards against drift.
export const scheduleSamples:Record<string,string>={
  "scheduled_cooldown_hours": "%1$d 小时",
  "scheduled_cooldown_minutes": "%1$d 分钟",
  "scheduled_preset_evening_briefing_name": "每日晚间简报",
  "scheduled_preset_evening_briefing_prompt": "整理一份简洁清晰的今日晚间简报：\n1. 检查今天的重要通知记录，挑出我可能忽略、需要跟进的事项（忽略营销广告和无关系统提示）；\n2. 查看明天的日历安排，列出关键时间点与需要提前准备的事；\n3. 简要点评今天的应用使用分布（如有权限）。\n输出控制在一屏可读完的篇幅，重点前置。",
  "scheduled_preset_morning_digest_name": "工作日晨间早报",
  "scheduled_preset_morning_digest_prompt": "为我准备今日晨间早报：\n1. 查看今天的日历日程与待办提醒；\n2. 结合当前位置或常用城市查询今天天气与穿衣/出行建议；\n3. 如果长期记忆中有我正在持续关注的项目或主题，顺带提醒关键进展。\n语气自然简练，直接给重点。",
  "scheduled_preset_web_watcher_name": "网页动态雷达",
  "scheduled_preset_web_watcher_prompt": "请帮我巡检目标网页的最新动态（请在此替换为你要盯的网址或主题）：\n- 读取当前页面最新内容，与任务小记事本中记录的上次状态对比；\n- 如果没有任何实质更新，调用 scheduled_task_report 标记 no_change 保持静默；\n- 如果发现新公告、价格变动或状态变化，更新小记事本并用简短结论汇报具体变动内容。",
  "scheduled_preset_weekly_review_name": "每周手机复盘",
  "scheduled_preset_weekly_review_prompt": "帮我做一次轻量级的本周复盘：\n1. 汇总本周的应用使用时长变化与主要耗时应用；\n2. 检查设备存储空间和明显的大文件/异常占用（如当前权限允许）；\n3. 总结 3 条具体、不空泛的下周优化建议。\n客观陈述观察到的事实，不要过度臆测。",
  "scheduled_schedule_wifi": "连上 Wi-Fi「%1$s」时"
};
