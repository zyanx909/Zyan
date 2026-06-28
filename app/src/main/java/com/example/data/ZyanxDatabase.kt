package com.example.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

// --- Entities ---

@Entity(tableName = "chats")
data class Chat(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val provider: String, // "Gemini", "OpenAI", "Anthropic", "DeepSeek"
    val model: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = Chat::class,
            parentColumns = ["id"],
            childColumns = ["chatId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("chatId")]
)
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val chatId: Int,
    val sender: String, // "user", "assistant"
    val content: String,
    val imagePath: String? = null, // Path to local images/files
    val timestamp: Long = System.currentTimeMillis(),
    val tokensUsed: Int = 0
)

@Entity(tableName = "provider_configs")
data class ProviderConfig(
    @PrimaryKey val provider: String, // "Gemini", "OpenAI", "Anthropic", "DeepSeek"
    val apiKey: String,
    val totalTokens: Long = 0
)

@Entity(tableName = "user_profile")
data class UserProfile(
    @PrimaryKey val id: Int = 1,
    val email: String = "guest@zyanx.ai",
    val displayName: String = "Guest User",
    val avatarUrl: String? = null,
    val isLoggedIn: Boolean = false
)

// --- DAOs ---

@Dao
interface ChatDao {
    @Query("SELECT * FROM chats ORDER BY timestamp DESC")
    fun getAllChats(): Flow<List<Chat>>

    @Query("SELECT * FROM chats WHERE title LIKE '%' || :query || '%' ORDER BY timestamp DESC")
    fun searchChats(query: String): Flow<List<Chat>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChat(chat: Chat): Long

    @Update
    suspend fun updateChat(chat: Chat)

    @Query("DELETE FROM chats WHERE id = :id")
    suspend fun deleteChatById(id: Int)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY timestamp ASC")
    fun getMessagesForChat(chatId: Int): Flow<List<Message>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: Message): Long

    @Query("DELETE FROM messages WHERE chatId = :chatId")
    suspend fun deleteMessagesForChat(chatId: Int)
}

@Dao
interface ProviderConfigDao {
    @Query("SELECT * FROM provider_configs")
    fun getAllConfigs(): Flow<List<ProviderConfig>>

    @Query("SELECT * FROM provider_configs WHERE provider = :provider")
    suspend fun getConfigForProvider(provider: String): ProviderConfig?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConfig(config: ProviderConfig)

    @Query("UPDATE provider_configs SET totalTokens = totalTokens + :tokens WHERE provider = :provider")
    suspend fun addTokens(provider: String, tokens: Int)
}

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun getUserProfile(): Flow<UserProfile?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: UserProfile)
}

// --- Database ---

@Database(
    entities = [Chat::class, Message::class, ProviderConfig::class, UserProfile::class],
    version = 1,
    exportSchema = false
)
abstract class ZyanxDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun messageDao(): MessageDao
    abstract fun providerConfigDao(): ProviderConfigDao
    abstract fun userProfileDao(): UserProfileDao

    companion object {
        @Volatile
        private var INSTANCE: ZyanxDatabase? = null

        fun getDatabase(context: Context): ZyanxDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ZyanxDatabase::class.java,
                    "zyanx_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
