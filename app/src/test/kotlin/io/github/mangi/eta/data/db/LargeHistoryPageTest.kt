package io.github.mangi.eta.data.db

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LargeHistoryPageTest {
    @get:Rule val isolated = TestDatabaseRule()
    @Test fun largeAnswerAtEndOfHistory() = runBlocking {
        val db = EtaDatabase.get(RuntimeEnvironment.getApplication())
        val dao = db.conversationDao()
        dao.insertConversations(listOf(ConversationEntity("c","fixture",false,createdAt=1,updatedAt=2)))
        db.openHelper.writableDatabase.execSQL("""
            WITH RECURSIVE nums(x) AS (VALUES(0) UNION ALL SELECT x+1 FROM nums WHERE x<49998)
            INSERT INTO conversation_messages(id,conversation_id,sort_index,type,content,images_json,
                is_edited,image_count,tools_json,sources_json)
            SELECT 'm'||x,'c',x,'user','sample','[]',0,0,'[]','[]' FROM nums
        """)
        val large = "a".repeat(5*1024*1024)
        dao.insertMessages(listOf(ConversationMessageEntity("last","c",49999,"assistant",large)))
        Assert.assertEquals(50000,dao.messageCount("c"))
        val page = dao.messagesBefore("c",50000,12)
        Assert.assertEquals(12,page.size)
        Assert.assertEquals(large,page.last().content)
        Assert.assertEquals(32,dao.textChunks("conversation_messages","last","content",32,256).size)
    }
}
