package cz.kuclab.hertzchat.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SQL-level contract of MIGRATION_18_19 (real SQLCipher validation lives in androidTest). */
class AgentToolsMigrationTest {
    private fun recordSql(migration: androidx.room.migration.Migration): List<String> {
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
        migration.migrate(db)
        return statements
    }

    @Test
    fun `migration spans versions 18 to 19`() {
        assertEquals(18, MIGRATION_18_19.startVersion)
        assertEquals(19, MIGRATION_18_19.endVersion)
        assertEquals(AgentDao::class.java, AppDatabase::class.java.getMethod("agentDao").returnType)
    }

    @Test
    fun `migration adds toolsJson to both agent tables with an empty-array default`() {
        val sql = recordSql(MIGRATION_18_19).joinToString("\n")
        assertTrue(sql.contains("ALTER TABLE agent_messages ADD COLUMN toolsJson TEXT NOT NULL DEFAULT '[]'"))
        assertTrue(sql.contains("ALTER TABLE agent_outbox ADD COLUMN toolsJson TEXT NOT NULL DEFAULT '[]'"))
    }

    @Test
    fun `migration never wipes or alters unrelated tables`() {
        val sql = recordSql(MIGRATION_18_19).joinToString("\n")
        assertFalse(sql.contains("DROP TABLE"))
        assertFalse(sql.contains("DELETE FROM"))
        assertFalse(sql.contains("UPDATE contacts"))
        assertFalse(sql.contains("UPDATE messages"))
        assertFalse(sql.contains("ALTER TABLE contacts"))
        assertFalse(sql.contains("ALTER TABLE messages"))
    }
}
