package com.dan1eidtj.mayas.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChats(chats: List<ChatEntity>)

    @Query("DELETE FROM chats_table WHERE chatId NOT IN (:activeChatIds)")
    suspend fun deleteChatsNotIn(activeChatIds: List<String>)

    @androidx.room.Transaction
    suspend fun replaceAllChats(chats: List<ChatEntity>) {
        insertChats(chats)
        deleteChatsNotIn(chats.map { it.chatId })
    }
    @Query("SELECT * FROM chats_table ORDER BY updatedAt DESC")
    fun getChatsFlow(): Flow<List<ChatEntity>>


    @Query("""
        UPDATE chats_table 
        SET partnerName = :name,
            partnerAvatarUrl = :avatarUrl,
            partnerProfileIcon = :profileIcon,
            partnerProfileGlow = :glow,
            partnerUseCustomAvatar = :useCustomAvatar,
            partnerIsPremium = :isPremium,
            partnerAvatarFrame = :avatarFrame,
            partnerNameColor = :nameColor,
            partnerEmoji = :emoji,
            partnerVerified = :verified,
            partnerVerificationType = :verificationType,
            partnerVerifiedBy = :verifiedBy,
            partnerRank = :rank
        WHERE chatId = :chatId
    """)
    suspend fun updatePartnerInfo(
        chatId: String,
        name: String?,
        avatarUrl: String?,
        profileIcon: String?,
        glow: String?,
        useCustomAvatar: Boolean,
        isPremium: Boolean,
        avatarFrame: String?,
        nameColor: String?,
        emoji: String?,
        verified: Boolean,
        verificationType: String?,
        verifiedBy: String?,
        rank: Int
    )

    @Query("DELETE FROM chats_table")
    suspend fun clearAllChats()

    @Query("UPDATE chats_table SET draftText = NULL WHERE chatId = :chatId")
    suspend fun clearDraft(chatId: String)

    @Query("SELECT * FROM chats_table WHERE chatId = :chatId")
    suspend fun getChatById(chatId: String): ChatEntity?

    @Query("SELECT * FROM chats_table ORDER BY updatedAt DESC")
    suspend fun getChatsOnce(): List<ChatEntity>
}
