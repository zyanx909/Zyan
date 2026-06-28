package com.example.data

import kotlinx.coroutines.flow.Flow

class ZyanxRepository(private val db: ZyanxDatabase) {

    private val chatDao = db.chatDao()
    private val messageDao = db.messageDao()
    private val configDao = db.providerConfigDao()
    private val profileDao = db.userProfileDao()

    // --- Chat Operations ---
    val allChats: Flow<List<Chat>> = chatDao.getAllChats()

    fun searchChats(query: String): Flow<List<Chat>> {
        return chatDao.searchChats(query)
    }

    suspend fun createChat(title: String, provider: String, model: String): Int {
        val chat = Chat(title = title, provider = provider, model = model)
        return chatDao.insertChat(chat).toInt()
    }

    suspend fun updateChat(chat: Chat) {
        chatDao.updateChat(chat)
    }

    suspend fun deleteChat(chatId: Int) {
        chatDao.deleteChatById(chatId)
    }

    // --- Message Operations ---
    fun getMessagesForChat(chatId: Int): Flow<List<Message>> {
        return messageDao.getMessagesForChat(chatId)
    }

    suspend fun saveMessage(message: Message): Int {
        return messageDao.insertMessage(message).toInt()
    }

    suspend fun clearMessagesForChat(chatId: Int) {
        messageDao.deleteMessagesForChat(chatId)
    }

    // --- Config Operations ---
    val allConfigs: Flow<List<ProviderConfig>> = configDao.getAllConfigs()

    suspend fun getConfigForProvider(provider: String): ProviderConfig? {
        return configDao.getConfigForProvider(provider)
    }

    suspend fun updateConfig(provider: String, apiKey: String) {
        configDao.insertConfig(ProviderConfig(provider = provider, apiKey = apiKey))
    }

    suspend fun addTokens(provider: String, tokens: Int) {
        configDao.addTokens(provider, tokens)
    }

    // --- Profile Operations ---
    val userProfile: Flow<UserProfile?> = profileDao.getUserProfile()

    suspend fun updateProfile(profile: UserProfile) {
        profileDao.insertProfile(profile)
    }
}
