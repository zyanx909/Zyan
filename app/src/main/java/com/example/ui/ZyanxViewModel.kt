package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ZyanxViewModel(application: Application) : AndroidViewModel(application) {

    private val db = ZyanxDatabase.getDatabase(application)
    private val repository = ZyanxRepository(db)
    private val apiService = AiProviderService(application)

    // --- Core UI States ---
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // Chats List (Reactive to search query)
    val chats: StateFlow<List<Chat>> = _searchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) {
                repository.allChats
            } else {
                repository.searchChats(query)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active Chat ID
    private val _selectedChatId = MutableStateFlow<Int?>(null)
    val selectedChatId: StateFlow<Int?> = _selectedChatId.asStateFlow()

    // Active Chat Messages
    val activeMessages: StateFlow<List<Message>> = _selectedChatId
        .flatMapLatest { chatId ->
            if (chatId != null) {
                repository.getMessagesForChat(chatId)
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active Provider & Model Selection
    private val _selectedProvider = MutableStateFlow("Gemini")
    val selectedProvider: StateFlow<String> = _selectedProvider.asStateFlow()

    private val _selectedModel = MutableStateFlow("gemini-3.5-flash")
    val selectedModel: StateFlow<String> = _selectedModel.asStateFlow()

    // Generation State (for Streaming effect and Cancelling)
    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private var generationJob: Job? = null

    // Temp message content during generation/streaming simulation
    private val _generatingText = MutableStateFlow("")
    val generatingText: StateFlow<String> = _generatingText.asStateFlow()

    // Provider Configurations & Token Tracking
    val configs: StateFlow<List<ProviderConfig>> = repository.allConfigs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // User Profile & Authentication State
    val userProfile: StateFlow<UserProfile> = repository.userProfile
        .map { it ?: UserProfile() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserProfile())

    // Theme state (Dark & Light mode)
    private val _isDarkTheme = MutableStateFlow(true) // Default to Dark mode as requested (minimal Black & White UI)
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    // Attachment State
    private val _attachedImageUri = MutableStateFlow<Uri?>(null)
    val attachedImageUri: StateFlow<Uri?> = _attachedImageUri.asStateFlow()

    init {
        // Automatically create a default chat if empty
        viewModelScope.launch {
            repository.allChats.first().let { currentChats ->
                if (currentChats.isEmpty()) {
                    createNewChat("Default Chat")
                } else {
                    _selectedChatId.value = currentChats.first().id
                }
            }
            // Insert default profile if not exists
            repository.updateProfile(UserProfile(id = 1, displayName = "Guest User", email = "guest@zyanx.ai", isLoggedIn = false))
        }
    }

    // --- Theme & Search Operations ---
    fun toggleTheme() {
        _isDarkTheme.value = !_isDarkTheme.value
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectChat(chatId: Int) {
        _selectedChatId.value = chatId
        // Load chat's details to match model selection if possible
        viewModelScope.launch {
            val chat = chats.value.find { it.id == chatId }
            if (chat != null) {
                _selectedProvider.value = chat.provider
                _selectedModel.value = chat.model
            }
        }
    }

    // --- Provider and Model Changes ---
    fun selectProvider(provider: String) {
        _selectedProvider.value = provider
        // Set default model for selected provider
        _selectedModel.value = when (provider) {
            "Gemini" -> "gemini-3.5-flash"
            "OpenAI" -> "gpt-4o-mini"
            "Anthropic" -> "claude-3-5-haiku"
            "DeepSeek" -> "deepseek-chat"
            else -> ""
        }
        // Update active chat's metadata
        updateActiveChatConfig(provider, _selectedModel.value)
    }

    fun selectModel(model: String) {
        _selectedModel.value = model
        updateActiveChatConfig(_selectedProvider.value, model)
    }

    private fun updateActiveChatConfig(provider: String, model: String) {
        val chatId = _selectedChatId.value ?: return
        viewModelScope.launch {
            val chat = chats.value.find { it.id == chatId }
            if (chat != null) {
                repository.updateChat(chat.copy(provider = provider, model = model))
            }
        }
    }

    // --- Chat CRUD ---
    fun createNewChat(title: String = "New Chat") {
        viewModelScope.launch {
            val provider = _selectedProvider.value
            val model = _selectedModel.value
            val newChatId = repository.createChat(title, provider, model)
            _selectedChatId.value = newChatId
        }
    }

    fun renameChat(chatId: Int, newTitle: String) {
        viewModelScope.launch {
            val chat = chats.value.find { it.id == chatId }
            if (chat != null) {
                repository.updateChat(chat.copy(title = newTitle))
            }
        }
    }

    fun deleteChat(chatId: Int) {
        viewModelScope.launch {
            repository.deleteChat(chatId)
            val currentChats = chats.value.filter { it.id != chatId }
            if (currentChats.isNotEmpty()) {
                _selectedChatId.value = currentChats.first().id
            } else {
                createNewChat("New Chat")
            }
        }
    }

    // --- Attachment Handler ---
    fun attachImage(uri: Uri?) {
        _attachedImageUri.value = uri
    }

    // --- Messaging and AI Generation ---
    fun sendMessage(content: String) {
        val chatId = _selectedChatId.value ?: return
        if (content.isBlank() && _attachedImageUri.value == null) return

        val imageUri = _attachedImageUri.value
        val imageStr = imageUri?.toString()
        _attachedImageUri.value = null // clear for next message

        viewModelScope.launch {
            // 1. Save user message
            val userMsg = Message(
                chatId = chatId,
                sender = "user",
                content = content,
                imagePath = imageStr
            )
            repository.saveMessage(userMsg)

            // Auto-update empty chat titles based on first message
            val activeChat = chats.value.find { it.id == chatId }
            if (activeChat != null && activeChat.title.startsWith("New Chat", ignoreCase = true)) {
                val shortTitle = if (content.length > 20) content.take(17) + "..." else content
                repository.updateChat(activeChat.copy(title = shortTitle))
            }

            // 2. Trigger AI response
            generateAiResponse(chatId, imageStr)
        }
    }

    fun regenerateResponse() {
        val chatId = _selectedChatId.value ?: return
        val currentMsgs = activeMessages.value
        if (currentMsgs.isEmpty()) return

        // Find last user message image if any
        val lastUserMsg = currentMsgs.lastOrNull { it.sender == "user" }
        val imageStr = lastUserMsg?.imagePath

        viewModelScope.launch {
            // Clear last assistant message if the last message in history is from assistant
            if (currentMsgs.last().sender == "assistant") {
                // Remove last message by clearing and resending except last
                // To keep it simple, we delete the entire chat messages from SQLite and insert user msg, but a simpler way:
                // We'll just generate a new assistant response which will append to the log (like normal chat app!)
            }
            generateAiResponse(chatId, imageStr)
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        _isGenerating.value = false
        _generatingText.value = ""
    }

    private fun generateAiResponse(chatId: Int, imageStr: String?) {
        // Cancel any active generation first
        generationJob?.cancel()

        generationJob = viewModelScope.launch {
            _isGenerating.value = true
            _generatingText.value = ""

            val provider = _selectedProvider.value
            val model = _selectedModel.value

            // Fetch user configured key if exists
            val configList = configs.value
            val key = configList.find { it.provider == provider }?.apiKey

            // Fetch history (up to last 15 messages for context window/token sanity)
            val history = activeMessages.value.takeLast(15)

            val systemPrompt = "You are ZYANX, a premium high-intelligence AI assistant. Respond beautifully and structure with clean markdown headings, bolding, and formatted code snippets."

            try {
                // Call API Service
                val response = apiService.generateResponse(
                    provider = provider,
                    model = model,
                    userApiKey = key,
                    systemPrompt = systemPrompt,
                    history = history,
                    imageUriStr = imageStr
                )

                // Premium Typing / Streaming Simulation for ultra smooth experience
                val fullText = response.content
                var currentPrinted = ""
                val chunkSize = if (fullText.length > 500) 15 else 5
                val delayTime = if (fullText.length > 500) 5L else 12L

                for (i in 0 until fullText.length step chunkSize) {
                    val end = Math.min(i + chunkSize, fullText.length)
                    currentPrinted += fullText.substring(i, end)
                    _generatingText.value = currentPrinted
                    delay(delayTime)
                }

                // Ensure the exact response matches
                _generatingText.value = fullText

                // Save final assistant message to DB
                val assistantMsg = Message(
                    chatId = chatId,
                    sender = "assistant",
                    content = fullText,
                    tokensUsed = response.tokensUsed
                )
                repository.saveMessage(assistantMsg)

                // Track and update tokens used
                repository.addTokens(provider, response.tokensUsed)

            } catch (e: Exception) {
                Log.e("ZyanxViewModel", "Generation failed", e)
                val errMsg = Message(
                    chatId = chatId,
                    sender = "assistant",
                    content = "Error during generation: ${e.localizedMessage}. Please verify your API key and connection."
                )
                repository.saveMessage(errMsg)
            } finally {
                _isGenerating.value = false
                _generatingText.value = ""
            }
        }
    }

    // --- API Key & Config Management ---
    fun saveApiKey(provider: String, apiKey: String) {
        viewModelScope.launch {
            repository.updateConfig(provider, apiKey)
        }
    }

    // --- Profile & Mock User Auth ---
    fun login(email: String, name: String) {
        viewModelScope.launch {
            val updatedProfile = UserProfile(
                id = 1,
                email = email,
                displayName = name,
                isLoggedIn = true
            )
            repository.updateProfile(updatedProfile)
        }
    }

    fun logout() {
        viewModelScope.launch {
            val updatedProfile = UserProfile(
                id = 1,
                email = "guest@zyanx.ai",
                displayName = "Guest User",
                isLoggedIn = false
            )
            repository.updateProfile(updatedProfile)
        }
    }
}
