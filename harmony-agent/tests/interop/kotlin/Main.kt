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
import java.io.File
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
    db.chats.add(ConversationEntity("c1","线路",true,createdAt=1,updatedAt=2,pinnedAt=2,groupId="g1",modelId="m1"))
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
    }else{
        for(locked in listOf(false,true)){
            val path=File(root,if(locked)"harmony.enc" else "harmony.json")
            val summary=path.inputStream().use{EtaBackupRepository.inspect(context,it,if(locked)password.copyOf() else null)}
            val count=path.inputStream().use{EtaBackupRepository.import(context,it,password=if(locked)password.copyOf() else null)}
            check(summary==count && count.messageCount==142 && count.characterCount==1 && count.conversationCount==2)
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
    }
}
