// JVM test ports for Android EtaBackupRepository @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
package io.github.mangi.eta.data.repository
import android.content.Context
import io.github.mangi.eta.agent.roleplay.CharacterCardPng
import java.io.File
internal object ProjectRepository { const val MAX_INSTRUCTIONS_LENGTH=16000 }
internal object ProviderRepository {
    fun ensureBuiltInsMerged(){}
    fun repairSelection(){}
}
internal object ProviderCredentialRepository { fun forget(id:String){} }
internal object CharacterRepository {
    const val MAX_FILE_BYTES=CharacterCardPng.MAX_FILE_BYTES
    lateinit var root:File
    fun initialize(context:Context){root=context.cacheDir}
    fun avatarBytes(path:String?):ByteArray?=path?.let{ File(it).readBytes() }
    fun writeAvatar(id:String,bytes:ByteArray,uniqueName:Boolean):String {
        val file=File.createTempFile("avatar", ".png",root)
        file.writeBytes(bytes)
        return file.absolutePath
    }
}
internal data class Snapshot(val content:String)
internal object AgentMemoryRepository {
    var memory=""
    fun snapshot()=Snapshot(memory)
    fun replaceAll(value:String){memory=value}
}
internal object CharacterMemoryRepository {
    val memories=mutableMapOf<String,String>()
    fun snapshot(context:Context,id:String)=Snapshot(memories[id].orEmpty())
    fun replaceAll(context:Context,id:String,value:String){memories[id]=value}
}
