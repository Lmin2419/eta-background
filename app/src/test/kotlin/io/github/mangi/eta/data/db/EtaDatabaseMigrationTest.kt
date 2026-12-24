package io.github.mangi.eta.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import io.github.mangi.eta.data.model.ModelSource
import io.github.mangi.eta.data.model.ProjectWorkingDirKind
import io.github.mangi.eta.data.model.toProject
import io.github.mangi.eta.data.model.ProviderAuthModes
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EtaDatabaseMigrationTest {
    @Test
    fun migration6To24PreservesDataAndMovesCompleteConversationContext() {
        val context = RuntimeEnvironment.getApplication() as Context
        val databaseName = "migration-${UUID.randomUUID()}.db"
        createVersion6Database(context, databaseName)

        val migration16To17WithMcpData = Migration(16, 17) { database ->
            EtaDatabase.MIGRATION_16_17.migrate(database)
            database.execSQL(
                "INSERT INTO mcp_servers (id, name, url, enabled, protocol_mode, " +
                    "authorization_type, tools_json, enabled_tool_names_json, created_at, " +
                    "sort_order, last_refreshed_at, last_protocol_version) VALUES " +
                    "('mcp-1', 'MCP', 'http://127.0.0.1:8787/mcp', 1, 'auto', 'none', " +
                    "'[]', '[]', 1, 0, 2, '2026-07-28')"
            )
        }

        val database = Room.databaseBuilder(context, EtaDatabase::class.java, databaseName)
            .addMigrations(
                EtaDatabase.MIGRATION_6_7,
                EtaDatabase.MIGRATION_7_8,
                EtaDatabase.MIGRATION_8_9,
                EtaDatabase.MIGRATION_9_10,
                EtaDatabase.MIGRATION_10_11,
                EtaDatabase.MIGRATION_11_12,
                EtaDatabase.MIGRATION_12_13,
                EtaDatabase.MIGRATION_13_14,
                EtaDatabase.MIGRATION_14_15,
                EtaDatabase.MIGRATION_15_16,
                migration16To17WithMcpData,
                EtaDatabase.MIGRATION_17_18,
                EtaDatabase.MIGRATION_18_19,
                EtaDatabase.MIGRATION_19_20,
                EtaDatabase.MIGRATION_20_21,
                EtaDatabase.MIGRATION_21_22,
                EtaDatabase.MIGRATION_22_23,
                EtaDatabase.MIGRATION_23_24,
                EtaDatabase.MIGRATION_24_25,
                EtaDatabase.MIGRATION_25_26,
                EtaDatabase.MIGRATION_26_27,
                EtaDatabase.MIGRATION_27_28,
                EtaDatabase.MIGRATION_28_29,
                EtaDatabase.MIGRATION_29_30,
                EtaDatabase.MIGRATION_30_31,
                EtaDatabase.MIGRATION_31_32, EtaDatabase.MIGRATION_32_33, EtaDatabase.MIGRATION_33_34, EtaDatabase.MIGRATION_34_35, EtaDatabase.MIGRATION_35_36, EtaDatabase.MIGRATION_36_37, EtaDatabase.MIGRATION_37_38, EtaDatabase.MIGRATION_38_39, EtaDatabase.MIGRATION_39_40,
            )
            .build()
        try {
            val result = runBlocking(Dispatchers.IO) {
                database.runtimeRunDao().run { runtimeResult(pendingResultHeaders(8).single().runId)!! }
            }
            assertEquals("", result.contextSnapshotJson)
            assertEquals("chat", result.operation)
            val archive = runBlocking(Dispatchers.IO) {
                database.runtimeRunDao().run { archivedRun(archivedRunHeaders().single().archiveRunId)!!.run }
            }
            val conversations = runBlocking(Dispatchers.IO) {
                database.conversationDao().conversations()
            }
            val retainedCheckpoint = runBlocking(Dispatchers.IO) {
                database.conversationDao().contextCheckpoint("conv-1")
            }
            val oversizedCheckpoint = runBlocking(Dispatchers.IO) {
                database.conversationDao().contextCheckpoint("conv-oversized")
            }
            val clearedLegacyHistory = database.openHelper.readableDatabase
                .query("SELECT history_json FROM conversations WHERE id = 'conv-oversized'")
                .use { cursor ->
                    check(cursor.moveToFirst())
                    cursor.getString(0)
                }
            val provider = runBlocking(Dispatchers.IO) {
                database.providerDao().providerById("provider-1")!!.toDomain()
            }
            val migratedMessage = runBlocking(Dispatchers.IO) {
                database.conversationDao().messages().single()
            }
            val inFlightRuns = runBlocking(Dispatchers.IO) {
                database.runtimeRunDao().inFlightRuns()
            }
            val mcpServers = runBlocking(Dispatchers.IO) {
                database.mcpServerDao().servers()
            }

            assertEquals("保留的结果", result.content)
            assertEquals("[]", result.transcriptJson)
            assertEquals("保留的归档", archive.content)
            assertEquals("[]", archive.transcriptJson)
            assertEquals("[]", archive.userImagePreviewsJson)
            assertEquals(
                setOf("conv-1", "conv-enabled", "conv-custom-empty", "conv-oversized"),
                conversations.mapTo(mutableSetOf()) { it.id },
            )
            assertEquals(
                "[{\"role\":\"user\",\"content\":\"保留上下文\"}]",
                retainedCheckpoint?.historyJson,
            )
            assertEquals("[\"${"x".repeat(140_000)}\"]", oversizedCheckpoint?.historyJson)
            assertEquals(oversizedCheckpoint?.historyJson, oversizedCheckpoint?.journalJson)
            assertEquals("[]", clearedLegacyHistory)
            assertEquals("[]", conversations.first { it.id == "conv-1" }.appliedRuntimeRunIdsJson)
            assertEquals("", conversations.first { it.id == "conv-1" }.roleplayJson)
            assertEquals("", conversations.first { it.id == "conv-1" }.revisionsJson)
            assertEquals(emptyList<CharacterEntity>(), runBlocking(Dispatchers.IO) { database.characterDao().characters() })
            assertEquals("off", conversations.first { it.id == "conv-1" }.reasoningEffort)
            assertEquals(null, conversations.first { it.id == "conv-1" }.modelId)
            conversations.forEach { assertEquals(null, it.archivedAt) }

            // v39：分组带项目字段；对话通过 group_id 归属项目；删项目只解绑对话、保留历史。
            runBlocking(Dispatchers.IO) {
                val dao = database.conversationDao()
                dao.insertConversationGroups(
                    listOf(
                        ConversationGroupEntity(
                            id = "proj-1",
                            name = "Eta 研发",
                            sortOrder = 0,
                            createdAt = 10L,
                            instructions = "遵循仓库规范",
                            workingDirKind = "workspace",
                            workingDirPath = "eta",
                            updatedAt = 20L,
                        ),
                    ),
                )
                dao.updateGroupId("conv-1", "proj-1")
                assertEquals("proj-1", dao.conversationGroupId("conv-1"))
                val project = database.projectDao().projectForConversation("conv-1")?.toProject()
                assertEquals(ProjectWorkingDirKind.WORKSPACE, project?.workingDirKind)
                assertEquals("eta", project?.workingDirPath)
                assertEquals("遵循仓库规范", project?.instructions)
                dao.deleteConversationGroup("proj-1")
                assertEquals(null, database.projectDao().projectById("proj-1"))
                assertEquals(null, dao.conversationGroupId("conv-1"))
                assertEquals("conv-1", dao.conversation("conv-1")?.id)
            }
            assertEquals("default", conversations.first { it.id == "conv-enabled" }.reasoningEffort)
            assertEquals(null, runBlocking(Dispatchers.IO) { database.conversationDao().state() })
            assertEquals(listOf("built-in", "manual"), provider.models.map { it.modelId })
            assertEquals(listOf<Int?>(null, null), provider.models.map { it.maxOutputTokens })
            assertEquals(listOf<Int?>(null, null), provider.models.map { it.maxOutputTokensOverride })
            assertEquals(listOf<String?>(null, null), provider.models.map { it.reasoningField })
            assertEquals(false, provider.hostedWebSearchEnabled)
            assertEquals(ProviderAuthModes.API_KEY, provider.authMode)
            assertEquals("fixture-existing-api-key", provider.apiKey)
            assertEquals(false, migratedMessage.isEdited)
            assertEquals(emptyList<RuntimeInFlightRunWithEvents>(), inFlightRuns)
            assertEquals(listOf("mcp-1"), mcpServers.map { it.id })
            assertEquals(null, mcpServers.single().toolsExpireAt)
            assertEquals(null, mcpServers.single().toolsTruncationReason)

            // 验证超大 MCP 工具目录通过分块表存储与恢复，且删除服务器后触发器自动清理分块。
            val hugeToolsJson = "[\"${"x".repeat(40_000)}\"]"
            runBlocking(Dispatchers.IO) {
                database.mcpServerDao().insert(
                    mcpServers.single().copy(
                        id = "mcp-oversized",
                        toolsJson = hugeToolsJson,
                        toolsTruncationReason = "tool_limit",
                    ),
                )
                val restored = database.mcpServerDao().serverById("mcp-oversized")!!
                assertEquals(hugeToolsJson, restored.toolsJson)
                assertEquals("tool_limit", restored.toolsTruncationReason)
                assertEquals(1, database.mcpServerDao().delete("mcp-oversized"))
                assertEquals(
                    0,
                    database.mcpServerDao().textChunks("mcp_servers", "mcp-oversized", "tools", 10, 0).size,
                )
            }

            // 验证 v38（上游 v36）subagent_sessions 超大文本分块持久化，以及会话删除时触发器联动清理会话与分块。
            val hugeSubagentTranscript = "[{\"role\":\"user\",\"content\":\"${"t".repeat(36_000)}\"}]"
            val hugeSubagentSteps = "[{\"id\":\"s1\",\"kind\":\"tool\",\"detail\":\"${"s".repeat(28_000)}\"}]"
            runBlocking(Dispatchers.IO) {
                database.conversationDao().insertConversationRow(
                    ConversationEntity(
                        id = "conv-subagent-test",
                        title = "子智能体测试",
                        thinkingEnabled = false,
                        createdAt = 100L,
                        updatedAt = 100L,
                    ),
                )
                val subagentRowId = "conv:conv-subagent-test::sub_1"
                database.subagentSessionDao().upsert(
                    SubagentSessionEntity(
                        id = subagentRowId,
                        sessionScopeKey = "conv:conv-subagent-test",
                        conversationId = "conv-subagent-test",
                        subagentId = "sub_1",
                        parentToolCallId = "call_sub_1",
                        description = "扫描日志",
                        prompt = "检查最近崩溃栈",
                        readonlyMode = true,
                        forkedContext = false,
                        modelId = "model-fast",
                        modelDisplayName = "Fast Model",
                        status = "completed",
                        stopReason = "completed",
                        transcriptJson = hugeSubagentTranscript,
                        stepsJson = hugeSubagentSteps,
                        outputText = "完整汇报正文".repeat(3_500),
                        errorText = null,
                        usageJson = "{\"inputTokens\":1200}",
                        totalToolSteps = 5,
                        hasSensitiveReads = false,
                        createdAt = 101L,
                        updatedAt = 102L,
                    ),
                )
                val restoredSession = database.subagentSessionDao()
                    .findSession("conv:conv-subagent-test", "sub_1")!!
                assertEquals(hugeSubagentTranscript, restoredSession.transcriptJson)
                assertEquals(hugeSubagentSteps, restoredSession.stepsJson)
                assertEquals(5, restoredSession.totalToolSteps)
                val digests = database.subagentSessionDao().listDigests("conv:conv-subagent-test", 10)
                assertEquals(listOf("sub_1"), digests.map { it.subagentId })

                database.openHelper.writableDatabase.execSQL(
                    "DELETE FROM conversations WHERE id = 'conv-subagent-test'",
                )
                assertEquals(
                    null,
                    database.subagentSessionDao().findSession("conv:conv-subagent-test", "sub_1"),
                )
                assertEquals(
                    0,
                    database.subagentSessionDao()
                        .textChunks("subagent_sessions", subagentRowId, "transcript_json", 10, 0)
                        .size,
                )
                assertEquals(
                    0,
                    database.subagentSessionDao()
                        .textChunks("subagent_sessions", subagentRowId, "steps_json", 10, 0)
                        .size,
                )
            }
            assertEquals(null, provider.models.first().contextWindowOverride)
            assertEquals(null, provider.models.first().reasoningOverride)
            assertEquals(null, provider.models.first().reasoningCapabilitiesOverride)
            assertEquals(
                listOf(ModelSource.CATALOG, ModelSource.MANUAL),
                provider.models.map { it.source },
            )
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migration23To24PreservesEveryExistingTableAndAddsNullableArchive() {
        val context = RuntimeEnvironment.getApplication() as Context
        val name = "archive-migration-${UUID.randomUUID()}.db"
        createVersion6Database(context, name)
        val migrations = listOf(EtaDatabase.MIGRATION_6_7, EtaDatabase.MIGRATION_7_8,
            EtaDatabase.MIGRATION_8_9, EtaDatabase.MIGRATION_9_10, EtaDatabase.MIGRATION_10_11,
            EtaDatabase.MIGRATION_11_12, EtaDatabase.MIGRATION_12_13, EtaDatabase.MIGRATION_13_14,
            EtaDatabase.MIGRATION_14_15, EtaDatabase.MIGRATION_15_16, EtaDatabase.MIGRATION_16_17,
            EtaDatabase.MIGRATION_17_18, EtaDatabase.MIGRATION_18_19, EtaDatabase.MIGRATION_19_20,
            EtaDatabase.MIGRATION_20_21, EtaDatabase.MIGRATION_21_22, EtaDatabase.MIGRATION_22_23)
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name).callback(object : SupportSQLiteOpenHelper.Callback(23) {
                override fun onCreate(db: SupportSQLiteDatabase) = error("Must open the existing database")
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    assertEquals(6, oldVersion); assertEquals(23, newVersion)
                    migrations.forEach { it.migrate(db) }
                }
            }).build())
        fun snapshot(db: SupportSQLiteDatabase): Map<String, List<List<String?>>> {
            val tables = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT GLOB 'message_search_fts*' " +
                "AND name NOT IN ('android_metadata','room_master_table','conversation_groups') ORDER BY name").use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            return tables.associateWith { table ->
                db.query("SELECT * FROM $table ORDER BY rowid").use { cursor ->
                    val columns = cursor.columnNames.indices.filter { cursor.columnNames[it] !in setOf("deleted_at", "archived_at", "pinned_at", "group_id", "step_count", "llm_ms", "tool_ms", "ttft_ms", "ttft_steps", "decode_ms", "decode_tokens", "cache_write_tokens", "compaction_archive_id", "vertex_project", "vertex_location", "sources_json", "savings_model", "savings_default", "then_task_id", "api_protocol_override", "base_url_override", "max_output_tokens", "max_output_tokens_override", "reasoning_field") }
                    buildList { while (cursor.moveToNext()) add(columns.map { if (cursor.isNull(it)) null else cursor.getString(it) }) }
                }
            }
        }
        val before = helper.use {
            val db = it.writableDatabase
            db.execSQL("UPDATE conversations SET model_id='retained-model' WHERE id='conv-1'")
            db.execSQL("INSERT INTO conversation_state(id,selected_conversation_id) VALUES('main','conv-1')")
            assertEquals(23, db.version)
            snapshot(db)
        }
        val db = Room.databaseBuilder(context, EtaDatabase::class.java, name)
            .addMigrations(EtaDatabase.MIGRATION_23_24, EtaDatabase.MIGRATION_24_25, EtaDatabase.MIGRATION_25_26,
                EtaDatabase.MIGRATION_26_27, EtaDatabase.MIGRATION_27_28, EtaDatabase.MIGRATION_28_29,
                EtaDatabase.MIGRATION_29_30, EtaDatabase.MIGRATION_30_31, EtaDatabase.MIGRATION_31_32, EtaDatabase.MIGRATION_32_33, EtaDatabase.MIGRATION_33_34, EtaDatabase.MIGRATION_34_35, EtaDatabase.MIGRATION_35_36, EtaDatabase.MIGRATION_36_37, EtaDatabase.MIGRATION_37_38, EtaDatabase.MIGRATION_38_39, EtaDatabase.MIGRATION_39_40).build()
        try {
            val migrated = db.openHelper.writableDatabase // Room validates the entire current schema.
            assertEquals(LATEST_DB_VERSION, migrated.version)
            for (table in listOf("conversation_messages", "runtime_results", "runtime_archive_runs")) {
                migrated.query("SELECT COUNT(*) FROM $table WHERE savings_model IS NOT NULL OR savings_default IS NOT NULL").use {
                    org.junit.Assert.assertTrue(it.moveToFirst())
                    assertEquals(0, it.getInt(0))
                }
            }
            // 之后版本新建的空表不参与比较，只核对迁移前已有的表。
            assertEquals(before, snapshot(migrated).filterKeys { it in before.keys })
            runBlocking(Dispatchers.IO) {
                val dao = db.conversationDao()
                dao.conversationEntities().forEach { assertEquals(null, it.archivedAt); assertEquals(null, it.deletedAt) }
                dao.conversations().forEach { assertEquals(null, it.archivedAt) }
                dao.conversationIndex().forEach { assertEquals(null, it.archivedAt) }
                dao.updateArchivedAt("conv-1", 1234L)
                assertEquals(1234L, dao.conversation("conv-1")?.archivedAt)
                assertEquals("retained-model", dao.conversation("conv-1")?.modelId)
                assertEquals("conv-1", dao.state()?.selectedConversationId)
            }
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test
    @Config(application = android.app.Application::class)
    fun migration24To25ThroughProductionBuilderPreservesRealDataAndArchiveState() {
        val context = RuntimeEnvironment.getApplication() as Context
        val name = "eta.db"
        EtaDatabase.closeForTests(); context.deleteDatabase(name)
        createVersion6Database(context, name)
        val migrations = listOf(EtaDatabase.MIGRATION_6_7, EtaDatabase.MIGRATION_7_8,
            EtaDatabase.MIGRATION_8_9, EtaDatabase.MIGRATION_9_10, EtaDatabase.MIGRATION_10_11,
            EtaDatabase.MIGRATION_11_12, EtaDatabase.MIGRATION_12_13, EtaDatabase.MIGRATION_13_14,
            EtaDatabase.MIGRATION_14_15, EtaDatabase.MIGRATION_15_16, EtaDatabase.MIGRATION_16_17,
            EtaDatabase.MIGRATION_17_18, EtaDatabase.MIGRATION_18_19, EtaDatabase.MIGRATION_19_20,
            EtaDatabase.MIGRATION_20_21, EtaDatabase.MIGRATION_21_22, EtaDatabase.MIGRATION_22_23,
            EtaDatabase.MIGRATION_23_24)
        fun snapshot(db: SupportSQLiteDatabase): Map<String, List<List<String?>>> {
            val tables = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT GLOB 'message_search_fts*' " +
                "AND name NOT IN ('android_metadata','room_master_table','conversation_groups') ORDER BY name").use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            return tables.associateWith { table -> db.query("SELECT * FROM $table ORDER BY rowid").use { cursor ->
                val columns = cursor.columnNames.indices.filter { cursor.columnNames[it] !in setOf("deleted_at", "pinned_at", "group_id", "step_count", "llm_ms", "tool_ms", "ttft_ms", "ttft_steps", "decode_ms", "decode_tokens", "cache_write_tokens", "compaction_archive_id", "vertex_project", "vertex_location", "sources_json", "savings_model", "savings_default", "then_task_id", "api_protocol_override", "base_url_override", "max_output_tokens", "max_output_tokens_override", "reasoning_field") }
                buildList { while (cursor.moveToNext()) add(columns.map { if (cursor.isNull(it)) null else cursor.getString(it) }) }
            } }
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name).callback(object : SupportSQLiteOpenHelper.Callback(24) {
                override fun onCreate(db: SupportSQLiteDatabase) = error("Must open existing data")
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    assertEquals(6, oldVersion); assertEquals(24, newVersion); migrations.forEach { it.migrate(db) }
                }
            }).build())
        val before = helper.use {
            val db = it.writableDatabase
            db.execSQL("UPDATE conversations SET archived_at=1234, model_id='retained-model' WHERE id='conv-1'")
            db.execSQL("INSERT OR REPLACE INTO conversation_state(id,selected_conversation_id) VALUES('main','conv-1')")
            val contents = snapshot(db)
            org.junit.Assert.assertTrue(contents.getValue("conversations").isNotEmpty())
            org.junit.Assert.assertTrue(contents.getValue("conversation_messages").isNotEmpty())
            contents
        }
        try {
            // Exercise production registration AND its existing destructive fallback, not a hand-built migration list.
            val db = EtaDatabase.get(context).openHelper.writableDatabase
            assertEquals(LATEST_DB_VERSION, db.version)
            assertEquals("Missing production migration must never erase existing rows", before, snapshot(db).filterKeys { it in before.keys })
            db.query("SELECT archived_at, pinned_at, group_id, model_id FROM conversations WHERE id='conv-1'").use {
                org.junit.Assert.assertTrue(it.moveToFirst()); assertEquals(1234L, it.getLong(0))
                org.junit.Assert.assertTrue(it.isNull(1)); org.junit.Assert.assertTrue(it.isNull(2))
                assertEquals("retained-model", it.getString(3))
            }
            db.query("SELECT COUNT(*) FROM conversation_groups").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        } finally { EtaDatabase.closeForTests(); context.deleteDatabase(name) }
    }

    @Test
    fun migration39To40KeepsCatalogOutputLimitAndAddsEmptyOverride() {
        val context = RuntimeEnvironment.getApplication() as Context
        val name = "output-limit-migration-${UUID.randomUUID()}.db"
        createVersion6Database(context, name)
        val toV39 = listOf(EtaDatabase.MIGRATION_6_7, EtaDatabase.MIGRATION_7_8,
            EtaDatabase.MIGRATION_8_9, EtaDatabase.MIGRATION_9_10, EtaDatabase.MIGRATION_10_11,
            EtaDatabase.MIGRATION_11_12, EtaDatabase.MIGRATION_12_13, EtaDatabase.MIGRATION_13_14,
            EtaDatabase.MIGRATION_14_15, EtaDatabase.MIGRATION_15_16, EtaDatabase.MIGRATION_16_17,
            EtaDatabase.MIGRATION_17_18, EtaDatabase.MIGRATION_18_19, EtaDatabase.MIGRATION_19_20,
            EtaDatabase.MIGRATION_20_21, EtaDatabase.MIGRATION_21_22, EtaDatabase.MIGRATION_22_23,
            EtaDatabase.MIGRATION_23_24, EtaDatabase.MIGRATION_24_25, EtaDatabase.MIGRATION_25_26,
            EtaDatabase.MIGRATION_26_27, EtaDatabase.MIGRATION_27_28, EtaDatabase.MIGRATION_28_29,
            EtaDatabase.MIGRATION_29_30, EtaDatabase.MIGRATION_30_31, EtaDatabase.MIGRATION_31_32,
            EtaDatabase.MIGRATION_32_33, EtaDatabase.MIGRATION_33_34, EtaDatabase.MIGRATION_34_35,
            EtaDatabase.MIGRATION_35_36, EtaDatabase.MIGRATION_36_37, EtaDatabase.MIGRATION_37_38,
            EtaDatabase.MIGRATION_38_39)
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name).callback(object : SupportSQLiteOpenHelper.Callback(39) {
                override fun onCreate(db: SupportSQLiteDatabase) = error("Must open the existing database")
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    toV39.forEach { it.migrate(db) }
                }
            }).build())
        helper.use {
            // 目录给的输出上限在 v39 已有；升级后应原样保留，用户覆写列为空。
            it.writableDatabase.execSQL("UPDATE provider_models SET max_output_tokens = 8192")
        }
        val db = Room.databaseBuilder(context, EtaDatabase::class.java, name)
            .addMigrations(EtaDatabase.MIGRATION_39_40).build()
        try {
            assertEquals(LATEST_DB_VERSION, db.openHelper.writableDatabase.version) // Room validates the whole schema.
            runBlocking(Dispatchers.IO) {
                val models = db.providerDao().providerById("provider-1")!!.toDomain().models
                assertTrue(models.isNotEmpty())
                models.forEach { model ->
                    assertEquals(8192, model.maxOutputTokens)
                    assertEquals(null, model.maxOutputTokensOverride)
                    assertEquals(8192, model.effectiveMaxOutputTokens)
                }
            }
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test
    fun migration39RollbackKeepsRowsAndAllowsSecondOpen() {
        val context = RuntimeEnvironment.getApplication() as Context
        val name = "interrupted-${UUID.randomUUID()}.db"
        createVersion6Database(context,name)
        val chain = historicalChain()
        fun helper(to: Int, fail: Boolean) = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(to) {
                    override fun onCreate(db: SupportSQLiteDatabase) = error("Expected v6 fixture")
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        chain.filter { it.startVersion >= oldVersion && it.endVersion <= newVersion }.forEach {
                            it.migrate(db)
                        }
                        if (fail) throw android.database.sqlite.SQLiteFullException("simulated storage full")
                    }
                }).build())
        try {
            helper(39,false).use { it.writableDatabase.execSQL("UPDATE provider_models SET max_output_tokens = 8192") }
            val failure = runCatching { helper(40,true).use { it.writableDatabase.version } }.exceptionOrNull()
            assertTrue(generateSequence(failure) { it.cause }.any { it is android.database.sqlite.SQLiteFullException })
            helper(39,false).use {
                val db = it.writableDatabase
                assertEquals(39,db.version)
                db.query("SELECT * FROM provider_models LIMIT 1").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(-1,c.getColumnIndex("max_output_tokens_override"))
                    assertEquals(8192,c.getInt(c.getColumnIndexOrThrow("max_output_tokens")))
                }
            }
            EtaDatabase.openForTests(context,name)
            try { assertEquals(40,EtaDatabase.get(context).openHelper.writableDatabase.version) }
            finally { EtaDatabase.closeForTests(context) }
        } finally { context.deleteDatabase(name) }
    }

    @Test
    fun migration38To39KeepsGroupsAndAddsEmptyProjectFields() {
        val context = RuntimeEnvironment.getApplication() as Context
        val name = "project-migration-${UUID.randomUUID()}.db"
        createVersion6Database(context, name)
        val toV38 = listOf(EtaDatabase.MIGRATION_6_7, EtaDatabase.MIGRATION_7_8,
            EtaDatabase.MIGRATION_8_9, EtaDatabase.MIGRATION_9_10, EtaDatabase.MIGRATION_10_11,
            EtaDatabase.MIGRATION_11_12, EtaDatabase.MIGRATION_12_13, EtaDatabase.MIGRATION_13_14,
            EtaDatabase.MIGRATION_14_15, EtaDatabase.MIGRATION_15_16, EtaDatabase.MIGRATION_16_17,
            EtaDatabase.MIGRATION_17_18, EtaDatabase.MIGRATION_18_19, EtaDatabase.MIGRATION_19_20,
            EtaDatabase.MIGRATION_20_21, EtaDatabase.MIGRATION_21_22, EtaDatabase.MIGRATION_22_23,
            EtaDatabase.MIGRATION_23_24, EtaDatabase.MIGRATION_24_25, EtaDatabase.MIGRATION_25_26,
            EtaDatabase.MIGRATION_26_27, EtaDatabase.MIGRATION_27_28, EtaDatabase.MIGRATION_28_29,
            EtaDatabase.MIGRATION_29_30, EtaDatabase.MIGRATION_30_31, EtaDatabase.MIGRATION_31_32,
            EtaDatabase.MIGRATION_32_33, EtaDatabase.MIGRATION_33_34, EtaDatabase.MIGRATION_34_35,
            EtaDatabase.MIGRATION_35_36, EtaDatabase.MIGRATION_36_37, EtaDatabase.MIGRATION_37_38)
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name).callback(object : SupportSQLiteOpenHelper.Callback(38) {
                override fun onCreate(db: SupportSQLiteDatabase) = error("Must open the existing database")
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    toV38.forEach { it.migrate(db) }
                }
            }).build())
        helper.use {
            val db = it.writableDatabase
            db.execSQL("INSERT INTO conversation_groups(id,name,sort_order,collapsed,created_at) VALUES('g1','工作',0,1,500)")
            db.execSQL("UPDATE conversations SET group_id='g1' WHERE id='conv-1'")
        }
        val db = Room.databaseBuilder(context, EtaDatabase::class.java, name)
            .addMigrations(EtaDatabase.MIGRATION_38_39, EtaDatabase.MIGRATION_39_40).build()
        try {
            assertEquals(LATEST_DB_VERSION, db.openHelper.writableDatabase.version) // Room validates the whole schema.
            runBlocking(Dispatchers.IO) {
                val group = db.conversationDao().conversationGroups().single()
                assertEquals("工作", group.name)
                assertEquals(true, group.collapsed)
                assertEquals("", group.instructions)
                assertEquals("none", group.workingDirKind)
                assertEquals(null, group.workingDirPath)
                assertEquals(500L, group.updatedAt)
                val project = db.projectDao().projectForConversation("conv-1")?.toProject()
                assertEquals("g1", project?.id)
                assertEquals(ProjectWorkingDirKind.NONE, project?.workingDirKind)
                assertEquals(false, project?.hasWorkingDirectory)
            }
        } finally { db.close(); context.deleteDatabase(name) }
    }

    private fun historicalChain() = listOf(
            EtaDatabase.MIGRATION_6_7,
            EtaDatabase.MIGRATION_7_8,
            EtaDatabase.MIGRATION_8_9,
            EtaDatabase.MIGRATION_9_10,
            EtaDatabase.MIGRATION_10_11,
            EtaDatabase.MIGRATION_11_12,
            EtaDatabase.MIGRATION_12_13,
            EtaDatabase.MIGRATION_13_14,
            EtaDatabase.MIGRATION_14_15,
            EtaDatabase.MIGRATION_15_16,
            EtaDatabase.MIGRATION_16_17,
            EtaDatabase.MIGRATION_17_18,
            EtaDatabase.MIGRATION_18_19,
            EtaDatabase.MIGRATION_19_20,
            EtaDatabase.MIGRATION_20_21,
            EtaDatabase.MIGRATION_21_22,
            EtaDatabase.MIGRATION_22_23,
            EtaDatabase.MIGRATION_23_24,
            EtaDatabase.MIGRATION_24_25,
            EtaDatabase.MIGRATION_25_26,
            EtaDatabase.MIGRATION_26_27,
            EtaDatabase.MIGRATION_27_28,
            EtaDatabase.MIGRATION_28_29,
            EtaDatabase.MIGRATION_29_30,
            EtaDatabase.MIGRATION_30_31,
            EtaDatabase.MIGRATION_31_32,
            EtaDatabase.MIGRATION_32_33,
            EtaDatabase.MIGRATION_33_34,
            EtaDatabase.MIGRATION_34_35,
            EtaDatabase.MIGRATION_35_36,
            EtaDatabase.MIGRATION_36_37,
            EtaDatabase.MIGRATION_37_38,
            EtaDatabase.MIGRATION_38_39,
            EtaDatabase.MIGRATION_39_40,
        )

    @Test
    fun everyReleasedStartingVersionOpensThroughTheProductionBuilder() {
        val context = RuntimeEnvironment.getApplication() as Context
        val chain = historicalChain()
        assertEquals((6 until 40).toList(), chain.map { it.startVersion })
        for (source in 6 until 40) {
            val name = "migration-$source-${UUID.randomUUID()}.db"
            try {
                createVersion6Database(context, name)
                // Build and close a physical file at the requested version. Room, not
                // this helper, has to find and validate every subsequent migration.
                val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                    .callback(object : SupportSQLiteOpenHelper.Callback(source) {
                        override fun onCreate(db: SupportSQLiteDatabase) = error("Expected existing v6 fixture")
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                            assertEquals(6, oldVersion)
                            assertEquals(source, newVersion)
                            for (migration in chain.take(source - 6)) migration.migrate(db)
                        }
                    }).build()
                val marker = "第 $source 版 🐾"
                FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
                    val db = helper.writableDatabase
                    assertEquals(source, db.version)
                    db.execSQL("UPDATE conversations SET title = ? WHERE id = 'conv-1'", arrayOf(marker))
                }
                EtaDatabase.openForTests(context, name)
                try {
                    val db = EtaDatabase.get(context).openHelper.writableDatabase
                    assertEquals("v$source", 40, db.version)
                    fun scalar(sql: String): String = db.query(sql).use {
                        assertTrue("v$source missing row", it.moveToFirst())
                        val value = it.getString(0)
                        assertTrue("v$source duplicate row", !it.moveToNext())
                        value
                    }
                    assertEquals(marker, scalar("SELECT title FROM conversations WHERE id='conv-1'"))
                    assertEquals("旧消息", scalar("SELECT content FROM conversation_messages " +
                        "WHERE id='message-1' AND conversation_id='conv-1'"))
                    assertEquals("Provider", scalar("SELECT name FROM model_providers WHERE id='provider-1'"))
                    // The production migration drops the third fixture row with an empty model ID.
                    assertEquals("built-in,manual", scalar("SELECT group_concat(model_id, ',') FROM " +
                        "(SELECT model_id FROM provider_models WHERE provider_id='provider-1' ORDER BY sort_order)"))
                    assertEquals("ok", scalar("PRAGMA quick_check"))
                    db.query("PRAGMA foreign_key_check").use { assertEquals("v$source", 0, it.count) }
                } finally {
                    EtaDatabase.closeForTests(context)
                }
            } finally {
                context.deleteDatabase(name)
            }
        }
    }

    private fun createVersion6Database(
        context: Context,
        databaseName: String,
    ) {
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(databaseName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(6) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        VERSION_6_SCHEMA.forEach(db::execSQL)
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES ('conv-enabled', '启用推理', 1, '[]', 4, 4)"
                        )
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES ('conv-1', '保留的对话', 0, " +
                                "'[{\"role\":\"user\",\"content\":\"保留上下文\"}]', 1, 1)"
                        )
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES ('conv-bug-empty', '新对话', 0, '[]', 2, 2)"
                        )
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES ('conv-custom-empty', '用户命名', 0, '[]', 3, 3)"
                        )
                        db.execSQL(
                            "INSERT INTO conversations " +
                                "(id, title, thinking_enabled, history_json, created_at, updated_at) " +
                                "VALUES (?, ?, ?, ?, ?, ?)",
                            arrayOf<Any>(
                                "conv-oversized",
                                "超长上下文",
                                0,
                                "[\"${"x".repeat(140_000)}\"]",
                                5,
                                5,
                            ),
                        )
                        db.execSQL(
                            "INSERT INTO conversation_state (id, selected_conversation_id) " +
                                "VALUES ('main', 'conv-bug-empty')"
                        )
                        db.execSQL(
                            "INSERT INTO conversation_messages " +
                                "(id, conversation_id, sort_index, type, content, images_json, " +
                                "image_count, tools_json) VALUES " +
                                "('message-1', 'conv-1', 0, 'user', '旧消息', '[]', 0, '[]')"
                        )
                        db.execSQL(
                            "INSERT INTO model_providers " +
                                "(id, type, name, base_url, api_key, is_enabled, is_built_in, sort_order, " +
                                "system_prompt, custom_headers_json, custom_body_json, created_at, endpoint_mode, anthropic_version) " +
                                "VALUES ('provider-1', 'openai_compatible', 'Provider', 'https://example.com/v1', 'fixture-existing-api-key', 1, 0, 0, " +
                                "NULL, '[]', '[]', 1, 'chat_completions', '2023-06-01')"
                        )
                        db.execSQL(providerModelInsert("built-in-id", "built-in", 1, 0))
                        db.execSQL(providerModelInsert("manual-id", "manual", 0, 1))
                        db.execSQL(providerModelInsert("blank-id", "", 0, 2))
                        db.execSQL(
                            "INSERT INTO runtime_results " +
                                "(run_id, handoff_id, handoff_source, handoff_payload, " +
                                "dismiss_entry_surface, ok, content, error, reasoning_content, created_at) " +
                                "VALUES ('run-1', 'handoff-1', 'test', '{}', 0, 1, '保留的结果', NULL, '', 1)"
                        )
                        db.execSQL(
                            "INSERT INTO runtime_archive_runs " +
                                "(archive_run_id, run_id, handoff_id, handoff_source, handoff_payload, " +
                                "dismiss_entry_surface, ok, content, error, reasoning_content, created_at) " +
                                "VALUES ('archive-1', 'run-1', 'handoff-1', 'test', '{}', 0, 1, " +
                                "'保留的归档', NULL, '', 1)"
                        )
                    }

                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                }
            )
            .build()
        FrameworkSQLiteOpenHelperFactory()
            .create(configuration)
            .also { helper ->
                helper.writableDatabase
                helper.close()
            }
    }

    private companion object {
        fun providerModelInsert(id: String, modelId: String, builtIn: Int, sortOrder: Int): String =
            "INSERT INTO provider_models " +
                "(id, provider_id, model_id, display_name, is_enabled, is_built_in, sort_order, owned_by, " +
                "context_window, input_modalities_json, output_modalities_json, attachment, tool_call, reasoning, " +
                "structured_output, supports_temperature, custom_headers_json, custom_body_json, created_at) " +
                "VALUES ('$id', 'provider-1', '$modelId', 'Model', 1, $builtIn, $sortOrder, NULL, NULL, " +
                "'[\"text\"]', '[\"text\"]', NULL, NULL, NULL, NULL, NULL, '[]', '[]', 1)"

        val VERSION_6_SCHEMA = listOf(
            "CREATE TABLE conversations (id TEXT NOT NULL, title TEXT NOT NULL, thinking_enabled INTEGER NOT NULL, history_json TEXT NOT NULL, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY(id))",
            "CREATE TABLE conversation_messages (id TEXT NOT NULL, conversation_id TEXT NOT NULL, sort_index INTEGER NOT NULL, type TEXT NOT NULL, content TEXT NOT NULL, images_json TEXT NOT NULL, render_markdown INTEGER, context_tokens INTEGER, input_tokens INTEGER, output_tokens INTEGER, reasoning_tokens INTEGER, cached_tokens INTEGER, elapsed_seconds INTEGER, tool_name TEXT, tool_status TEXT, arguments_summary TEXT, result_summary TEXT, image_count INTEGER NOT NULL, tools_json TEXT NOT NULL, PRIMARY KEY(id), FOREIGN KEY(conversation_id) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE INDEX index_conversation_messages_conversation_id ON conversation_messages(conversation_id)",
            "CREATE UNIQUE INDEX index_conversation_messages_conversation_id_sort_index ON conversation_messages(conversation_id, sort_index)",
            "CREATE TABLE conversation_state (id TEXT NOT NULL, selected_conversation_id TEXT NOT NULL, PRIMARY KEY(id))",
            "CREATE TABLE model_providers (id TEXT NOT NULL, type TEXT NOT NULL, name TEXT NOT NULL, base_url TEXT NOT NULL, api_key TEXT NOT NULL, is_enabled INTEGER NOT NULL, is_built_in INTEGER NOT NULL, sort_order INTEGER NOT NULL, system_prompt TEXT, custom_headers_json TEXT NOT NULL, custom_body_json TEXT NOT NULL, created_at INTEGER NOT NULL, endpoint_mode TEXT NOT NULL, anthropic_version TEXT NOT NULL, PRIMARY KEY(id))",
            "CREATE TABLE provider_models (id TEXT NOT NULL, provider_id TEXT NOT NULL, model_id TEXT NOT NULL, display_name TEXT NOT NULL, is_enabled INTEGER NOT NULL, is_built_in INTEGER NOT NULL, sort_order INTEGER NOT NULL, owned_by TEXT, context_window INTEGER, input_modalities_json TEXT NOT NULL, output_modalities_json TEXT NOT NULL, attachment INTEGER, tool_call INTEGER, reasoning INTEGER, structured_output INTEGER, supports_temperature INTEGER, custom_headers_json TEXT NOT NULL, custom_body_json TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(provider_id) REFERENCES model_providers(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE INDEX index_provider_models_provider_id ON provider_models(provider_id)",
            "CREATE INDEX index_provider_models_provider_id_sort_order ON provider_models(provider_id, sort_order)",
            "CREATE TABLE runtime_results (run_id TEXT NOT NULL, handoff_id TEXT NOT NULL, handoff_source TEXT NOT NULL, handoff_payload TEXT NOT NULL, dismiss_entry_surface INTEGER NOT NULL, ok INTEGER NOT NULL, content TEXT NOT NULL, error TEXT, reasoning_content TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(run_id))",
            "CREATE TABLE runtime_archive_runs (archive_run_id TEXT NOT NULL, run_id TEXT NOT NULL, handoff_id TEXT NOT NULL, handoff_source TEXT NOT NULL, handoff_payload TEXT NOT NULL, dismiss_entry_surface INTEGER NOT NULL, ok INTEGER NOT NULL, content TEXT NOT NULL, error TEXT, reasoning_content TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY(archive_run_id))",
            "CREATE TABLE runtime_archive_events (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, archive_run_id TEXT NOT NULL, sort_index INTEGER NOT NULL, event_json TEXT NOT NULL, FOREIGN KEY(archive_run_id) REFERENCES runtime_archive_runs(archive_run_id) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE INDEX index_runtime_archive_events_archive_run_id ON runtime_archive_events(archive_run_id)",
            "CREATE UNIQUE INDEX index_runtime_archive_events_archive_run_id_sort_index ON runtime_archive_events(archive_run_id, sort_index)",
            "CREATE TABLE skill_registry (skill_id TEXT NOT NULL, enabled INTEGER NOT NULL, source TEXT NOT NULL, install_state TEXT NOT NULL, PRIMARY KEY(skill_id))",
            "CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, 'bd87dd0053b011246cba304c35316f07')",
        )
    }
}

/** 跟随 [EtaDatabase] 的 `version`；合入新的迁移时一起改。 */
private const val LATEST_DB_VERSION = 40
