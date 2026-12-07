package io.github.mangi.eta.ui.screens.desktop

import android.content.res.Resources
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopSchedule
import io.github.mangi.eta.agent.remote.DesktopScheduleTarget
import io.github.mangi.eta.agent.remote.DesktopScheduleTiming
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * 手机上新建或修改电脑定时任务时填的表。纯数据和校验，不碰界面，方便单测；
 * [timing] 和 [target] 换成发给插件的形状，填错时给出 [Problem]。
 */
internal data class DesktopScheduleDraft(
    val title: String = "",
    val prompt: String = "",
    val kind: Kind = Kind.Daily,
    /** `HH:mm` */
    val time: String = "09:00",
    /** 1 是周一，7 是周日。 */
    val weekdays: Set<Int> = setOf(1, 2, 3, 4, 5),
    val every: String = "1",
    val everyUnit: EveryUnit = EveryUnit.Hours,
    /** 一次性任务的日期 `yyyy-MM-dd`。 */
    val date: String = "",
    val cron: String = "0 9 * * 1-5",
    /** `new_once`、`new` 或 `session` */
    val targetKind: String = "new_once",
    val sessionId: String? = null,
    val cwd: String? = null,
    /** 修改时：电脑上原来的时间是手机不会编辑的形式（after、rrule），没动过就不发。 */
    val keepTiming: Boolean = false,
) {
    enum class Kind { Daily, Weekly, Every, Once, Cron }
    enum class EveryUnit(val seconds: Long) { Minutes(60), Hours(3_600), Days(86_400) }

    enum class Problem { Title, Prompt, Time, Weekdays, Interval, Date, Past, Cron, Session }

    sealed interface Checked {
        data class Ok(val timing: DesktopScheduleTiming?) : Checked
        data class Bad(val problem: Problem) : Checked
    }

    /** 校验整张表；时间不变（[keepTiming]）时 `Ok.timing` 为 null。 */
    fun check(zone: ZoneId, now: Instant): Checked {
        if (title.isBlank()) return Checked.Bad(Problem.Title)
        if (prompt.isBlank()) return Checked.Bad(Problem.Prompt)
        if (targetKind == "session" && sessionId.isNullOrBlank()) return Checked.Bad(Problem.Session)
        if (keepTiming) return Checked.Ok(null)
        return when (kind) {
            Kind.Daily -> clock(time)?.let { Checked.Ok(DesktopScheduleTiming.Daily(it, zone.id)) } ?: Checked.Bad(Problem.Time)
            Kind.Weekly -> {
                val clock = clock(time) ?: return Checked.Bad(Problem.Time)
                if (weekdays.isEmpty()) return Checked.Bad(Problem.Weekdays)
                Checked.Ok(DesktopScheduleTiming.Weekly(clock, zone.id, weekdays.filter { it in 1..7 }.sorted()))
            }
            Kind.Every -> {
                val count = every.trim().toLongOrNull()?.takeIf { it > 0 } ?: return Checked.Bad(Problem.Interval)
                Checked.Ok(DesktopScheduleTiming.Every(count * everyUnit.seconds))
            }
            Kind.Once -> {
                val clock = clock(time) ?: return Checked.Bad(Problem.Time)
                val day = runCatching { LocalDate.parse(date.trim()) }.getOrNull() ?: return Checked.Bad(Problem.Date)
                val at = LocalDateTime.of(day, LocalTime.parse(clock)).atZone(zone).toInstant()
                if (!at.isAfter(now)) return Checked.Bad(Problem.Past)
                Checked.Ok(DesktopScheduleTiming.At(at.toString()))
            }
            Kind.Cron -> {
                val expression = cron.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (expression.size != 5) Checked.Bad(Problem.Cron)
                else Checked.Ok(DesktopScheduleTiming.Cron(expression.joinToString(" "), zone.id))
            }
        }
    }

    fun target(): DesktopScheduleTarget = when (targetKind) {
        "session" -> DesktopScheduleTarget("session", sessionId = sessionId)
        "new" -> DesktopScheduleTarget("new", cwd = cwd)
        else -> DesktopScheduleTarget("new_once", cwd = cwd)
    }

    companion object {
        /** `H:mm`、`HH:mm`、`HHmm` 都认，返回 `HH:mm`。 */
        fun clock(value: String): String? {
            val text = value.trim().replace('：', ':')
            val match = Regex("^(\\d{1,2}):?(\\d{2})$").find(text) ?: return null
            val hours = match.groupValues[1].toInt()
            val minutes = match.groupValues[2].toInt()
            if (hours > 23 || minutes > 59) return null
            return "%02d:%02d".format(Locale.ROOT, hours, minutes)
        }

        /** 新建：明天这个钟点作为一次性任务的默认日期。 */
        fun blank(zone: ZoneId, now: Instant): DesktopScheduleDraft =
            DesktopScheduleDraft(date = now.atZone(zone).toLocalDate().plusDays(1).toString())

        /** 修改：把电脑上的任务填回表里。 */
        fun of(schedule: DesktopSchedule, zone: ZoneId, now: Instant): DesktopScheduleDraft {
            val rule = schedule.rule
            val base = blank(zone, now).copy(
                title = schedule.title,
                prompt = schedule.prompt,
                time = rule.clock ?: "09:00",
                targetKind = schedule.target.kind,
                sessionId = schedule.target.sessionId,
                cwd = schedule.target.cwd,
            )
            return when (schedule.kind) {
                "daily" -> base.copy(kind = Kind.Daily)
                "weekly" -> base.copy(kind = Kind.Weekly, weekdays = rule.weekdays.toSet())
                "every" -> {
                    val seconds = (rule.everySeconds ?: 3_600).coerceAtLeast(60)
                    val unit = EveryUnit.entries.lastOrNull { seconds % it.seconds == 0L } ?: EveryUnit.Minutes
                    base.copy(kind = Kind.Every, every = (seconds / unit.seconds).coerceAtLeast(1).toString(), everyUnit = unit)
                }
                "at" -> {
                    val at = schedule.scheduledAt?.let { runCatching { Instant.parse(it).atZone(zone) }.getOrNull() }
                    if (at == null) base.copy(kind = Kind.Once, keepTiming = true)
                    else base.copy(kind = Kind.Once, date = at.toLocalDate().toString(), time = "%02d:%02d".format(Locale.ROOT, at.hour, at.minute))
                }
                "cron" -> base.copy(kind = Kind.Cron, cron = rule.expression ?: base.cron)
                else -> base.copy(keepTiming = true)
            }
        }
    }
}

/** 定时任务的文字说明：规则、下次时间、投到哪里。 */
internal object DesktopScheduleText {
    fun rule(res: Resources, schedule: DesktopSchedule, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val rule = schedule.rule
        val clock = rule.clock
        val text = when (schedule.kind) {
            "daily" -> res.getString(R.string.desktop_schedule_rule_daily, clock.orEmpty())
            "weekly" -> when (rule.weekdays.toSet()) {
                (1..7).toSet() -> res.getString(R.string.desktop_schedule_rule_daily, clock.orEmpty())
                (1..5).toSet() -> res.getString(R.string.desktop_schedule_rule_workdays, clock.orEmpty())
                else -> res.getString(R.string.desktop_schedule_rule_weekly, weekdays(res, rule.weekdays, locale), clock.orEmpty())
            }
            "every" -> every(res, rule.everySeconds ?: 0)
            "after", "at" -> res.getString(R.string.desktop_schedule_rule_once)
            "cron" -> res.getString(R.string.desktop_schedule_rule_cron, rule.expression.orEmpty())
            else -> res.getString(R.string.desktop_schedule_rule_custom)
        }
        val foreign = rule.timeZone?.takeIf { it != zone.id && schedule.kind in setOf("daily", "weekly", "cron") }
        return if (foreign != null) "$text ($foreign)" else text
    }

    fun every(res: Resources, seconds: Long): String = when {
        seconds > 0 && seconds % 86_400 == 0L -> res.getQuantityString(R.plurals.desktop_schedule_every_days, (seconds / 86_400).toInt(), (seconds / 86_400).toInt())
        seconds > 0 && seconds % 3_600 == 0L -> res.getQuantityString(R.plurals.desktop_schedule_every_hours, (seconds / 3_600).toInt(), (seconds / 3_600).toInt())
        else -> res.getQuantityString(R.plurals.desktop_schedule_every_minutes, (seconds / 60).toInt().coerceAtLeast(1), (seconds / 60).toInt().coerceAtLeast(1))
    }

    fun weekdays(res: Resources, days: List<Int>, locale: Locale = Locale.getDefault()): String =
        days.filter { it in 1..7 }.sorted().joinToString(res.getString(R.string.speech_list_separator)) {
            DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale)
        }

    /** 「今天 09:00」「明天 09:00」或日期加时间。 */
    fun moment(res: Resources, iso: String?, zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now(), locale: Locale = Locale.getDefault()): String? {
        val at = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }?.atZone(zone) ?: return null
        val clock = "%02d:%02d".format(Locale.ROOT, at.hour, at.minute)
        val today = now.atZone(zone).toLocalDate()
        return when (at.toLocalDate()) {
            today -> res.getString(R.string.desktop_when_today, clock)
            today.plusDays(1) -> res.getString(R.string.desktop_when_tomorrow, clock)
            today.minusDays(1) -> res.getString(R.string.desktop_when_yesterday, clock)
            else -> at.format(DateTimeFormatter.ofPattern(res.getString(R.string.desktop_when_date_pattern), locale))
        }
    }

    fun target(res: Resources, target: DesktopScheduleTarget, sessionTitle: (String) -> String?): String = when (target.kind) {
        "session" -> res.getString(R.string.desktop_schedule_target_session_named,
            target.sessionId?.let(sessionTitle) ?: res.getString(R.string.desktop_schedule_target_session))
        "new" -> res.getString(R.string.desktop_schedule_target_new)
        else -> res.getString(R.string.desktop_schedule_target_new_once)
    }

    fun problem(res: Resources, problem: DesktopScheduleDraft.Problem): String = res.getString(when (problem) {
        DesktopScheduleDraft.Problem.Title -> R.string.desktop_schedule_problem_title
        DesktopScheduleDraft.Problem.Prompt -> R.string.desktop_schedule_problem_prompt
        DesktopScheduleDraft.Problem.Time -> R.string.desktop_schedule_problem_time
        DesktopScheduleDraft.Problem.Weekdays -> R.string.desktop_schedule_problem_weekdays
        DesktopScheduleDraft.Problem.Interval -> R.string.desktop_schedule_problem_interval
        DesktopScheduleDraft.Problem.Date -> R.string.desktop_schedule_problem_date
        DesktopScheduleDraft.Problem.Past -> R.string.desktop_schedule_problem_past
        DesktopScheduleDraft.Problem.Cron -> R.string.desktop_schedule_problem_cron
        DesktopScheduleDraft.Problem.Session -> R.string.desktop_schedule_problem_session
    })

    /** 列表里的排序：进行中在前（按下次时间），再是暂停的，最后是已结束的。 */
    fun ordered(items: List<DesktopSchedule>): List<DesktopSchedule> =
        items.sortedWith(compareBy<DesktopSchedule> { if (it.active) 0 else if (it.paused) 1 else 2 }.thenBy { it.scheduledAt ?: "~" }.thenBy { it.title })
}
