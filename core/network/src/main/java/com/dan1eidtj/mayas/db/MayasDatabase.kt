/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import java.util.concurrent.ConcurrentHashMap

@Database(
    entities = [ChatEntity::class, MessageEntity::class, OutboxEntity::class],
    version = 23,
    exportSchema = false
)
@androidx.room.TypeConverters(Converters::class)
abstract class MayasDatabase : RoomDatabase() {

    abstract fun chatDao(): ChatDao
    abstract fun messageDao(): MessageDao
    abstract fun outboxDao(): OutboxDao

    companion object {
        private const val LEGACY_NAME = "mayas_chats_database"
        private const val PREFIX = "mayas_db_"
        private const val ANONYMOUS = "anonymous"

        private val instances = ConcurrentHashMap<String, MayasDatabase>()
        @Volatile
        private var legacyRemoved = false

        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages_table ADD COLUMN animationId TEXT")
            }
        }

        private val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chats_table ADD COLUMN encryptionMode TEXT NOT NULL DEFAULT 'LEGACY'")
                db.execSQL("ALTER TABLE chats_table ADD COLUMN cryptoVersion INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS e2ee_envelopes_table (
                        chatId TEXT NOT NULL,
                        messageId TEXT NOT NULL,
                        senderUid TEXT NOT NULL,
                        senderDeviceId TEXT NOT NULL,
                        recipientUid TEXT NOT NULL,
                        recipientDeviceId TEXT NOT NULL,
                        protocolId TEXT NOT NULL,
                        protocolVersion INTEGER NOT NULL,
                        cryptoEpoch INTEGER NOT NULL,
                        ciphertextType TEXT NOT NULL,
                        ciphertextBase64 TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        PRIMARY KEY(chatId, messageId, recipientUid, recipientDeviceId)
                    )""".trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_e2ee_envelopes_table_chatId_timestamp " +
                        "ON e2ee_envelopes_table (chatId, timestamp)"
                )
            }
        }

        private val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chats_table ADD COLUMN cryptoProtocol TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE chats_table ADD COLUMN cryptoEpoch INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS index_e2ee_envelopes_table_chatId_timestamp")
                db.execSQL("DROP TABLE IF EXISTS e2ee_envelopes_table")
            }
        }

        fun nameFor(uid: String): String = PREFIX + uid

        fun currentUid(): String = FirebaseAuth.getInstance().currentUser?.uid ?: ANONYMOUS

        fun getDatabase(context: Context): MayasDatabase = getDatabaseFor(context, currentUid())

        fun getDatabaseFor(context: Context, uid: String): MayasDatabase {
            val app = context.applicationContext
            if (!legacyRemoved) {
                synchronized(this) {
                    if (!legacyRemoved) {
                        app.deleteDatabase(LEGACY_NAME)
                        legacyRemoved = true
                    }
                }
            }
            return instances[uid] ?: synchronized(this) {
                instances[uid] ?: Room.databaseBuilder(app, MayasDatabase::class.java, nameFor(uid))
                    .addMigrations(MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instances[uid] = it }
            }
        }

        fun databaseFiles(context: Context): List<File> {
            val dir = context.applicationContext.getDatabasePath(nameFor("probe")).parentFile ?: return emptyList()
            return dir.listFiles { file -> file.name.startsWith(PREFIX) }?.toList() ?: emptyList()
        }

        fun closeAndDelete(context: Context, uid: String) {
            instances.remove(uid)?.close()
            context.applicationContext.deleteDatabase(nameFor(uid))
        }
    }
}
