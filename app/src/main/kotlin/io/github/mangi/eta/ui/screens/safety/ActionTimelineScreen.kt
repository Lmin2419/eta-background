package io.github.mangi.eta.ui.screens.safety

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalConfiguration
import java.io.File
import java.time.format.FormatStyle
import org.json.JSONObject
import io.github.mangi.eta.ui.components.EtaAnimatedContent
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.tween
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaSymbols

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.safety.ActionTimeline
import io.github.mangi.eta.agent.safety.TimelineEntry
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.agent.operate.ReviewArchive
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 一条记录用一句话说出来（「打开「微信」」「点了「发送」」「输入了 12 个字」）。 */
@Composable
internal fun timelineAction(entry: TimelineEntry): String = when (entry.tool) {
    "launch_app" -> stringResource(R.string.timeline_launch, entry.detail)
    "open_uri" -> stringResource(R.string.timeline_open_uri, entry.detail)
    "tap", "tap_element" -> if (entry.detail.isBlank()) stringResource(R.string.timeline_tap_blank)
        else stringResource(R.string.timeline_tap, entry.detail)
    "long_press", "long_press_element" -> if (entry.detail.isBlank()) stringResource(R.string.timeline_long_press_blank)
        else stringResource(R.string.timeline_long_press, entry.detail)
    "type_text" -> stringResource(R.string.timeline_type, entry.detail.toIntOrNull() ?: 0)
    "press_key" -> stringResource(R.string.timeline_key, entry.detail)
    else -> stringResource(R.string.timeline_swipe)
}

private fun appLabel(context: Context, pkg: String?): String? {
    if (pkg.isNullOrBlank()) return null
    return runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}

/** 17.2「AI 操作记录」：只存在这台手机上，不含输入的文字和截图；按天分组，新的在前；可以全部清除。 */
@Composable
internal fun ActionTimelineScreen(onBack: () -> Unit, entries: (() -> List<TimelineEntry>)? = null) {
    val context = LocalContext.current
    val version by ActionTimeline.changes.collectAsState()
    // 还没读完时什么都不说，不先闪一下「没有记录」。
    val loaded by produceState<List<TimelineEntry>?>(null, version) {
        value = withContext(Dispatchers.IO) { entries?.invoke() ?: ActionTimeline.recent() }
    }
    val items = loaded.orEmpty()
    val labels by produceState(emptyMap<String, String>(), items) {
        value = withContext(Dispatchers.IO) {
            items.mapNotNull { it.packageName }.distinct().associateWith { appLabel(context, it) ?: it }
        }
    }
    val runs by produceState(emptyList<File>(), version) {
        value = withContext(Dispatchers.IO) { if (entries == null) ReviewArchive.recent() else emptyList() }
    }
    val scope = rememberCoroutineScope()
    var review by remember { mutableStateOf<ReviewFile?>(null) }
    var extra by remember { mutableStateOf(ReviewArchive.enhanced) }
    var confirmClear by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val locale = LocalConfiguration.current.locales[0]
    val weekday = remember(locale) { DateTimeFormatter.ofPattern("EEE", locale) }
    val dayFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    val todayLabel = stringResource(R.string.timeline_today)
    val yesterdayLabel = stringResource(R.string.timeline_yesterday)
    fun dateLabel(day: LocalDate): String = when (today.toEpochDay() - day.toEpochDay()) {
        0L -> todayLabel
        1L -> yesterdayLabel
        in 2L..6L -> day.format(weekday)
        else -> day.format(dayFormat)
    }
    val timeFormat = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val byDay = items.groupBy { Instant.ofEpochMilli(it.atMs).atZone(zone).toLocalDate() }

    // 点开一次任务像翻页一样推进来，退回去时列表还停在原来的位置。
    val motion = EtaTheme.motion
    val places = rememberSaveableStateHolder()
    EtaAnimatedContent(review, contentKey = { it != null }, transitionSpec = {
        val opening = targetState != null
        val spec = tween<IntOffset>(motion.page, easing = motion.pageEasing)
        (slideInHorizontally(spec) { if (opening) it else -it / 4 } togetherWith slideOutHorizontally(spec) { if (opening) -it / 4 else it })
            .apply { targetContentZIndex = if (opening) 1f else 0f }.using(null)
    }, label = "timeline_review") { shown ->
        places.SaveableStateProvider(shown?.file?.name.orEmpty()) {
            if (shown != null) ReviewPlayer(shown) { review = null }
            else MiuixScaffoldPage(title = stringResource(R.string.timeline_title), onBack = onBack) {
                item(key = "review-setting") {
                    EtaListGroup {
                        EtaSwitchPreference(stringResource(R.string.review_keep), extra, {
                            extra = it
                            ReviewArchive.enhanced = it
                        }, summary = stringResource(R.string.review_limits))
                    }
                }
                item(key = "intro") {
                    Text(stringResource(R.string.timeline_intro, ActionTimeline.MAX), Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                        style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                }
                if (runs.isNotEmpty()) item(key = "runs") {
                    EtaListGroup(title = stringResource(R.string.review_title)) {
                        runs.forEach { file ->
                            val date = Instant.ofEpochMilli(file.lastModified()).atZone(zone)
                            EtaArrowPreference(title = dateLabel(date.toLocalDate()) + " " + timeFormat.format(date), onClick = {
                                scope.launch {
                                    review = withContext(Dispatchers.IO) { runCatching {
                                        require(file.length() in 1..4_000_000)
                                        ReviewFile(file, JSONObject(file.readText()))
                                    }.getOrNull() }
                                }
                            })
                        }
                    }
                }
                if (loaded != null && items.isEmpty() && runs.isEmpty()) item(key = "empty") { ListEmptyState(stringResource(R.string.timeline_empty), icon = EtaSymbols.History,
                            action = { EtaButton(stringResource(R.string.action_back), onBack) }) }
                byDay.forEach { (day, dayItems) ->
                    item(key = "day-$day") {
                        val title = dateLabel(day)
                        EtaListGroup(title = title) {
                            dayItems.forEach { entry ->
                                TimelineRow(entry, timeFormat.format(Instant.ofEpochMilli(entry.atMs).atZone(zone)),
                                    entry.packageName?.let { labels[it] ?: it })
                            }
                        }
                    }
                }
                if (items.isNotEmpty() || runs.isNotEmpty()) item(key = "clear") {
                    EtaListGroup {
                        EtaArrowPreference(title = stringResource(R.string.timeline_clear),
                            startAction = { EtaPreferenceIcon(EtaSymbols.DeleteSweep, tint = EtaPreferenceColors.Pink) },
                            onClick = { confirmClear = true })
                    }
                }
            }
        }
    }

    EtaCouiDialog(show = confirmClear, title = stringResource(R.string.timeline_clear_title), message = null,
        onDismissRequest = { confirmClear = false }, closeText = stringResource(R.string.action_cancel)) {
        MiuixDialogActions(confirmText = stringResource(R.string.timeline_clear_confirm), destructive = true,
            onCancel = { confirmClear = false },
            onConfirm = { confirmClear = false; ActionTimeline.clear() })
    }
}

@Composable
private fun TimelineRow(entry: TimelineEntry, time: String, app: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(time, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, modifier = Modifier.padding(top = 2.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(timelineAction(entry), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(app, if (entry.background) stringResource(R.string.timeline_background) else null)
            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val badge = when (entry.outcome) {
            TimelineEntry.Outcome.PROTECTED -> R.string.timeline_outcome_protected
            TimelineEntry.Outcome.CONFIRM -> R.string.timeline_outcome_confirm
            TimelineEntry.Outcome.FAILED -> R.string.timeline_outcome_failed
            TimelineEntry.Outcome.DONE -> null
        }
        if (badge != null) Text(stringResource(badge),
            Modifier.clip(RoundedCornerShape(50)).background(EtaTheme.colors.surfaceSunken).padding(horizontal = 8.dp, vertical = 3.dp),
            style = EtaTheme.type.caption,
            color = if (entry.outcome == TimelineEntry.Outcome.FAILED) EtaTheme.colors.dangerText else EtaTheme.colors.textSecondary)
    }
}

private data class ReviewFile(val file: File, val task: JSONObject)

@Composable
private fun ReviewPlayer(review: ReviewFile, onClose: () -> Unit) {
    val task = review.task
    val overview = ReviewOverview38.from(task)
    val count = overview.recordedCount
    if (count == 0) {
        BackHandler(onBack = onClose)
        MiuixScaffoldPage(title = stringResource(R.string.review_title), onBack = onClose) {
            item { ReviewOverviewHeader(overview) }
            task.optJSONObject("phase_ms")?.let { phases ->
                item { ReviewPhaseBreakdown39(phases, task.opt("elapsed")) }
            }
        }
        return
    }
    val steps = task.getJSONArray("steps")
    val pager = rememberPagerState(initialPage = if (overview.finalStatus == ReviewFinalStatus.DONE) 0 else count - 1) { count }
    var play by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(play) {
        if (play) {
            if (pager.currentPage == count - 1) pager.scrollToPage(0)
            while (pager.currentPage < count - 1) {
                kotlinx.coroutines.delay(1_600L)
                pager.animateScrollToPage(pager.currentPage + 1)
            }
            play = false
        }
    }
    BackHandler(onBack = onClose)
    MiuixScaffoldPage(title = stringResource(R.string.review_title), onBack = onClose) {
        item { ReviewOverviewHeader(overview) }
        task.optJSONObject("phase_ms")?.let { phases ->
            item { ReviewPhaseBreakdown39(phases, task.opt("elapsed")) }
        }
        item {
            HorizontalPager(pager, Modifier.fillMaxWidth()) { pos ->
                val step = steps.getJSONObject(pos)
                val detail = task.optJSONObject("detail")
                val frame = detail?.optJSONObject("frames")?.optJSONObject(pos.toString())
                    ?: detail?.takeIf { pos == count - 1 && it.has("jpeg") }
                val image by produceState<Bitmap?>(null, pos, review.file) {
                    value = withContext(Dispatchers.Default) {
                        val jpeg = frame?.optString("jpeg").orEmpty()
                        if (jpeg.isBlank()) null else runCatching {
                            val data = Base64.decode(jpeg, Base64.NO_WRAP)
                            BitmapFactory.decodeByteArray(data, 0, data.size)
                        }.getOrNull()
                    }
                }
                Box(Modifier.fillMaxWidth().padding(16.dp).height(210.dp)
                    .background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusMd)) {
                    ScreenMap(step, image, frame)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("${pager.currentPage + 1} / $count", color = EtaTheme.colors.textSecondary)
                EtaButton(stringResource(if (play) R.string.review_pause else R.string.review_play), { play = !play })
            }
        }
        item { ExportReview(task) }
        items(count) { i ->
            val s = steps.getJSONObject(i)
            val active = i == pager.currentPage
            val reason = when (s.optString("result")) {
                "NO_CHANGE", "UNCHANGED" -> R.string.review_nochange
                "LOOPING" -> R.string.review_loop
                "SENSITIVE", "PERMISSION_REQUIRED" -> R.string.review_private
                "CONFUSED" -> R.string.review_unsure
                "DONE", "RETURNED" -> R.string.review_done
                "SKIPPED" -> R.string.review_skipped
                "STILL_LOADING" -> R.string.review_loading
                "USER_MESSAGE" -> R.string.review_interrupt
                else -> R.string.review_stop
            }
            Column(Modifier.fillMaxWidth().clickable {
                play = false
                scope.launch { pager.animateScrollToPage(i) }
            }.padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text("${i + 1}   " + stringResource(reason),
                    color = if (active) EtaTheme.colors.textPrimary else EtaTheme.colors.textSecondary,
                    style = EtaTheme.type.rowTitle)
                val why = when (s.optString("why")) {
                        "menu" -> R.string.review_menu
                        "back" -> R.string.review_back
                        "toggle" -> R.string.review_toggle
                        "fill" -> R.string.review_fill
                        "seek" -> R.string.review_seek
                        "settle" -> R.string.review_settle
                        "matched" -> R.string.review_match
                        "visual" -> R.string.review_point
                        "navigate" -> R.string.review_move
                        else -> R.string.review_inspect
                    }
                Text(stringResource(why), color = EtaTheme.colors.textSecondary)
                if (active) {
                    Text(listOf(s.optString("decision"), s.optJSONArray("calls")?.join(" → ")?.replace("\"", "").orEmpty(),
                        s.optString("result"), "${s.optLong("ms")} ms").filter { it.isNotEmpty() }.joinToString(" · "),
                        style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun ReviewOverviewHeader(overview: ReviewOverview38) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val status = stringResource(overview.finalStatus.label)
        val code = overview.finalStatus.knownCode
        Text(
            if (code == null) stringResource(R.string.review_final_status, status)
            else stringResource(R.string.review_final_status_code, status, code),
            style = EtaTheme.type.rowTitle,
            color = EtaTheme.colors.textPrimary,
        )
        if (overview.reachedRecordingLimit) {
            Text(
                stringResource(R.string.review_recording_limit, ReviewOverview38.RECORDING_LIMIT),
                style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textSecondary,
            )
        } else if (overview.recordedCount == 0) {
            Text(
                stringResource(R.string.review_no_recorded_steps),
                style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun ScreenMap(step: JSONObject, image: Bitmap?, frame: JSONObject?) {
    val colors = EtaTheme.colors
    val bitmap = remember(image) { image?.asImageBitmap() }
    val nodes = step.getJSONArray("nodes")
    Canvas(Modifier.fillMaxSize().padding(8.dp)) {
        val all = (0 until nodes.length()).map { nodes.getJSONObject(it) }
        val w = frame?.optInt("width")?.takeIf { it > 0 } ?: image?.width ?: all.maxOfOrNull { it.getJSONArray("box").optInt(2) } ?: 1
        val h = frame?.optInt("height")?.takeIf { it > 0 } ?: image?.height ?: all.maxOfOrNull { it.getJSONArray("box").optInt(3) } ?: 1
        val k = minOf(size.width / w.coerceAtLeast(1), size.height / h.coerceAtLeast(1))
        val origin = Offset((size.width - w * k) / 2, (size.height - h * k) / 2)
        val mark = step.optInt("target", -1)
        var point: Offset? = null
        if (bitmap != null) drawImage(bitmap, dstOffset = IntOffset(origin.x.toInt(), origin.y.toInt()),
            dstSize = IntSize((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1)))
        for (node in all) {
            val box = node.getJSONArray("box")
            if (box.length() != 4) continue
            val start = origin + Offset(box.getInt(0) * k, box.getInt(1) * k)
            val end = origin + Offset(box.getInt(2) * k, box.getInt(3) * k)
            if (start.x >= end.x || start.y >= end.y) continue
            if (bitmap == null) drawRect(if (node.optBoolean("click")) colors.textSecondary else colors.outlineStrong, start,
                Size(end.x - start.x, end.y - start.y), style = Stroke(1.dp.toPx()))
            if (mark >= 0 && node.optInt("i") == mark) point = (start + end) / 2f
        }
        if (step.optInt("x", -1) >= 0) point = origin + Offset(step.optInt("x") * k * w / 999, step.optInt("y") * k * h / 999)
        point?.let { drawCircle(colors.accent, 8.dp.toPx(), it, style = Stroke(2.dp.toPx())) }
    }
}

@Composable
private fun ExportReview(task: JSONObject) {
    var include by remember(task) { mutableStateOf(false) }
    var notice by remember(task) { mutableStateOf(0) }
    var approved by remember(task) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val snapshot = approved
        approved = null
        if (snapshot != null && uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                        it.write(snapshot)
                    }
                }.isSuccess
            }
            notice = if (saved) R.string.review_saved else R.string.review_failed
        }
    }
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.review_safe), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        if (task.has("detail")) {
            EtaSwitchPreference(stringResource(R.string.review_sensitive), include, { include = it })
            if (include) {
                Text(stringResource(R.string.review_warning), color = EtaTheme.colors.dangerText)
                Text(task.getJSONObject("detail").getJSONArray("labels").join(" · "),
                    color = EtaTheme.colors.textPrimary)
            }
        }
        EtaButton(stringResource(R.string.review_export), {
            approved = ReviewArchive.export(task, include)
            picker.launch("eta-screen-review.json")
        }, enabled = approved == null)
        if (notice != 0) Text(stringResource(notice), color = EtaTheme.colors.textSecondary)
    }
}
