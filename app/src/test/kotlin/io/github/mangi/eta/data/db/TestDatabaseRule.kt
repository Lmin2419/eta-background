package io.github.mangi.eta.data.db

import java.util.UUID
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment

/**
 * 每条用例一个自己的数据库文件。真 App 启动时的后台任务、上一条用例还没停下的协程都会去开共用的 eta.db，
 * 撞上删库重建就是「database is locked」，而且只在机器忙的时候才出现。
 */
class TestDatabaseRule : ExternalResource() {
    private val name = "test-${UUID.randomUUID()}.db"

    override fun before() = EtaDatabase.openForTests(RuntimeEnvironment.getApplication(), name)

    override fun after() {
        EtaDatabase.closeForTests(RuntimeEnvironment.getApplication())
        RuntimeEnvironment.getApplication().deleteDatabase(name)
    }
}
