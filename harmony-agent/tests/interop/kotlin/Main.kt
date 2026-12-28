// JVM test ports for Android EtaBackupRepository @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
package io.github.mangi.eta.data.repository

import android.content.ContextWrapper
import io.github.mangi.eta.data.db.*
import io.github.mangi.eta.data.db.EtaDatabase as db
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.agent.roleplay.CharacterCardCodec
import io.github.mangi.eta.agent.roleplay.RoleplayBinding
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Base64

private val password="合成测试🪁".toCharArray()
private val png="iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
private val json=EtaBackupJsonStreams.json
private fun seed(root:File){
    val avatar=File(root,"image.png").apply{writeBytes(Base64.getDecoder().decode(png))}.absolutePath
    val card=CharacterCardCodec.create("讲解员").raw.toString()
    db.roles.add(CharacterEntity("role1","讲解员",card,avatar,createdAt=1,updatedAt=2))
    db.user=UserPersonaEntity(name="旅行者",description="带相机")
    AgentMemoryRepository.memory="备份记忆"
    CharacterMemoryRepository.memories["role1"]="上次在博物馆"
    db.groups.add(ConversationGroupEntity("g1","旅行",0,createdAt=1,instructions="使用中文",updatedAt=2))
    val role=RoleplayBinding("role1",card,"讲解员",avatar,"旅行者","带相机")
    db.chats.add(ConversationEntity("c1","线路",true,createdAt=1,updatedAt=2,pinnedAt=4,groupId="g1",modelId="m1"))
    db.chats.add(ConversationEntity("c2","归档角色",true,createdAt=3,updatedAt=4,archivedAt=4,roleplayJson=json.encodeToString(role)))
    db.selected=ConversationStateEntity(selectedConversationId="c1")
    repeat(70){i->
        db.messages.add(ConversationMessageEntity("q$i","c1",i*2,"user","问题 $i",
            imagesJson=json.encodeToString(if(i==0)listOf("data:image/png;base64,$png")else emptyList())))
        db.messages.add(ConversationMessageEntity("a$i","c1",i*2+1,"assistant","文".repeat(5500)+"回复 $i",inputTokens=6,outputTokens=7))
    }
    db.messages.add(ConversationMessageEntity("roleq","c2",0,"user","你好"))
    db.messages.add(ConversationMessageEntity("rolea","c2",1,"assistant","早上好"))
    val provider=ProviderEntity("p1","openai_compatible","示例","https://example.com/v1","fixture",true,false,0,null,
        "[]","[]",1,"chat_completions",false,"2023-06-01")
    val model=ProviderModelEntity("m1","p1","demo","样本模型",true,false,0,null,32768,null,
        inputModalitiesJson="[\"text\"]",outputModalitiesJson="[\"text\"]",attachment=null,toolCall=true,reasoning=null,
        reasoningOverride=null,structuredOutput=null,supportsTemperature=null,customHeadersJson="[]",customBodyJson="[]",source="manual",createdAt=1)
    db.models.add(ProviderWithModelsSeed(provider,listOf(model)))
    SettingsDataStore.setSelection("p1","m1")
}
// Separate case from the unchanged 142-message fixtures. Cover
// EtaBackupStreamingTest's 132 x 512 KiB export and distinct archive dates
// and checkpoint journals from ConversationArchiveBackupTest.
private val longText="首行😀\n\"\\\t" + "x".repeat(512 * 1024)
private val history="""[{"role":"user","content":"你好"},{"role":"assistant","content":"摘要"}]"""
private val journal="""[{"role":"user","content":"你好"},{"role":"assistant","content":"原答复"}]"""
private suspend fun exportLarge(context:ContextWrapper,root:File) {
    db.chats.clear(); db.messages.clear(); db.checkpoints.clear()
    db.groups.clear(); db.roles.clear(); db.user=null
    db.chats.add(ConversationEntity("large","归档对话",true,createdAt=1,updatedAt=9,archivedAt=7,pinnedAt=4,modelId="m1"))
    db.selected=ConversationStateEntity(selectedConversationId="large")
    repeat(132){i->
        val type=if(i%2==0)"user" else "assistant"
        db.messages.add(ConversationMessageEntity("large-$i","large",i,type,longText+i))
    }
    db.checkpoints.add(ConversationContextCheckpointEntity("large",history,journal))
    val file=File(root,"android-large.json")
    val summary=file.outputStream().use{EtaBackupRepository.export(context,it)}
    check(file.length()>64L*1024L*1024L && summary.messageCount==132 && summary.conversationCount==1)
    check(file.inputStream().use{EtaBackupRepository.inspect(context,it)}==summary)
    println("Android large export + inspection OK: ${file.length()} bytes")
}
private suspend fun importLarge(context:ContextWrapper,root:File) {
    val file=File(root,"harmony-large.json")
    val summary=file.inputStream().use{EtaBackupRepository.inspect(context,it)}
    check(file.length()>64L*1024L*1024L && summary.messageCount==132 && summary.conversationCount==1)
    check(file.inputStream().use{EtaBackupRepository.import(context,it)}==summary)
    // EtaBackupRepository.import only keeps a pin on an unarchived v6 chat.
    check(db.chats.single().archivedAt==7L && db.chats.single().pinnedAt==null && db.chats.single().updatedAt==9L)
    repeat(132){i->check(db.messages[i].content==longText+i)}
    fun texts(raw:String)=json.parseToJsonElement(raw).jsonArray.map{it.jsonObject.getValue("content").jsonPrimitive.content}
    check(texts(db.checkpoints.single().historyJson)==texts(history))
    check(texts(db.checkpoints.single().journalJson)==texts(journal))
    println("Android large import, messages, dates and journal OK: ${file.length()} bytes")
}

private suspend fun exportLongIds(context:ContextWrapper,root:File) {
    val owner="线路/".repeat(96)
    val group="行程".repeat(128)
    val provider="服务".repeat(128)
    val model="模型".repeat(128)
    db.chats.clear(); db.messages.clear(); db.checkpoints.clear()
    val existing=db.models.single()
    db.models.clear()
    db.models.add(ProviderWithModelsSeed(existing.provider.copy(id=provider),
        listOf(existing.models.single().copy(id=model,providerId=provider))))
    SettingsDataStore.setSelection(provider,model)
    db.groups.add(ConversationGroupEntity(group,"旅行",0,createdAt=1,instructions="使用中文",updatedAt=2))
    db.chats.add(ConversationEntity(owner,"长编号",true,createdAt=1,updatedAt=2,groupId=group,modelId=model))
    db.selected=ConversationStateEntity(selectedConversationId=owner)
    db.messages.add(ConversationMessageEntity("问".repeat(256),owner,0,"user","你好",
        imagesJson=json.encodeToString(listOf("data:image/png;base64,$png"))))
    db.messages.add(ConversationMessageEntity("答".repeat(256),owner,1,"assistant","原答复"))
    db.checkpoints.add(ConversationContextCheckpointEntity(owner,history,journal))
    val file=File(root,"android-ids.json")
    val summary=file.outputStream().use{EtaBackupRepository.export(context,it)}
    check(summary.conversationCount==1 && summary.messageCount==2)
    check(file.inputStream().use{EtaBackupRepository.inspect(context,it)}==summary)
    println("Android long IDs export + inspection OK: ${file.length()} bytes")
}

private suspend fun importLongIds(context:ContextWrapper,root:File) {
    val file=File(root,"harmony-ids.json")
    val summary=file.inputStream().use{EtaBackupRepository.inspect(context,it)}
    check(file.inputStream().use{EtaBackupRepository.import(context,it)}==summary)
    check(summary.conversationCount==1 && summary.messageCount==2)
    val chat=db.chats.single()
    check(chat.title=="长编号" && db.selected?.selectedConversationId==chat.id)
    check(chat.groupId==db.groups.single().id && db.groups.single().instructions=="使用中文")
    check(db.messages.all{it.conversationId==chat.id})
    check(db.messages.map{it.content}==listOf("你好","原答复"))
    check(json.decodeFromString<List<String>>(db.messages.first().imagesJson)==listOf("data:image/png;base64,$png"))
    val selected=db.models.single{it.provider.id==SettingsDataStore.selectedProviderId}
    check(selected.models.single().modelId=="demo" && chat.modelId==selected.models.single().id)
    check(chat.modelId==SettingsDataStore.selectedModelId && db.checkpoints.single().conversationId==chat.id)
    println("Android long IDs import, selection, project, model, checkpoint and image OK")
}

// Preserve every byte produced by the exporter. Supply legal JSON trailing
// whitespace without allocating a 512 MiB file or pretending these are messages.
private class JsonTail(var remaining:Long,private val damaged:Boolean):InputStream(){
    override fun read():Int {
        if(remaining==0L)return -1
        remaining--
        return if(damaged && remaining==0L)'!'.code else ' '.code
    }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
        if(length==0)return 0
        if(remaining==0L)return -1
        val size=minOf(length.toLong(),remaining).toInt()
        buffer.fill(' '.code.toByte(),offset,offset+size)
        remaining-=size
        if(damaged && remaining==0L)buffer[offset+size-1]='!'.code.toByte()
        return size
    }
}
private suspend fun inspectByteLimit(context:ContextWrapper,root:File){
    val file=File(root,"android6.json")
    val limit=EtaBackupJsonStreams.MAX_BACKUP_BYTES
    check(limit==536870912L && file.length()<limit)
    for((size,damaged) in listOf(limit to false,limit to true,(limit+1) to false)){
        val tail=JsonTail(size-file.length(),damaged)
        val result=runCatching{
            SequenceInputStream(file.inputStream(),tail).use{EtaBackupRepository.inspect(context,it)}
        }
        check(tail.remaining==0L)
        if(size==limit && !damaged){
            val count=result.getOrThrow()
            check(count.messageCount==142 && count.conversationCount==2 && count.characterCount==1)
        }else{
            val failure=result.exceptionOrNull()
            check(failure is EtaBackupException)
            check(failure.message.orEmpty().contains("MiB")== (size>limit))
        }
    }
    println("Android byte limit OK: source=${file.length()}, total=$limit with JSON whitespace, bad last byte and one-byte overflow rejected")
}

fun main(args:Array<String>)=runBlocking {
    val root=File(args[1]).absoluteFile.also {it.mkdirs()}
    val context=object:ContextWrapper(null){
        override fun getApplicationContext()=this
        override fun getCacheDir()=root
    }
    if(args[0]=="export"){
        seed(root)
        for(locked in listOf(false,true)){
            val path=File(root,if(locked)"android6.enc" else "android6.json")
            val count=path.outputStream().use{EtaBackupRepository.export(context,it,if(locked)password.copyOf() else null)}
            check(count.conversationCount==2 && count.messageCount==142 && count.characterCount==1)
        }
        val source=json.decodeFromString<EtaBackupDocument>(File(root,"android6.json").readText())
        // Exercise the supported old schema versions through Android's serializer.
        // These are not files from historical Android builds.
        for(version in 1..5){
            val doc=source.copy(schemaVersion=version,conversationGroups=emptyList(),subagentSettings=null,roleplay=null,
                conversations=source.conversations.map{it.copy(groupId=null,pinnedAt=null,roleplayJson="")})
            val bytes=json.encodeToString(doc).toByteArray()
            File(root,"android$version.json").writeBytes(bytes)
            File(root,"android$version.enc").outputStream().use { output ->
                EtaBackupEncryption.encrypt(output,password.copyOf()).use{it.write(bytes)}
            }
        }
        for(version in 1..6){
            val count=File(root,"android$version.json").inputStream().use{EtaBackupRepository.inspect(context,it)}
            check(count.messageCount==142)
            val encrypted=File(root,"android$version.enc").inputStream().use{EtaBackupRepository.inspect(context,it,password.copyOf())}
            check(count==encrypted)
        }
        println("Android exporter + serializer + inspection OK")
        inspectByteLimit(context,root)
        exportLarge(context,root)
        exportLongIds(context,root)
    }else{
        for(locked in listOf(false,true)){
            val path=File(root,if(locked)"harmony.enc" else "harmony.json")
            val summary=path.inputStream().use{EtaBackupRepository.inspect(context,it,if(locked)password.copyOf() else null)}
            val count=path.inputStream().use{EtaBackupRepository.import(context,it,password=if(locked)password.copyOf() else null)}
            check(summary==count && count.messageCount==142 && count.characterCount==1 && count.conversationCount==2)
            check(db.chats.first().pinnedAt==4L && db.chats.first().updatedAt==2L)
            check(db.chats.first().pinnedAt!=null && db.chats.first().groupId=="g1" && db.chats.last().archivedAt!=null)
            check(db.selected?.selectedConversationId=="c1")
            check(db.groups.single().instructions=="使用中文")
            check(db.models.single { it.provider.id=="p1" }.models.single().modelId=="demo")
            check(db.models.single { it.provider.id=="p1" }.provider.apiKey=="fixture")
            check(SettingsDataStore.selectedModelId==db.models.single { it.provider.id=="p1" }.models.single().id)
            check(db.roles.single().name=="讲解员" && db.user?.name=="旅行者")
            check(AgentMemoryRepository.memory=="备份记忆" && CharacterMemoryRepository.memories["role1"]=="上次在博物馆")
            check(File(db.roles.single().avatarPath!!).readBytes().contentEquals(Base64.getDecoder().decode(png)))
            check(json.decodeFromString<RoleplayBinding>(db.chats.last().roleplayJson).characterId=="role1")
            check(json.decodeFromString<List<String>>(db.messages.first().imagesJson)==listOf("data:image/png;base64,$png"))
            repeat(70){i->
                check(db.messages[i*2].content=="问题 $i")
                val reply=db.messages[i*2+1]
                check(reply.content=="文".repeat(5500)+"回复 $i" && reply.inputTokens==6 && reply.outputTokens==7)
            }
            check(db.messages[140].content=="你好" && db.messages[141].content=="早上好")
            println("Android inspect + import OK: ${path.name}, $count")
        }
        importLarge(context,root)
        importLongIds(context,root)
    }
}
