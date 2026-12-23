package io.github.mangi.eta.agent.runtime

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** App 里没有「一次读回全部归档」这个动作了（会把内存用完）；测试数据小，核对时方便用。 */
internal fun AgentRunArchiveStore.list(context: Context): List<AgentRunArchiveStore.ArchivedRun> =
    runBlocking(Dispatchers.IO) { headers(context).mapNotNull { read(context, it.archiveRunId) } }
