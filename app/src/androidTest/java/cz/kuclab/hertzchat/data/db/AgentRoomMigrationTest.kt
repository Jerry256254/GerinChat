package cz.kuclab.hertzchat.data.db

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SupportFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real SQLCipher + Room validation; unlike the JVM proxy test this executes Room's schema checks. */
@RunWith(AndroidJUnit4::class)
class AgentRoomMigrationTest {
    @Test
    fun migration16To17CreatesAgentTablesAndPreservesOtherSchema() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "agent-migration-${System.nanoTime()}.db"
        SQLiteDatabase.loadLibs(context)
        // SupportFactory clears its passphrase after the first close. Every
        // reopen therefore needs a fresh factory with the same test passphrase.
        fun newFactory() = SupportFactory(ByteArray(32) { 0x42 })

        fun roomDatabase() = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(newFactory())
            .addMigrations(MIGRATION_16_17)
            .build()

        var migrated: AppDatabase? = null
        try {
            // Create the complete current schema first. Version 16 differs only by
            // the four agent tables, so removing them gives a realistic v16 DB
            // without requiring exported schema JSON (the app deliberately has none).
            val initial = roomDatabase()
            initial.openHelper.writableDatabase
            initial.close()
            val callback = object : SupportSQLiteOpenHelper.Callback(17) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
                override fun onUpgrade(
                    db: androidx.sqlite.db.SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = Unit
            }
            val helper = newFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(callback)
                    .build(),
            )
            val raw = helper.writableDatabase
            check(raw.version == 17)
            listOf("agent_outbox", "agent_messages", "agent_sync_state", "agent_links").forEach {
                raw.execSQL("DROP TABLE IF EXISTS $it")
            }
            raw.version = 16
            helper.close()

            val migratedDb = roomDatabase()
            migrated = migratedDb
            val db = migratedDb.openHelper.writableDatabase
            assertEquals(17, db.version)
            val tables = mutableSetOf<String>()
            db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name LIKE 'agent_%'").use { cursor ->
                while (cursor.moveToNext()) tables += cursor.getString(0)
            }
            assertTrue(tables.containsAll(setOf("agent_links", "agent_sync_state", "agent_messages", "agent_outbox")))

            runBlocking {
                val dao = migratedDb.agentDao()
                dao.upsertLink(
                    AgentLinkEntity(
                        linkId = "link",
                        conversationId = "conversation",
                        accountLabel = null,
                        deviceName = null,
                        scopes = "gerin.agent.read gerin.agent.write",
                        baselineSeq = 0L,
                        status = "OFFLINE",
                        notifyTopic = null,
                        notifyEnabled = false,
                        createdAtEpochMs = 1L,
                        lastSeenAtEpochMs = 1L,
                    ),
                )
                dao.upsertSyncState(
                    AgentSyncStateEntity(
                        linkId = "link",
                        afterSeq = 0L,
                        oldestSeq = 0L,
                        latestSeq = 0L,
                        lastSyncAtEpochMs = 1L,
                        lastErrorCode = null,
                    ),
                )
                dao.upsertMessage(
                    AgentMessageEntity(
                        linkId = "link",
                        messageId = "message",
                        clientMessageId = null,
                        seq = 1L,
                        fromMe = false,
                        text = "migrated",
                        timestamp = 1L,
                        revision = 1L,
                        replyToOrigin = null,
                        deleted = false,
                        deliveryState = "SENT",
                        attachmentsJson = "[]",
                    ),
                )
                assertEquals("migrated", dao.findMessage("link", "message")?.text)
                assertEquals("link", dao.findLink("link")?.linkId)
            }
        } finally {
            migrated?.close()
            context.deleteDatabase(dbName)
        }
    }
}
