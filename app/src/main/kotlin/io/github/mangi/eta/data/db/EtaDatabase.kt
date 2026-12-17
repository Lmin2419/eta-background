package io.github.mangi.eta.data.db

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        AgentTextChunkEntity::class,
        ConversationEntity::class,
        ConversationGroupEntity::class,
        ConversationContextCheckpointEntity::class,
        ConversationMessageEntity::class,
        MessageSearchEntry::class,
        ConversationStateEntity::class,
        ProviderEntity::class,
        ProviderModelEntity::class,
        RuntimeResultEntity::class,
        RuntimeArchiveRunEntity::class,
        RuntimeArchiveEventEntity::class,
        RuntimeInFlightRunEntity::class,
        RuntimeInFlightEventEntity::class,
        SkillRegistryEntity::class,
        McpServerEntity::class,
        CharacterEntity::class,
        UserPersonaEntity::class,
        ScheduledTaskEntity::class,
        ScheduledTaskRunEntity::class,
        SubagentSessionEntity::class,
    ],
    version = 40,
    exportSchema = false,
)
internal abstract class EtaDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun providerDao(): ProviderDao
    abstract fun runtimeRunDao(): RuntimeRunDao
    abstract fun skillDao(): SkillDao
    abstract fun mcpServerDao(): McpServerDao
    abstract fun characterDao(): CharacterDao
    abstract fun scheduledTaskDao(): ScheduledTaskDao
    abstract fun subagentSessionDao(): SubagentSessionDao
    abstract fun projectDao(): ProjectDao

    companion object {
        @Volatile
        private var instance: EtaDatabase? = null

        private val testDatabases = java.util.concurrent.ConcurrentHashMap<Context, EtaDatabase>()

        fun get(context: Context): EtaDatabase {
            testDatabases[context.applicationContext]?.let { return it }
            return instance ?: synchronized(this) {
                instance ?: build(context, "eta.db").also { instance = it }
            }
        }

        private fun build(context: Context, name: String): EtaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                EtaDatabase::class.java,
                name,
            )
                .addMigrations(
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18,
                    MIGRATION_18_19,
                    MIGRATION_19_20,
                    MIGRATION_20_21,
                    MIGRATION_21_22,
                    MIGRATION_22_23,
                    MIGRATION_23_24,
                    MIGRATION_24_25,
                    MIGRATION_25_26,
                    MIGRATION_26_27,
                    MIGRATION_27_28,
                    MIGRATION_28_29,
                    MIGRATION_29_30,
                    MIGRATION_30_31,
                    MIGRATION_31_32,
                    MIGRATION_32_33,
                    MIGRATION_33_34,
                    MIGRATION_34_35,
                    MIGRATION_35_36,
                    MIGRATION_36_37,
                    MIGRATION_37_38,
                    MIGRATION_38_39,
                    MIGRATION_39_40,
                )
                .addCallback(object : Callback() {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        createTextChunkCleanup(db)
                        createSubagentCleanup(db)
                        MessageSearchIndex.installTriggers(db)
                    }
                    override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        createTextChunkCleanup(db)
                        createSubagentCleanup(db)
                        MessageSearchIndex.installTriggers(db)
                    }
                })
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()

        @VisibleForTesting
        internal fun openForTests(context: Context, databaseName: String) {
            val app = context.applicationContext
            synchronized(this) {
                check(!testDatabases.containsKey(app)) { "Test database already open" }
                testDatabases[app] = build(app, databaseName)
            }
        }

        @VisibleForTesting
        internal fun closeForTests(context: Context) {
            synchronized(this) { testDatabases.remove(context.applicationContext)?.close() }
        }

        @VisibleForTesting
        internal fun closeForTests() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }

        internal val MIGRATION_19_20 = Migration(19, 20) { database ->
            database.execSQL("ALTER TABLE conversation_context_checkpoints ADD COLUMN journal_json TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE runtime_inflight_runs ADD COLUMN transcript_json TEXT NOT NULL DEFAULT '[]'")
            database.execSQL("CREATE TABLE IF NOT EXISTS agent_text_chunks (" +
                "owner_table TEXT NOT NULL, owner_id TEXT NOT NULL, field TEXT NOT NULL, " +
                "chunk_index INTEGER NOT NULL, content TEXT NOT NULL, " +
                "PRIMARY KEY(owner_table, owner_id, field, chunk_index))")
            database.execSQL("UPDATE conversation_context_checkpoints SET journal_json = history_json")
            HistoryPayloadMigration.migrate(database)
            createTextChunkCleanup(database)
        }

        internal val MIGRATION_20_21 = Migration(20, 21) { database ->
            database.execSQL("ALTER TABLE conversations ADD COLUMN roleplay_json TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE conversations ADD COLUMN revisions_json TEXT NOT NULL DEFAULT ''")
            listOf("runtime_results", "runtime_archive_runs", "runtime_inflight_runs").forEach { table ->
                database.execSQL("ALTER TABLE $table ADD COLUMN rewrite_target_message_id TEXT")
            }
            database.execSQL("CREATE TABLE IF NOT EXISTS roleplay_characters (" +
                "id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, card_json TEXT NOT NULL, " +
                "avatar_path TEXT, archived INTEGER NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)")
            database.execSQL("CREATE TABLE IF NOT EXISTS roleplay_user_persona (" +
                "id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, description TEXT NOT NULL)")
            createTextChunkCleanup(database)
        }

        internal val MIGRATION_21_22 = Migration(21, 22) { database ->
            database.execSQL("ALTER TABLE conversations ADD COLUMN model_id TEXT")
        }

        /**
         * 合入上游 3.4.x 的性能统计（上游 24→25）与上下文缓存复用（上游 25→26）。
         * 我们的 24、25 已用于归档与分组，所以把上游这两步需要的列合并为本地的 25→26；
         * 上游的 is_pinned 不需要（我们用 pinned_at）。
         */
        internal val MIGRATION_25_26 = Migration(25, 26) { database ->
            listOf(
                "step_count INTEGER", "llm_ms INTEGER", "tool_ms INTEGER", "ttft_ms INTEGER",
                "ttft_steps INTEGER", "decode_ms INTEGER", "decode_tokens INTEGER",
                "cache_write_tokens INTEGER", "compaction_archive_id TEXT",
            ).forEach { column -> database.execSQL("ALTER TABLE conversation_messages ADD COLUMN $column") }
        }

        internal val MIGRATION_24_25 = Migration(24, 25) { database ->
            database.execSQL("ALTER TABLE conversations ADD COLUMN pinned_at INTEGER")
            database.execSQL("ALTER TABLE conversations ADD COLUMN group_id TEXT")
            database.execSQL("CREATE TABLE IF NOT EXISTS conversation_groups (" +
                "id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, sort_order INTEGER NOT NULL, " +
                "collapsed INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL)")
        }

        internal val MIGRATION_23_24 = Migration(23, 24) { database ->
            database.execSQL("ALTER TABLE conversations ADD COLUMN archived_at INTEGER")
        }

        internal val MIGRATION_22_23 = Migration(22, 23) { database ->
            database.execSQL("ALTER TABLE model_providers ADD COLUMN auth_mode TEXT NOT NULL DEFAULT 'api_key'")
        }

        internal val MIGRATION_26_27 = Migration(26, 27) { database ->
            database.execSQL("ALTER TABLE mcp_servers ADD COLUMN tools_truncation_reason TEXT")
        }

        internal val MIGRATION_27_28 = Migration(27, 28) { database ->
            database.execSQL("ALTER TABLE model_providers ADD COLUMN vertex_project TEXT NOT NULL DEFAULT ''")
            database.execSQL("ALTER TABLE model_providers ADD COLUMN vertex_location TEXT NOT NULL DEFAULT 'global'")
        }

        internal val MIGRATION_28_29 = Migration(28, 29) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS scheduled_tasks (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "prompt TEXT NOT NULL, " +
                    "enabled INTEGER NOT NULL, " +
                    "trigger_kind TEXT NOT NULL, " +
                    "schedule_json TEXT NOT NULL, " +
                    "misfire_policy TEXT NOT NULL, " +
                    "misfire_window_minutes INTEGER NOT NULL, " +
                    "quiet_hours_json TEXT NOT NULL, " +
                    "delivery_mode TEXT NOT NULL, " +
                    "session_mode TEXT NOT NULL, " +
                    "dedicated_conversation_key TEXT, " +
                    "model_id TEXT, " +
                    "reasoning_effort TEXT, " +
                    "capabilities_json TEXT NOT NULL, " +
                    "timeout_seconds INTEGER NOT NULL, " +
                    "memo TEXT NOT NULL, " +
                    "memo_updated_at INTEGER NOT NULL, " +
                    "next_run_at INTEGER, " +
                    "last_run_at INTEGER, " +
                    "last_status TEXT, " +
                    "last_summary TEXT NOT NULL, " +
                    "consecutive_failures INTEGER NOT NULL, " +
                    "auto_disabled_reason TEXT, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_tasks_enabled_next_run_at " +
                    "ON scheduled_tasks (enabled, next_run_at)"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS scheduled_task_runs (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "task_id TEXT NOT NULL, " +
                    "trigger_source TEXT NOT NULL, " +
                    "scheduled_for_at INTEGER, " +
                    "started_at INTEGER NOT NULL, " +
                    "finished_at INTEGER, " +
                    "status TEXT NOT NULL, " +
                    "summary TEXT NOT NULL, " +
                    "notified INTEGER NOT NULL, " +
                    "archive_conversation_key TEXT, " +
                    "model_label TEXT NOT NULL, " +
                    "FOREIGN KEY(task_id) REFERENCES scheduled_tasks(id) ON DELETE CASCADE)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_task_runs_task_id_started_at " +
                    "ON scheduled_task_runs (task_id, started_at)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_scheduled_task_runs_status " +
                    "ON scheduled_task_runs (status)"
            )
        }

        internal val MIGRATION_29_30 = Migration(29, 30) { database ->
            database.execSQL(
                "ALTER TABLE scheduled_tasks ADD COLUMN show_running_notification INTEGER NOT NULL DEFAULT 0"
            )
        }

        internal val MIGRATION_32_33 = Migration(32, 33) { db -> MessageSearchIndex.migrate(db) }
        /** Existing rows stay visible, including after an interrupted upgrade. */
        internal val MIGRATION_34_35 = Migration(34, 35) { db ->
            val alreadyAdded = db.query("PRAGMA table_info(conversations)").use { cursor ->
                val column = cursor.getColumnIndexOrThrow("name")
                generateSequence { if (cursor.moveToNext()) cursor.getString(column) else null }.any { it == "deleted_at" }
            }
            if (!alreadyAdded) db.execSQL("ALTER TABLE conversations ADD COLUMN deleted_at INTEGER")
        }

        /** C6 任务链：定时任务「做完接着做」哪一个。 */
        internal val MIGRATION_33_34 = Migration(33, 34) { db ->
            // 已有这一列（中途失败后重试等）时不重复加，否则 ALTER 报错、整个库打不开。
            val exists = db.query("PRAGMA table_info(scheduled_tasks)").use { cursor ->
                val nameColumn = cursor.getColumnIndexOrThrow("name")
                generateSequence { if (cursor.moveToNext()) cursor.getString(nameColumn) else null }.any { it == "then_task_id" }
            }
            if (!exists) db.execSQL("ALTER TABLE scheduled_tasks ADD COLUMN then_task_id TEXT")
        }

        internal val MIGRATION_31_32 = Migration(31, 32) { database ->
            for (table in listOf("conversation_messages", "runtime_results", "runtime_archive_runs")) {
                database.execSQL("ALTER TABLE $table ADD COLUMN savings_model TEXT")
                database.execSQL("ALTER TABLE $table ADD COLUMN savings_default TEXT")
            }
        }

        internal val MIGRATION_30_31 = Migration(30, 31) { database ->
            database.execSQL(
                "ALTER TABLE conversation_messages ADD COLUMN sources_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        /** 28.6（跟上游 2fdbc05c 的 v33）：单个模型可以改用别的协议、别的地址。 */
        internal val MIGRATION_35_36 = Migration(35, 36) { db ->
            val existing = db.query("PRAGMA table_info(provider_models)").use { cursor ->
                val column = cursor.getColumnIndexOrThrow("name")
                generateSequence { if (cursor.moveToNext()) cursor.getString(column) else null }.toSet()
            }
            if ("api_protocol_override" !in existing) {
                db.execSQL("ALTER TABLE provider_models ADD COLUMN api_protocol_override TEXT")
            }
            if ("base_url_override" !in existing) {
                db.execSQL("ALTER TABLE provider_models ADD COLUMN base_url_override TEXT")
            }
        }

        /**
         * 上游 v34（527d4769）的最大输出上限与 v35（b5787d1f）的 Chat 思考字段名，合成我们的 v37。
         * 都只在内部用，不在编辑页显示。
         */
        internal val MIGRATION_36_37 = Migration(36, 37) { db ->
            val existing = db.query("PRAGMA table_info(provider_models)").use { cursor ->
                val column = cursor.getColumnIndexOrThrow("name")
                generateSequence { if (cursor.moveToNext()) cursor.getString(column) else null }.toSet()
            }
            if ("max_output_tokens" !in existing) db.execSQL("ALTER TABLE provider_models ADD COLUMN max_output_tokens INTEGER")
            if ("reasoning_field" !in existing) db.execSQL("ALTER TABLE provider_models ADD COLUMN reasoning_field TEXT")
        }


        /**
         * v38（上游 c623e39e 的 v36）：子智能体会话落盘，空闲时不占内存、可在后续轮次续接。
         * 删除对话时一并清理（见 [createSubagentCleanup]）。
         */
        internal val MIGRATION_37_38 = Migration(37, 38) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS subagent_sessions (" +
                    "id TEXT NOT NULL, " +
                    "session_scope_key TEXT NOT NULL, " +
                    "subagent_id TEXT NOT NULL, " +
                    "conversation_id TEXT, " +
                    "parent_tool_call_id TEXT NOT NULL, " +
                    "description TEXT NOT NULL, " +
                    "prompt TEXT NOT NULL, " +
                    "readonly_mode INTEGER NOT NULL, " +
                    "forked_context INTEGER NOT NULL, " +
                    "model_id TEXT NOT NULL, " +
                    "model_display_name TEXT NOT NULL, " +
                    "status TEXT NOT NULL, " +
                    "stop_reason TEXT NOT NULL, " +
                    "transcript_json TEXT NOT NULL, " +
                    "steps_json TEXT NOT NULL, " +
                    "output_text TEXT NOT NULL, " +
                    "error_text TEXT, " +
                    "usage_json TEXT NOT NULL, " +
                    "total_tool_steps INTEGER NOT NULL, " +
                    "has_sensitive_reads INTEGER NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY(id))"
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_subagent_sessions_session_scope_key_subagent_id " +
                    "ON subagent_sessions(session_scope_key, subagent_id)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_subagent_sessions_conversation_id " +
                    "ON subagent_sessions(conversation_id)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_subagent_sessions_updated_at " +
                    "ON subagent_sessions(updated_at)"
            )
            createTextChunkCleanup(database)
            createSubagentCleanup(database)
        }

        private fun createSubagentCleanup(database: androidx.sqlite.db.SupportSQLiteDatabase) {
            if (!hasTable(database, "subagent_sessions")) return
            database.execSQL(
                "CREATE TRIGGER IF NOT EXISTS conversations_subagent_cleanup AFTER DELETE ON conversations " +
                    "BEGIN DELETE FROM subagent_sessions WHERE conversation_id = OLD.id OR session_scope_key = OLD.id; END"
            )
        }

        private fun hasTable(database: androidx.sqlite.db.SupportSQLiteDatabase, name: String): Boolean =
            database.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?",
                arrayOf(name),
            ).use { it.moveToFirst() }

        /**
         * v39（上游 c092c8f0 的 v32「项目」）：我们已有的对话分组就是项目，
         * 在分组表上补项目说明、工作目录和更新时间，不另建一张项目表，对话仍用 group_id 归属。
         */
        internal val MIGRATION_38_39 = Migration(38, 39) { db ->
            val existing = db.query("PRAGMA table_info(conversation_groups)").use { cursor ->
                val column = cursor.getColumnIndexOrThrow("name")
                generateSequence { if (cursor.moveToNext()) cursor.getString(column) else null }.toSet()
            }
            if ("instructions" !in existing) {
                db.execSQL("ALTER TABLE conversation_groups ADD COLUMN instructions TEXT NOT NULL DEFAULT ''")
            }
            if ("working_dir_kind" !in existing) {
                db.execSQL("ALTER TABLE conversation_groups ADD COLUMN working_dir_kind TEXT NOT NULL DEFAULT 'none'")
            }
            if ("working_dir_path" !in existing) {
                db.execSQL("ALTER TABLE conversation_groups ADD COLUMN working_dir_path TEXT")
            }
            if ("updated_at" !in existing) {
                db.execSQL("ALTER TABLE conversation_groups ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE conversation_groups SET updated_at = created_at")
            }
        }

        /**
         * v40（上游 b6308e2c 的 v37）：模型可覆写最大输出长度。目录给的 max_output_tokens 不动，
         * 用户填的存在新列里，留空回落目录默认；远端刷新模型列表时保留用户填的值。
         */
        internal val MIGRATION_39_40 = Migration(39, 40) { db ->
            val existing = db.query("PRAGMA table_info(provider_models)").use { cursor ->
                val column = cursor.getColumnIndexOrThrow("name")
                generateSequence { if (cursor.moveToNext()) cursor.getString(column) else null }.toSet()
            }
            if ("max_output_tokens_override" !in existing) {
                db.execSQL("ALTER TABLE provider_models ADD COLUMN max_output_tokens_override INTEGER")
            }
        }

        private fun createTextChunkCleanup(database: androidx.sqlite.db.SupportSQLiteDatabase) {
            mapOf("runtime_results" to "run_id", "runtime_archive_runs" to "archive_run_id",
                "runtime_inflight_runs" to "run_id", "conversation_context_checkpoints" to "conversation_id",
                "conversation_messages" to "id", "conversations" to "id",
                "mcp_servers" to "id")
                .plus(if (database.version >= 21 || hasTable(database, "roleplay_characters")) {
                    mapOf("roleplay_characters" to "id", "roleplay_user_persona" to "id")
                } else emptyMap())
                .plus(if (database.version >= 38 || hasTable(database, "subagent_sessions")) {
                    mapOf("subagent_sessions" to "id")
                } else emptyMap())
                .forEach { (table, key) ->
                    database.execSQL("CREATE TRIGGER IF NOT EXISTS ${table}_text_cleanup AFTER DELETE ON $table " +
                        "BEGIN DELETE FROM agent_text_chunks WHERE owner_table = '$table' AND owner_id = OLD.$key; END")
                }
        }

        internal val MIGRATION_18_19 = Migration(18, 19) { database ->
            listOf("runtime_results", "runtime_archive_runs", "runtime_inflight_runs").forEach { table ->
                database.execSQL("ALTER TABLE $table ADD COLUMN context_snapshot_json TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE $table ADD COLUMN operation TEXT NOT NULL DEFAULT 'chat'")
            }
        }

        internal val MIGRATION_6_7 = Migration(6, 7) { database ->
            database.execSQL(
                "ALTER TABLE runtime_results ADD COLUMN transcript_json TEXT NOT NULL DEFAULT '[]'"
            )
            database.execSQL(
                "ALTER TABLE runtime_archive_runs ADD COLUMN transcript_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        internal val MIGRATION_16_17 = Migration(16, 17) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS mcp_servers (" +
                    "id TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "url TEXT NOT NULL, " +
                    "enabled INTEGER NOT NULL, " +
                    "protocol_mode TEXT NOT NULL, " +
                    "authorization_type TEXT NOT NULL, " +
                    "tools_json TEXT NOT NULL, " +
                    "enabled_tool_names_json TEXT NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "sort_order INTEGER NOT NULL, " +
                    "last_refreshed_at INTEGER, " +
                    "last_protocol_version TEXT, " +
                    "PRIMARY KEY(id))"
            )
        }

        internal val MIGRATION_17_18 = Migration(17, 18) { database ->
            database.execSQL("ALTER TABLE mcp_servers ADD COLUMN tools_expire_at INTEGER")
        }

        internal val MIGRATION_7_8 = Migration(7, 8) { database ->
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN " +
                    "applied_runtime_run_ids_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        internal val MIGRATION_8_9 = Migration(8, 9) { database ->
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN source TEXT NOT NULL DEFAULT 'manual'"
            )
            database.execSQL(
                "UPDATE provider_models SET source = 'catalog' WHERE is_built_in = 1"
            )
            // 旧版“添加自定义模型”会在打开编辑框时提前落下一条空记录。
            database.execSQL("DELETE FROM provider_models WHERE TRIM(model_id) = ''")
            // 只清理由旧版“新建对话”产生、且用户从未真正使用或命名过的占位记录。
            database.execSQL(
                "DELETE FROM conversations " +
                    "WHERE title = '新对话' " +
                    "AND TRIM(history_json) = '[]' " +
                    "AND TRIM(applied_runtime_run_ids_json) = '[]' " +
                    "AND NOT EXISTS (" +
                    "SELECT 1 FROM conversation_messages " +
                    "WHERE conversation_messages.conversation_id = conversations.id)"
            )
            database.execSQL(
                "DELETE FROM conversation_state WHERE selected_conversation_id NOT IN " +
                    "(SELECT id FROM conversations)"
            )
        }

        internal val MIGRATION_9_10 = Migration(9, 10) { database ->
            database.execSQL(
                "ALTER TABLE conversations ADD COLUMN " +
                    "reasoning_effort TEXT NOT NULL DEFAULT 'default'"
            )
            database.execSQL(
                "UPDATE conversations SET reasoning_effort = " +
                    "CASE WHEN thinking_enabled = 1 THEN 'default' ELSE 'off' END"
            )
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN " +
                    "reasoning_capabilities_json TEXT NOT NULL DEFAULT 'null'"
            )
        }

        internal val MIGRATION_10_11 = Migration(10, 11) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS conversation_context_checkpoints (" +
                    "conversation_id TEXT NOT NULL, " +
                    "history_json TEXT NOT NULL, " +
                    "PRIMARY KEY(conversation_id), " +
                    "FOREIGN KEY(conversation_id) REFERENCES conversations(id) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            database.execSQL(
                "INSERT INTO conversation_context_checkpoints (conversation_id, history_json) " +
                    "SELECT id, history_json FROM conversations"
            )
            // SQL 内搬移完整正文；后续分块迁移负责行大小，不能因旧字段过大丢弃历史。
            database.execSQL("UPDATE conversations SET history_json = '[]'")
        }

        internal val MIGRATION_11_12 = Migration(11, 12) { database ->
            database.execSQL(
                "ALTER TABLE conversation_messages ADD COLUMN " +
                    "is_edited INTEGER NOT NULL DEFAULT 0"
            )
        }

        internal val MIGRATION_12_13 = Migration(12, 13) { database ->
            database.execSQL(
                "ALTER TABLE model_providers ADD COLUMN " +
                    "hosted_web_search_enabled INTEGER NOT NULL DEFAULT 0"
            )
        }

        internal val MIGRATION_13_14 = Migration(13, 14) { database ->
            database.execSQL(
                "ALTER TABLE runtime_archive_runs ADD COLUMN " +
                    "user_image_previews_json TEXT NOT NULL DEFAULT '[]'"
            )
        }

        internal val MIGRATION_14_15 = Migration(14, 15) { database ->
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN context_window_override INTEGER"
            )
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN reasoning_override INTEGER"
            )
            database.execSQL(
                "ALTER TABLE provider_models ADD COLUMN " +
                    "reasoning_capabilities_override_json TEXT NOT NULL DEFAULT 'null'"
            )
        }

        internal val MIGRATION_15_16 = Migration(15, 16) { database ->
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS runtime_inflight_runs (" +
                    "run_id TEXT NOT NULL, " +
                    "owner_instance_id TEXT NOT NULL, " +
                    "handoff_id TEXT NOT NULL, " +
                    "handoff_source TEXT NOT NULL, " +
                    "handoff_payload TEXT NOT NULL, " +
                    "dismiss_entry_surface INTEGER NOT NULL, " +
                    "created_at INTEGER NOT NULL, " +
                    "updated_at INTEGER NOT NULL, " +
                    "PRIMARY KEY(run_id))"
            )
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS runtime_inflight_events (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "run_id TEXT NOT NULL, " +
                    "sort_index INTEGER NOT NULL, " +
                    "event_json TEXT NOT NULL, " +
                    "FOREIGN KEY(run_id) REFERENCES runtime_inflight_runs(run_id) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS index_runtime_inflight_events_run_id " +
                    "ON runtime_inflight_events(run_id)"
            )
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS " +
                    "index_runtime_inflight_events_run_id_sort_index " +
                    "ON runtime_inflight_events(run_id, sort_index)"
            )
        }
    }
}
