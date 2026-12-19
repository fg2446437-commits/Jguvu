package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PeerEntity::class,
        MessageEntity::class,
        LocalGroupEntity::class,
        GroupMemberEntity::class,
        LocalStatusEntity::class,
        CallLogEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun peerDao(): PeerDao
    abstract fun messageDao(): MessageDao
    abstract fun groupDao(): GroupDao
    abstract fun statusDao(): StatusDao
    abstract fun callLogDao(): CallLogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN replyToMessageId TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN replyToSenderName TEXT")
                db.execSQL("ALTER TABLE messages ADD COLUMN replyToPreview TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_groups` (
                        `groupId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `colorInt` INTEGER NOT NULL,
                        `createdById` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`groupId`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `group_members` (
                        `groupId` TEXT NOT NULL,
                        `deviceId` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `joinedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`groupId`, `deviceId`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_statuses` (
                        `statusId` TEXT NOT NULL,
                        `authorId` TEXT NOT NULL,
                        `authorName` TEXT NOT NULL,
                        `authorAvatarColor` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `textContent` TEXT NOT NULL,
                        `backgroundColor` INTEGER NOT NULL,
                        `imagePath` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `expiresAt` INTEGER NOT NULL,
                        `isOutgoing` INTEGER NOT NULL,
                        `isViewed` INTEGER NOT NULL,
                        PRIMARY KEY(`statusId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_statuses_expiresAt` ON `local_statuses` (`expiresAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_statuses_authorId` ON `local_statuses` (`authorId`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_logs` (
                        `callId` TEXT NOT NULL,
                        `peerId` TEXT NOT NULL,
                        `peerName` TEXT NOT NULL,
                        `callType` TEXT NOT NULL,
                        `outcome` TEXT NOT NULL,
                        `isOutgoing` INTEGER NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `startedAt` INTEGER NOT NULL,
                        `endedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`callId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_call_logs_peerId_startedAt` ON `call_logs` (`peerId`, `startedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_call_logs_startedAt` ON `call_logs` (`startedAt`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN audienceMode TEXT NOT NULL DEFAULT 'ALL_CONTACTS'")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN audiencePeerIdsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN questionPrompt TEXT")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN questionAnswersJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN overlaysJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN trimStartMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN trimEndMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN isMuted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN musicLabel TEXT")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN audioDurationMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE local_statuses ADD COLUMN viewsCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "lanpulse_messenger.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
