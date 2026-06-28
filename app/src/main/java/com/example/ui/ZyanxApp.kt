package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import com.example.ui.theme.MyApplicationTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import com.example.data.Chat
import com.example.data.Message
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZyanxApp(viewModel: ZyanxViewModel = viewModel()) {
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val scope = rememberCoroutineScope()
    
    // UI Dialog overlays
    var showSettings by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    var chatToRename by remember { mutableStateOf<Chat?>(null) }
    
    // Mobile drawer state
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    MyApplicationTheme(darkTheme = isDarkTheme) {
        // Modal navigation drawer for mobile
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = true,
            drawerContent = {
                ModalDrawerSheet(
                    modifier = Modifier.width(300.dp),
                    drawerContainerColor = MaterialTheme.colorScheme.background,
                    drawerTonalElevation = 0.dp
                ) {
                    SidebarContent(
                        viewModel = viewModel,
                        onCloseDrawer = { scope.launch { drawerState.close() } },
                        onOpenSettings = { showSettings = true },
                        onOpenProfile = { showProfile = true },
                        onRenameChat = { chatToRename = it }
                    )
                }
            }
        ) {
            // Adaptive design check (Split screen for Tablet/Desktop layout vs Mobile)
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideScreen = maxWidth > 768.dp

                Row(modifier = Modifier.fillMaxSize()) {
                    if (isWideScreen) {
                        // Persistent Sidebar for Tablet/Desktop
                        Surface(
                            modifier = Modifier
                                .width(300.dp)
                                .fillMaxHeight(),
                            color = MaterialTheme.colorScheme.background,
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                            )
                        ) {
                            SidebarContent(
                                viewModel = viewModel,
                                onCloseDrawer = {}, // No-op on desktop
                                onOpenSettings = { showSettings = true },
                                onOpenProfile = { showProfile = true },
                                onRenameChat = { chatToRename = it }
                            )
                        }
                    }

                    // Main chat pane
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        MainChatContent(
                            viewModel = viewModel,
                            isWideScreen = isWideScreen,
                            onToggleSidebar = {
                                scope.launch {
                                    if (drawerState.isClosed) drawerState.open() else drawerState.close()
                                }
                            }
                        )
                    }
                }
            }
        }

        // --- Dialogs & Sheets ---
        if (showSettings) {
            SettingsDialog(
                viewModel = viewModel,
                onDismiss = { showSettings = false }
            )
        }

        if (showProfile) {
            ProfileDialog(
                viewModel = viewModel,
                onDismiss = { showProfile = false }
            )
        }

        chatToRename?.let { chat ->
            RenameChatDialog(
                chat = chat,
                onDismiss = { chatToRename = null },
                onRename = { newTitle ->
                    viewModel.renameChat(chat.id, newTitle)
                    chatToRename = null
                }
            )
        }
    }
}

// --- SideBar Drawer Component ---
@Composable
fun SidebarContent(
    viewModel: ZyanxViewModel,
    onCloseDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onRenameChat: (Chat) -> Unit
) {
    val chats by viewModel.chats.collectAsState()
    val activeChatId by viewModel.selectedChatId.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val profile by viewModel.userProfile.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // App title Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ZYANX",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 1.5.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
            )
            IconButton(
                onClick = { viewModel.toggleTheme() },
                modifier = Modifier.testTag("theme_toggle")
            ) {
                Icon(
                    imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                    contentDescription = "Toggle theme",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // "New Chat" prominent button
        OutlinedButton(
            onClick = {
                viewModel.createNewChat()
                onCloseDrawer()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("new_chat_button"),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.onBackground
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onBackground),
            shape = RoundedCornerShape(8.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "New Chat")
            Spacer(modifier = Modifier.width(8.dp))
            Text("NEW CHAT", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Search previous chats input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.setSearchQuery(it) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("search_chats_input"),
            placeholder = { Text("Search chats...", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.onBackground,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            ),
            shape = RoundedCornerShape(8.dp),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Previous Chats (Scroller)
        Text(
            text = "CHAT HISTORY",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
            letterSpacing = 1.sp
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            items(chats) { chat ->
                val isActive = chat.id == activeChatId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isActive) MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f) else Color.Transparent)
                        .clickable {
                            viewModel.selectChat(chat.id)
                            onCloseDrawer()
                        }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChatBubbleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (isActive) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = chat.title,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp,
                        color = if (isActive) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isActive) {
                        IconButton(
                            onClick = { onRenameChat(chat) },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Rename Chat",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = { viewModel.deleteChat(chat.id) },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete Chat",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        }

        Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), modifier = Modifier.padding(vertical = 12.dp))

        // Footer Actions: Settings, Profile & User State
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    onOpenProfile()
                    onCloseDrawer()
                }
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onBackground)
                    .wrapContentSize(Alignment.Center)
            ) {
                Text(
                    text = profile.displayName.take(1).uppercase(),
                    color = MaterialTheme.colorScheme.background,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.displayName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (profile.isLoggedIn) profile.email else "Local Mode",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = {
                    onOpenSettings()
                    onCloseDrawer()
                },
                modifier = Modifier.testTag("settings_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "API Keys & Settings",
                    tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                )
            }
        }
    }
}

// --- Main Chat Pane Component ---
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainChatContent(
    viewModel: ZyanxViewModel,
    isWideScreen: Boolean,
    onToggleSidebar: () -> Unit
) {
    val activeMessages by viewModel.activeMessages.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val generatingText by viewModel.generatingText.collectAsState()
    val selectedProvider by viewModel.selectedProvider.collectAsState()
    val selectedModel by viewModel.selectedModel.collectAsState()
    val attachedImageUri by viewModel.attachedImageUri.collectAsState()
    val configs by viewModel.configs.collectAsState()

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var inputText by remember { mutableStateOf("") }
    val context = LocalContext.current

    // Image Picker Setup
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        viewModel.attachImage(uri)
    }

    // Auto-scroll logic when list updates
    LaunchedEffect(activeMessages.size, generatingText.length) {
        if (activeMessages.isNotEmpty()) {
            listState.animateScrollToItem(activeMessages.size)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Top Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isWideScreen) {
                IconButton(onClick = onToggleSidebar) {
                    Icon(Icons.Default.Menu, contentDescription = "Menu")
                }
            }

            // Provider Selector pill
            ProviderSelectorPill(
                selectedProvider = selectedProvider,
                selectedModel = selectedModel,
                onProviderSelect = { viewModel.selectProvider(it) },
                onModelSelect = { viewModel.selectModel(it) }
            )

            Spacer(modifier = Modifier.weight(1f))

            // Token count total
            val totalTokens = configs.find { it.provider == selectedProvider }?.totalTokens ?: 0
            Surface(
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.05f),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Timeline,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$totalTokens tokens",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                    )
                }
            }
        }

        Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

        // Message Feed or Empty Dashboard state
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (activeMessages.isEmpty() && !isGenerating) {
                // Empty Hero Dashboard State
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.onBackground)
                            .wrapContentSize(Alignment.Center)
                    ) {
                        Text("ZX", color = MaterialTheme.colorScheme.background, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        text = "ZYANX INTELLIGENCE",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Premium multi-engine intelligence hub. Fully integrated. Minimal layout.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 400.dp)
                    )

                    Spacer(modifier = Modifier.height(36.dp))

                    // Dynamic Starter prompt chips
                    Text(
                        text = "TRY SUGGESTED",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
                        letterSpacing = 1.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    val starters = listOf(
                        "Code a custom gradient button in Jetpack Compose.",
                        "What is the difference between Claude 3.5 Sonnet and GPT-4o?",
                        "Analyze this image and explain the color theory.",
                        "Write a creative short story about deep-space exploration."
                    )

                    starters.forEach { starter ->
                        OutlinedCard(
                            onClick = {
                                inputText = starter
                                viewModel.sendMessage(starter)
                                inputText = ""
                            },
                            modifier = Modifier
                                .widthIn(max = 450.dp)
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        ) {
                            Text(
                                text = starter,
                                modifier = Modifier.padding(14.dp),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            } else {
                // Messages scrolling feed
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    items(activeMessages) { message ->
                        MessageItem(
                            message = message,
                            onRegenerate = { viewModel.regenerateResponse() }
                        )
                    }

                    // Render current stream text
                    if (isGenerating && generatingText.isNotEmpty()) {
                        item {
                            MessageItem(
                                message = Message(
                                    chatId = 0,
                                    sender = "assistant",
                                    content = generatingText
                                )
                            )
                        }
                    }

                    // Render Typing Loader if completely empty response but wait API
                    if (isGenerating && generatingText.isEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onBackground)
                                        .wrapContentSize(Alignment.Center)
                                ) {
                                    Text("ZX", color = MaterialTheme.colorScheme.background, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    (1..3).forEach {
                                        typingDot()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- Bottom input field and controls ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Attached image preview thumb
            attachedImageUri?.let { uri ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        AsyncImage(
                            model = uri,
                            contentDescription = "Attached media",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(onClick = { viewModel.attachImage(null) }) {
                        Icon(Icons.Default.Close, contentDescription = "Remove attachment", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Input Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Attach button
                IconButton(
                    onClick = { imagePickerLauncher.launch("image/*") },
                    modifier = Modifier.testTag("attach_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Attach image",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }

                // Main Text Input
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("message_input_bar"),
                    placeholder = { Text("Ask ZYANX...", fontSize = 14.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.onBackground,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    trailingIcon = {
                        if (isGenerating) {
                            IconButton(
                                onClick = { viewModel.stopGeneration() },
                                modifier = Modifier.testTag("stop_generation_button")
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.width(8.dp))

                // Send Button
                IconButton(
                    onClick = {
                        if (inputText.isNotBlank() || attachedImageUri != null) {
                            viewModel.sendMessage(inputText)
                            inputText = ""
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onBackground)
                        .testTag("send_message_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Send",
                        tint = MaterialTheme.colorScheme.background
                    )
                }
            }
        }
    }
}

@Composable
fun typingDot() {
    val transition = rememberInfiniteTransition()
    val scale by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        )
    )
    Box(
        modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = scale))
    )
}

// --- Message Row UI Component ---
@Composable
fun MessageItem(
    message: Message,
    onRegenerate: () -> Unit = {}
) {
    val clipboardManager = LocalClipboardManager.current
    val isUser = message.sender == "user"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onBackground)
                    .wrapContentSize(Alignment.Center)
            ) {
                Text("ZX", color = MaterialTheme.colorScheme.background, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.width(12.dp))
        }

        Column(
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            // Render user image if attached to message
            message.imagePath?.let { uriStr ->
                Box(
                    modifier = Modifier
                        .padding(bottom = 6.dp)
                        .widthIn(max = 240.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    AsyncImage(
                        model = uriStr,
                        contentDescription = "User uploaded media",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Message Bubble Text Card
            Surface(
                color = if (isUser) MaterialTheme.colorScheme.onBackground.copy(alpha = 0.05f) else Color.Transparent,
                shape = RoundedCornerShape(12.dp),
                border = if (isUser) BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)) else null
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    MarkdownText(text = message.content)
                }
            }

            // Assistant Toolbar (Copy / Regenerate)
            if (!isUser && message.content.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { clipboardManager.setText(AnnotatedString(message.content)) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy message",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                        )
                    }
                    IconButton(
                        onClick = onRegenerate,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Regenerate",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }

        if (isUser) {
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f))
                    .wrapContentSize(Alignment.Center)
            ) {
                Text("U", color = MaterialTheme.colorScheme.onBackground, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// --- Dynamic Provider Dropdown Selector ---
@Composable
fun ProviderSelectorPill(
    selectedProvider: String,
    selectedModel: String,
    onProviderSelect: (String) -> Unit,
    onModelSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    val providers = listOf(
        "Gemini" to listOf("gemini-3.5-flash", "gemini-3.1-pro-preview"),
        "OpenAI" to listOf("gpt-4o-mini", "gpt-4o"),
        "Anthropic" to listOf("claude-3-5-haiku", "claude-3-5-sonnet"),
        "DeepSeek" to listOf("deepseek-chat", "deepseek-coder")
    )

    Box {
        Surface(
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.clickable { expanded = true }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$selectedProvider • $selectedModel",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(MaterialTheme.colorScheme.background)
        ) {
            providers.forEach { (provider, models) ->
                DropdownMenuItem(
                    text = {
                        Text(provider, fontWeight = FontWeight.Bold)
                    },
                    onClick = {
                        onProviderSelect(provider)
                        expanded = false
                    }
                )
                models.forEach { model ->
                    DropdownMenuItem(
                        text = {
                            Text("  $model", fontSize = 12.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                        },
                        onClick = {
                            onProviderSelect(provider)
                            onModelSelect(model)
                            expanded = false
                        }
                    )
                }
                Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            }
        }
    }
}

// --- Overlay Dialog 1: API Keys Settings ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    viewModel: ZyanxViewModel,
    onDismiss: () -> Unit
) {
    val configs by viewModel.configs.collectAsState()
    
    var geminiKey by remember { mutableStateOf("") }
    var openaiKey by remember { mutableStateOf("") }
    var anthropicKey by remember { mutableStateOf("") }
    var deepseekKey by remember { mutableStateOf("") }

    // Init keys
    LaunchedEffect(configs) {
        geminiKey = configs.find { it.provider == "Gemini" }?.apiKey ?: ""
        openaiKey = configs.find { it.provider == "OpenAI" }?.apiKey ?: ""
        anthropicKey = configs.find { it.provider == "Anthropic" }?.apiKey ?: ""
        deepseekKey = configs.find { it.provider == "DeepSeek" }?.apiKey ?: ""
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "API KEY MANAGEMENT",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Configure custom engine credentials below. If Gemini key is empty, we fall back to global app keys.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                )

                Divider(modifier = Modifier.padding(vertical = 16.dp))

                // Gemini Key
                Text("GOOGLE GEMINI API KEY", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = geminiKey,
                    onValueChange = { geminiKey = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("gemini_key_input"),
                    placeholder = { Text("Enter Gemini Key") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.onBackground)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // OpenAI Key
                Text("OPENAI CHATGPT API KEY", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = openaiKey,
                    onValueChange = { openaiKey = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("openai_key_input"),
                    placeholder = { Text("Enter OpenAI Key") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.onBackground)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Anthropic Key
                Text("ANTHROPIC CLAUDE API KEY", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = anthropicKey,
                    onValueChange = { anthropicKey = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("anthropic_key_input"),
                    placeholder = { Text("Enter Anthropic Key") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.onBackground)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // DeepSeek Key
                Text("DEEPSEEK API KEY", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = deepseekKey,
                    onValueChange = { deepseekKey = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("deepseek_key_input"),
                    placeholder = { Text("Enter DeepSeek Key") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.onBackground)
                )

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", color = MaterialTheme.colorScheme.onBackground)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = {
                            viewModel.saveApiKey("Gemini", geminiKey)
                            viewModel.saveApiKey("OpenAI", openaiKey)
                            viewModel.saveApiKey("Anthropic", anthropicKey)
                            viewModel.saveApiKey("DeepSeek", deepseekKey)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("save_settings_button")
                    ) {
                        Text("SAVE CONFIG", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// --- Overlay Dialog 2: Profile Page & Auth ---
@Composable
fun ProfileDialog(
    viewModel: ZyanxViewModel,
    onDismiss: () -> Unit
) {
    val profile by viewModel.userProfile.collectAsState()
    
    var email by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }

    LaunchedEffect(profile) {
        email = profile.email
        displayName = profile.displayName
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "USER PROFILE",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    modifier = Modifier.align(Alignment.Start)
                )

                Divider(modifier = Modifier.padding(vertical = 16.dp))

                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onBackground)
                        .wrapContentSize(Alignment.Center)
                ) {
                    Text(
                        text = displayName.take(1).uppercase(),
                        color = MaterialTheme.colorScheme.background,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (profile.isLoggedIn) {
                    Text(
                        text = profile.displayName,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = profile.email,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = { viewModel.logout() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("logout_button")
                    ) {
                        Text("SIGN OUT", fontWeight = FontWeight.Bold)
                    }
                } else {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        modifier = Modifier.fillMaxWidth().testTag("profile_display_name_input"),
                        placeholder = { Text("Display Name") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.onBackground)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        modifier = Modifier.fillMaxWidth().testTag("profile_email_input"),
                        placeholder = { Text("Email address") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.onBackground)
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = {
                            if (email.isNotBlank() && displayName.isNotBlank()) {
                                viewModel.login(email, displayName)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("login_button")
                    ) {
                        Text("SIGN IN / CREATE ACCOUNT", fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Simulated Google Login
                    OutlinedButton(
                        onClick = {
                            viewModel.login("lostxzyan@gmail.com", "Zyanx User")
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("google_login_button"),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onBackground),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = "Google Sign In",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("CONTINUE WITH GOOGLE", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                TextButton(onClick = onDismiss) {
                    Text("CLOSE", color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
    }
}

// --- Overlay Dialog 3: Rename Chat ---
@Composable
fun RenameChatDialog(
    chat: Chat,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var text by remember { mutableStateOf(chat.title) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("RENAME CHAT", fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.onBackground),
                    modifier = Modifier.testTag("rename_chat_input")
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", color = MaterialTheme.colorScheme.onBackground)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = { onRename(text) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background),
                        modifier = Modifier.testTag("confirm_rename_button")
                    ) {
                        Text("CONFIRM")
                    }
                }
            }
        }
    }
}
