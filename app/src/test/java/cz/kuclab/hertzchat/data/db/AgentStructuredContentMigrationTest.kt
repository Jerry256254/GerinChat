package cz.kuclab.hertzchat.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SQL-level contract of the structured-content migration; device SQLCipher coverage stays in androidTest. */
class AgentStructuredContentMigrationTest {
    private fun recordSql(migration: androidx.room.migration.Migration): List<String> {
        val statements = mutableListOf<String>()
        val db = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args?.firstOrNull() is String) {
                statements += args[0] as String
            }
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
    fun `migration spans versions 19 to 20`() {
        assertEquals(19, MIGRATION_19_20.startVersion)
        assertEquals(20, MIGRATION_19_20.endVersion)
    }

    @Test
    fun `migration adds raw content and spaces without destructive changes`() {
        val sql = recordSql(MIGRATION_19_20).joinToString("\n")
        assertTrue(sql.contains("ALTER TABLE agent_messages ADD COLUMN contentJson TEXT"))
        assertTrue(sql.contains("ALTER TABLE agent_messages ADD COLUMN spacesJson TEXT NOT NULL DEFAULT '[]'"))
        assertFalse(sql.contains("DROP TABLE"))
        assertFalse(sql.contains("DELETE FROM"))
        assertFalse(sql.contains("ALTER TABLE agent_outbox"))
    }

    @Test
    fun `handover migration spans versions 20 to 21`() {
        assertEquals(20, MIGRATION_20_21.startVersion)
        assertEquals(21, MIGRATION_20_21.endVersion)
        val sql = recordSql(MIGRATION_20_21).joinToString("\n")
        assertTrue(sql.contains("ALTER TABLE agent_messages ADD COLUMN handoverJson TEXT"))
        assertFalse(sql.contains("DROP TABLE"))
    }
}
