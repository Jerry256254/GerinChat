package cz.kuclab.hertzchat.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter
    fun fromMessageType(value: MessageType): String = value.name

    @TypeConverter
    fun toMessageType(value: String): MessageType = MessageType.valueOf(value)

    @TypeConverter
    fun fromDeliveryState(value: DeliveryState): String = value.name

    @TypeConverter
    fun toDeliveryState(value: String): DeliveryState = DeliveryState.valueOf(value)
}

@Database(
    entities = [
        SessionEntity::class,
        IdentityEntity::class,
        PreKeyEntity::class,
        SignedPreKeyEntity::class,
        KyberPreKeyEntity::class,
        ContactEntity::class,
        MessageEntity::class,
        GroupEntity::class,
        GroupMemberEntity::class,
        ThreadReadStateEntity::class,
        AgentLinkEntity::class,
        AgentSyncStateEntity::class,
        AgentMessageEntity::class,
        AgentOutboxEntity::class,
    ],
    version = 18,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun identityDao(): IdentityDao
    abstract fun preKeyDao(): PreKeyDao
    abstract fun signedPreKeyDao(): SignedPreKeyDao
    abstract fun kyberPreKeyDao(): KyberPreKeyDao
    abstract fun contactDao(): ContactDao
    abstract fun messageDao(): MessageDao
    abstract fun groupDao(): GroupDao
    abstract fun groupMemberDao(): GroupMemberDao
    abstract fun threadReadStateDao(): ThreadReadStateDao
    abstract fun agentDao(): AgentDao
}
