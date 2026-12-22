package cz.kuclab.hertzchat.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentMigrationTest {
    private fun recordSql(): List<String> {
        val statements = mutableListOf<String>()
        val db = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args?.firstOrNull() is String) statements += args[0] as String
            when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                java.lang.Integer.TYPE -> 0
                java.lang.Long.TYPE -> 0L
                java.lang.Double.TYPE -> 0.0
                java.lang.Float.TYPE -> 0f
                java.lang.Short.TYPE -> 0.toShort()
                java.lang.Byte.TYPE -> 0.toByte()
                java.lang.Character.TYPE -> '\u0000'
                else -> null
            }
        } as SupportSQLiteDatabase
        MIGRATION_16_17.migrate(db)
        return statements
    }

    @Test
    fun `migration spans versions 16 to 17 and database exposes the agent DAO`() {
        assertEquals(16, MIGRATION_16_17.startVersion)
        assertEquals(17, MIGRATION_16_17.endVersion)
        assertEquals(AgentDao::class.java, AppDatabase::class.java.getMethod("agentDao").returnType)
    }

    @Test
    fun `migration creates isolated agent tables and every declared index`() {
        val sql = recordSql().joinToString("\n")
        listOf("agent_links", "agent_sync_state", "agent_messages", "agent_outbox").forEach {
            assertTrue("missing $it", sql.contains("CREATE TABLE IF NOT EXISTS $it"))
        }
        listOf(
            "index_agent_links_conversationId",
            "index_agent_messages_linkId_timestamp_seq",
            "index_agent_messages_linkId_clientMessageId",
            "index_agent_outbox_linkId_state",
        ).forEach { assertTrue("missing $it", sql.contains(it)) }
        assertTrue(sql.contains("notifyLastId TEXT"))
        assertTrue(sql.contains("lastNotifiedSeq INTEGER NOT NULL DEFAULT 0"))
        assertTrue(sql.contains("archived INTEGER NOT NULL"))
    }

    @Test
    fun `migration never wipes or alters P2P tables`() {
        val sql = recordSql().joinToString("\n")
        assertFalse(sql.contains("DROP TABLE"))
        assertFalse(sql.contains("DELETE FROM"))
        assertFalse(sql.contains("ALTER TABLE"))
        assertFalse(sql.contains("UPDATE contacts"))
        assertFalse(sql.contains("UPDATE messages"))
    }
}
