// JVM test ports for Android EtaBackupRepository @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
package io.github.mangi.eta.data.db
import android.content.Context
internal object EtaDatabase {
    fun get(context:Context) = this
    fun conversationDao() = this
    fun providerDao() = this
    fun characterDao() = this
    val chats = mutableListOf<ConversationEntity>()
    val messages = mutableListOf<ConversationMessageEntity>()
    val checkpoints = mutableListOf<ConversationContextCheckpointEntity>()
    val groups = mutableListOf<ConversationGroupEntity>()
    val roles = mutableListOf<CharacterEntity>()
    val models = mutableListOf<ProviderWithModelsSeed>()
    var selected:ConversationStateEntity? = null
    var user:UserPersonaEntity? = null
    fun conversationGroups() = groups
    fun providers() = models
    fun state() = selected
    fun characters() = roles
    fun persona() = user
    fun conversationEntityRowsPage(limit:Int,offset:Int) = chats.drop(offset).take(limit)
    fun allMessageRowsPage(limit:Int,offset:Int) = messages.drop(offset).take(limit)
    fun contextCheckpointRowsPage(limit:Int,offset:Int) = checkpoints.drop(offset).take(limit)
    fun restoreConversation(row:ConversationEntity) = row
    fun restoreMessage(row:ConversationMessageEntity) = row
    fun restoreCheckpoint(row:ConversationContextCheckpointEntity) = row
    fun deleteConversations() = chats.clear()
    fun deleteMessages() = messages.clear()
    fun deleteContextCheckpoints() = checkpoints.clear()
    fun deleteState(){selected=null}
    fun clearConversationGroups() = groups.clear()
    fun insertConversations(rows:List<ConversationEntity>){chats.addAll(rows)}
    fun insertMessages(rows:List<ConversationMessageEntity>){messages.addAll(rows)}
    fun insertContextCheckpoints(rows:List<ConversationContextCheckpointEntity>){checkpoints.addAll(rows)}
    fun insertState(row:ConversationStateEntity){selected=row}
    fun insertConversationGroups(rows:List<ConversationGroupEntity>){groups.addAll(rows)}
    fun replaceAll(rows:List<ProviderWithModelsSeed>){models.clear();models.addAll(rows)}
    fun replaceAll(rows:List<CharacterEntity>,persona:UserPersonaEntity?){roles.clear();roles.addAll(rows);user=persona}
    fun activateRestoredOAuthProvider(id:String,mode:String,enabled:Boolean):Int = error("OAuth not in fixture")
}
