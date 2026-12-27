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

/** Real SQLCipher + Room validation; these tests require an Android runtime. */
@RunWith(AndroidJUnit4::class)
class AgentRoomMigrationTest {
    private fun newFactory() = SupportFactory(ByteArray(32) { 0x42 })

    private fun roomDatabase(context: android.content.Context, dbName: String) =
        Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(newFactory())
            .addMigrations(MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21)
            .build()

    private fun rawHelper(context: android.content.Context, dbName: String): SupportSQLiteOpenHelper {
        val callback = object : SupportSQLiteOpenHelper.Callback(21) {
            override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
            override fun onUpgrade(
                db: androidx.sqlite.db.SupportSQLiteDatabase,
                oldVersion: Int,
                newVersion: Int,
            ) = Unit
            override fun onDowngrade(
                db: androidx.sqlite.db.SupportSQLiteDatabase,
                oldVersion: Int,
                newVersion: Int,
            ) = Unit
        }
        return newFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build(),
        )
    }

    private fun createCurrentSchema(context: android.content.Context, dbName: String) {
        val initial = roomDatabase(context, dbName)
        initial.openHelper.writableDatabase
        initial.close()
    }

    @Test
    fun migration16To18CreatesAgentTablesAndPreservesOtherSchema() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "agent-migration-16-${System.nanoTime()}.db"
        SQLiteDatabase.loadLibs(context)
        var rawHelper: SupportSQLiteOpenHelper? = null
        var migrated: AppDatabase? = null
        try {
            createCurrentSchema(context, dbName)
            val helper = rawHelper(context, dbName).also { rawHelper = it }
            val raw = helper.writableDatabase
            check(raw.version == 21)
            listOf("agent_outbox", "agent_messages", "agent_sync_state", "agent_links").forEach {
                raw.execSQL("DROP TABLE IF EXISTS $it")
            }
            raw.version = 16
            helper.close()
            rawHelper = null

            val migratedDb = roomDatabase(context, dbName)
            migrated = migratedDb
            val db = migratedDb.openHelper.writableDatabase
            assertEquals(21, db.version)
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
            }
        } finally {
            rawHelper?.close()
            migrated?.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migration17To18AddsOriginBackfillsHistoryAndCreatesIndex() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "agent-migration-17-${System.nanoTime()}.db"
        SQLiteDatabase.loadLibs(context)
        var rawHelper: SupportSQLiteOpenHelper? = null
        var migrated: AppDatabase? = null
        try {
            createCurrentSchema(context, dbName)
            val helper = rawHelper(context, dbName).also { rawHelper = it }
            val raw = helper.writableDatabase
            check(raw.version == 21)
            raw.execSQL("DROP TABLE IF EXISTS agent_messages")
            raw.execSQL(
                """
                CREATE TABLE agent_messages (
                    linkId TEXT NOT NULL,
                    messageId TEXT NOT NULL,
                    clientMessageId TEXT,
                    seq INTEGER NOT NULL,
                    fromMe INTEGER NOT NULL,
                    text TEXT NOT NULL,
                    timestamp INTEGER NOT NULL,
                    revision INTEGER NOT NULL,
                    replyToOrigin TEXT,
                    deleted INTEGER NOT NULL,
                    archived INTEGER NOT NULL,
                    deliveryState TEXT NOT NULL,
                    attachmentsJson TEXT NOT NULL,
                    isFinal INTEGER NOT NULL DEFAULT 1,
                    PRIMARY KEY(linkId, messageId)
                )
                """.trimIndent(),
            )
            raw.execSQL("CREATE INDEX index_agent_messages_linkId_timestamp_seq ON agent_messages(linkId, timestamp, seq)")
            raw.execSQL("CREATE INDEX index_agent_messages_linkId_clientMessageId ON agent_messages(linkId, clientMessageId)")
            raw.execSQL(
                "INSERT INTO agent_messages (linkId, messageId, clientMessageId, seq, fromMe, text, timestamp, revision, replyToOrigin, deleted, archived, deliveryState, attachmentsJson, isFinal) " +
                    "VALUES ('link', 'message', 'client', 1, 1, 'keep me', 1, 0, NULL, 0, 0, 'SENT', '[]', 1)",
            )
            raw.version = 17
            helper.close()
            rawHelper = null

            val migratedDb = roomDatabase(context, dbName)
            migrated = migratedDb
            val db = migratedDb.openHelper.writableDatabase
            assertEquals(21, db.version)
            runBlocking {
                val message = migratedDb.agentDao().findMessage("link", "message")
                assertEquals("keep me", message?.text)
                assertEquals("link", message?.sourceLinkId)
                // Migrations backfill pre-tools/content rows without wiping history.
                assertEquals("[]", message?.toolsJson)
                assertEquals(null, message?.contentJson)
                assertEquals("[]", message?.spacesJson)
            }
            var indexFound = false
            db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_agent_messages_linkId_sourceLinkId_clientMessageId'").use { cursor ->
                indexFound = cursor.moveToFirst()
            }
            assertTrue(indexFound)
        } finally {
            rawHelper?.close()
            migrated?.close()
            context.deleteDatabase(dbName)
        }
    }
}
