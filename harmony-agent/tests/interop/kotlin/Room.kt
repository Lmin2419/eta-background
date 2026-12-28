// JVM test ports for Android EtaBackupRepository @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
package androidx.room
import kotlin.reflect.KClass
import io.github.mangi.eta.data.db.EtaDatabase
annotation class Entity(val tableName:String,val foreignKeys:Array<ForeignKey> = [],val indices:Array<Index> = [])
annotation class PrimaryKey
annotation class ColumnInfo(val name:String="",val defaultValue:String="")
annotation class ForeignKey(val entity:KClass<*>,val parentColumns:Array<String>,val childColumns:Array<String>,val onDelete:Int){
    companion object { const val CASCADE=5 }
}
annotation class Index(vararg val value:String,val unique:Boolean=false)
internal suspend fun <T> EtaDatabase.withTransaction(block:suspend ()->T):T=block()
