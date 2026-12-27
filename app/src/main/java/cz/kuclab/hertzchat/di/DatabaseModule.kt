package cz.kuclab.hertzchat.di

import android.content.Context
import androidx.room.Room
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.crypto.RoomSignalProtocolStore
import cz.kuclab.hertzchat.data.db.AppDatabase
import cz.kuclab.hertzchat.data.db.MIGRATION_4_5
import cz.kuclab.hertzchat.data.db.MIGRATION_5_6
import cz.kuclab.hertzchat.data.db.MIGRATION_6_7
import cz.kuclab.hertzchat.data.db.MIGRATION_7_8
import cz.kuclab.hertzchat.data.db.MIGRATION_8_9
import cz.kuclab.hertzchat.data.db.MIGRATION_10_11
import cz.kuclab.hertzchat.data.db.MIGRATION_11_13
import cz.kuclab.hertzchat.data.db.MIGRATION_12_13
import cz.kuclab.hertzchat.data.db.MIGRATION_13_14
import cz.kuclab.hertzchat.data.db.MIGRATION_14_15
import cz.kuclab.hertzchat.data.db.MIGRATION_15_16
import cz.kuclab.hertzchat.data.db.MIGRATION_16_17
import cz.kuclab.hertzchat.data.db.MIGRATION_17_18
import cz.kuclab.hertzchat.data.db.MIGRATION_18_19
import cz.kuclab.hertzchat.data.db.MIGRATION_19_20
import cz.kuclab.hertzchat.data.db.MIGRATION_20_21
import cz.kuclab.hertzchat.data.db.MIGRATION_9_10
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.security.SecureRandom
import javax.inject.Singleton
import net.sqlcipher.database.SupportFactory

private const val DB_PREFS_NAME = "hertzchat_db_prefs"
private const val KEY_DB_PASSPHRASE = "db_passphrase"
private const val DATABASE_NAME = "hertzchat.db"

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /** Random passphrase, itself stored only inside a Keystore-wrapped EncryptedSharedPreferences file - never written to disk in the clear. */
    @Synchronized
    private fun dbPassphrase(context: Context): ByteArray {
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        val prefs = EncryptedSharedPreferences.create(
            context,
            DB_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        val existing = prefs.getString(KEY_DB_PASSPHRASE, null)
        if (existing != null) {
            val decoded = android.util.Base64.decode(existing, android.util.Base64.NO_WRAP)
            check(decoded.size == 32) { "Stored database passphrase is invalid" }
            return decoded
        }
        check(!context.getDatabasePath(DATABASE_NAME).exists()) {
            "Database exists but its passphrase is missing; refusing to make it undecryptable"
        }

        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        // Losing this write on a quick restart would make the existing SQLCipher DB
        // undecryptable with a newly generated passphrase on the next launch.
        check(
            prefs.edit()
                .putString(KEY_DB_PASSPHRASE, android.util.Base64.encodeToString(fresh, android.util.Base64.NO_WRAP))
                .commit(),
        ) { "Could not persist database passphrase" }
        return fresh
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        net.sqlcipher.database.SQLiteDatabase.loadLibs(context)
        val factory = SupportFactory(dbPassphrase(context))
        return Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
            .openHelperFactory(factory)
            .addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_13, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21)
            // Never silently wipe chats, contacts or Signal prekeys on an unplanned
            // schema bump. Every supported upgrade needs an explicit Migration.
            .build()
    }

    @Provides
    fun provideContactDao(database: AppDatabase) = database.contactDao()

    @Provides
    fun provideMessageDao(database: AppDatabase) = database.messageDao()

    @Provides
    fun provideGroupDao(database: AppDatabase) = database.groupDao()

    @Provides
    fun provideGroupMemberDao(database: AppDatabase) = database.groupMemberDao()

    @Provides
    fun provideThreadReadStateDao(database: AppDatabase) = database.threadReadStateDao()

    @Provides
    fun provideAgentDao(database: AppDatabase) = database.agentDao()

    @Provides
    @Singleton
    fun provideSignalProtocolStore(
        database: AppDatabase,
        identityKeyManager: IdentityKeyManager,
    ): RoomSignalProtocolStore = RoomSignalProtocolStore(
        localIdentity = identityKeyManager.identityKeyPair(),
        localRegistrationId = identityKeyManager.registrationId(),
        sessionDao = database.sessionDao(),
        identityDao = database.identityDao(),
        preKeyDao = database.preKeyDao(),
        signedPreKeyDao = database.signedPreKeyDao(),
        kyberPreKeyDao = database.kyberPreKeyDao(),
    )
}
