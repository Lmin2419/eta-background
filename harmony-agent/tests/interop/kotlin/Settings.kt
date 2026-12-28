// JVM test ports for Android EtaBackupRepository @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
package io.github.mangi.eta.data.datastore
import io.github.mangi.eta.data.model.SubagentSettings
internal object SettingsDataStore {
    var selectedProviderId:String?=null
    var selectedModelId:String?=null
    var revision=0
    var subagent=SubagentSettings()
    fun settings()=this
    fun officialModelCatalogRevision()=revision
    fun subagentSettings()=subagent
    fun setSubagentSettings(value:SubagentSettings){subagent=value}
    fun setOfficialModelCatalogRevision(value:Int){revision=value}
    fun setSelection(provider:String?,model:String?){selectedProviderId=provider;selectedModelId=model}
}
