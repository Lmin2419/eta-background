package io.github.mangi.eta.data.db

import androidx.room.Dao
import androidx.room.Query

/**
 * 只读的项目视图。项目就是对话分组（`conversation_groups`），
 * 新建、改名、改工作目录、删除都经由内存里的分组列表统一保存，这里不写，免得两处写互相覆盖。
 */
@Dao
internal interface ProjectDao {
    @Query("SELECT * FROM conversation_groups ORDER BY sort_order ASC, id ASC")
    suspend fun projects(): List<ConversationGroupEntity>

    @Query("SELECT * FROM conversation_groups WHERE id = :projectId")
    suspend fun projectById(projectId: String): ConversationGroupEntity?

    @Query(
        "SELECT g.* FROM conversation_groups g JOIN conversations c ON c.group_id = g.id " +
            "WHERE c.id = :conversationId"
    )
    suspend fun projectForConversation(conversationId: String): ConversationGroupEntity?
}
