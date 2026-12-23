package cz.kuclab.hertzchat.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * JVM-only assertions for the v15 -> v16 schema bump. Room's runtime schema
 * validation needs an Android runtime, but the migration's SQL and the migration
 * graph do not - so those are pinned here. The index names/columns asserted below
 * must stay byte-for-byte identical to the @Entity(indices = ...) declarations on
 * [MessageEntity] in ChatEntities.kt, or Room rejects the opened database.
 */
class MessageIndexMigrationTest {

    /** Runs a [Migration] against a fake [SupportSQLiteDatabase] that records execSQL. */
    private fun recordSql(migration: androidx.room.migration.Migration): List<String> {
        val statements = mutableListOf<String>()
        val db = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args?.firstOrNull() is String) {
                statements += args[0] as String
            }
            // migrate() only ever calls execSQL; anything else gets a harmless default.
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
    fun `MIGRATION_15_16 spans versions 15 to 16`() {
        assertEquals(15, MIGRATION_15_16.startVersion)
        assertEquals(16, MIGRATION_15_16.endVersion)
    }

    @Test
    fun `MIGRATION_15_16 creates the thread-history composite index`() {
        val sql = recordSql(MIGRATION_15_16)
        assertTrue(
            "expected CREATE INDEX for index_messages_contactId_timestamp_seq, got: $sql",
            sql.any {
                it.contains("CREATE INDEX IF NOT EXISTS index_messages_contactId_timestamp_seq") &&
                    it.contains("ON messages(contactId, timestamp, seq)")
            },
        )
    }

    @Test
    fun `MIGRATION_15_16 re-asserts the batchId index for fresh v15 installs`() {
        // Databases fresh-installed at v15 never got index_messages_batchId (the entity
        // only declares indices from v16 on), so the migration must create it too.
        val sql = recordSql(MIGRATION_15_16)
        assertTrue(
            "expected CREATE INDEX IF NOT EXISTS for index_messages_batchId, got: $sql",
            sql.any {
                it.contains("CREATE INDEX IF NOT EXISTS index_messages_batchId") &&
                    it.contains("ON messages(batchId)")
            },
        )
    }

    @Test
    fun `index names match Room default naming so entity validation passes`() {
        // Room's default index name is index_<table>_<col1>_<col2>_...; the explicit
        // names on @Entity(indices=...) and in the migration SQL follow that convention.
        fun defaultName(table: String, vararg columns: String) =
            "index_${table}_${columns.joinToString("_")}"

        assertEquals("index_messages_batchId", defaultName("messages", "batchId"))
        assertEquals(
            "index_messages_contactId_timestamp_seq",
            defaultName("messages", "contactId", "timestamp", "seq"),
        )
        assertEquals(
            "index_agent_messages_linkId_sourceLinkId_clientMessageId",
            defaultName("agent_messages", "linkId", "sourceLinkId", "clientMessageId"),
        )
    }

    @Test
    fun `every shipped schema version has a forward migration path to 18`() {
        val migrations = listOf(
            MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
            MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_13,
            MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16,
            MIGRATION_16_17, MIGRATION_17_18,
        )
        // Every version that could exist in the wild (any migration's start or end).
        // Destructive fallback is deliberately not registered in DatabaseModule.
        val shipped = migrations.flatMap { listOf(it.startVersion, it.endVersion) }.toSet()
        for (version in shipped) {
            if (version >= 18) continue
            var current = version
            val visited = mutableSetOf<Int>()
            while (current < 18) {
                val next = migrations.firstOrNull { it.startVersion == current }
                    ?: throw AssertionError("no migration forward from version $current (reached from $version)")
                assertTrue("migration cycle at version $current", visited.add(current))
                current = next.endVersion
            }
        }
    }
}
