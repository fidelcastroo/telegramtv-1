package com.telegramplus.telegram

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import com.telegramplus.data.local.AppSettings
import com.telegramplus.data.local.SettingsStore
import com.telegramplus.data.local.TelegramAuthStep
import com.telegramplus.engine.TechLogStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class TdLibException(
    val code: Int,
    override val message: String
) : Exception("TDLib [$code]: $message")

data class TelegriveChannelInfo(
    val channelId: Long,
    val rootMessageId: Long,
    val driveUuid: String,
    val indexMessageId: Long,
    val channelTitle: String = TelegriveProtocol.CHANNEL_TITLE
)

@Immutable
data class TelegramSessionState(
    val authState: TdApi.AuthorizationState? = null,
    val apiId: Int = 0,
    val apiHash: String = "",
    val phoneNumber: String = "",
    val userId: Long = 0L,
    val userDisplayName: String = "",
    val username: String = "",
    val passwordHint: String = "",
    val authStep: TelegramAuthStep = TelegramAuthStep.DISCONNECTED,
    val channelId: Long = 0L,
    val channelTitle: String = TelegriveProtocol.CHANNEL_TITLE
) {
    val isConnected: Boolean
        get() = authState is TdApi.AuthorizationStateReady || authStep == TelegramAuthStep.CONNECTED

    val hasStorageChannel: Boolean
        get() = channelId != 0L

    companion object {
        fun from(authState: TdApi.AuthorizationState?, settings: AppSettings): TelegramSessionState {
            val step = when (authState) {
                is TdApi.AuthorizationStateReady -> TelegramAuthStep.CONNECTED
                is TdApi.AuthorizationStateWaitCode -> TelegramAuthStep.CODE_REQUIRED
                is TdApi.AuthorizationStateWaitPassword -> TelegramAuthStep.PASSWORD_REQUIRED
                is TdApi.AuthorizationStateWaitTdlibParameters,
                is TdApi.AuthorizationStateWaitPhoneNumber,
                is TdApi.AuthorizationStateLoggingOut,
                is TdApi.AuthorizationStateClosing,
                is TdApi.AuthorizationStateClosed,
                null -> TelegramAuthStep.DISCONNECTED
                else -> TelegramAuthStep.DISCONNECTED
            }
            val hint = (authState as? TdApi.AuthorizationStateWaitPassword)?.passwordHint.orEmpty()
            return TelegramSessionState(
                authState = authState,
                apiId = settings.telegramApiId,
                apiHash = settings.telegramApiHash,
                phoneNumber = settings.telegramPhoneNumber,
                userId = settings.telegramUserId,
                userDisplayName = settings.telegramAccountName,
                username = settings.telegramUsername,
                passwordHint = hint,
                authStep = step,
                channelId = settings.telegramChannelId,
                channelTitle = settings.telegramChannelTitle.ifBlank { TelegriveProtocol.CHANNEL_TITLE }
            )
        }
    }
}

object TdLibManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clientLock = Any()
    private val authMutex = Mutex()
    private val channelMutex = Mutex()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var settingsStore: SettingsStore? = null

    @Volatile
    private var logStore: TechLogStore? = null

    @Volatile
    private var client: Client? = null

    @Volatile
    private var configuredApiId: Int = 0

    @Volatile
    private var configuredApiHash: String = ""

    @Volatile
    private var onSessionReadyCallback: (suspend () -> Unit)? = null

    private val pendingRecreateClient = AtomicBoolean(false)
    private val autoApplySavedParams = AtomicBoolean(true)

    @Volatile
    private var verifiedChannelId: Long = 0L

    private val _authorizationState = MutableStateFlow<TdApi.AuthorizationState?>(null)
    val authorizationState: StateFlow<TdApi.AuthorizationState?> = _authorizationState.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _fileUpdates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 512)
    val fileUpdates: SharedFlow<TdApi.File> = _fileUpdates.asSharedFlow()

    private val latestFiles = ConcurrentHashMap<Int, TdApi.File>()
    private val activeStreamReaders = ConcurrentHashMap<Int, AtomicInteger>()
    private val sliceRequestMutexes = ConcurrentHashMap<Int, Mutex>()
    private val pendingMessageSends = ConcurrentHashMap<Long, CompletableDeferred<TdApi.Message>>()
    private val earlySendCompletions = ConcurrentHashMap<Long, Result<TdApi.Message>>()

    fun initialize(
        context: Context,
        settingsStore: SettingsStore,
        logStore: TechLogStore
    ) {
        this.appContext = context.applicationContext
        this.settingsStore = settingsStore
        this.logStore = logStore

        runCatching {
            Client.execute(TdApi.SetLogVerbosityLevel(1))
        }
        ensureClient()
    }

    fun registerSessionReadySyncCallback(callback: suspend () -> Unit) {
        this.onSessionReadyCallback = callback
        if (_authorizationState.value is TdApi.AuthorizationStateReady) {
            scope.launch {
                runCatching { callback() }
            }
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    fun isReady(): Boolean = _authorizationState.value is TdApi.AuthorizationStateReady

    suspend fun awaitReadyIfConfigured(timeoutMs: Long = 12_000L): Boolean {
        if (isReady()) return true
        val saved = runCatching { settingsStore?.current() }.getOrNull()
        if (saved == null || saved.telegramApiId <= 0 || saved.telegramApiHash.isBlank()) {
            return false
        }
        ensureClient()
        val state = withTimeoutOrNull(timeoutMs) {
            _authorizationState.first { auth ->
                auth is TdApi.AuthorizationStateReady ||
                    auth is TdApi.AuthorizationStateWaitPhoneNumber ||
                    auth is TdApi.AuthorizationStateWaitCode ||
                    auth is TdApi.AuthorizationStateWaitPassword
            }
        }
        return state is TdApi.AuthorizationStateReady || isReady()
    }

    private fun ensureClient(): Client {
        client?.let { return it }
        synchronized(clientLock) {
            client?.let { return it }
            val created = Client.create(
                { result -> handleUpdate(result) },
                { err ->
                    logStore?.add("TDLIB", "Update exception: ${err.message ?: err.javaClass.simpleName}")
                },
                { err ->
                    logStore?.add("TDLIB", "Default exception: ${err.message ?: err.javaClass.simpleName}")
                }
            )
            client = created
            return created
        }
    }

    private fun handleUpdate(obj: TdApi.Object) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> {
                onAuthorizationStateChanged(obj.authorizationState)
            }
            is TdApi.UpdateFile -> {
                val f = obj.file
                latestFiles[f.id] = f
                _fileUpdates.tryEmit(f)
            }
            is TdApi.UpdateMessageSendSucceeded -> {
                val deferred = pendingMessageSends.remove(obj.oldMessageId)
                if (deferred != null) {
                    deferred.complete(obj.message)
                } else {
                    earlySendCompletions[obj.oldMessageId] = Result.success(obj.message)
                }
            }
            is TdApi.UpdateMessageSendFailed -> {
                val ex = TdLibException(obj.error.code, obj.error.message ?: "Mesaj gönderilemedi")
                val deferred = pendingMessageSends.remove(obj.oldMessageId)
                if (deferred != null) {
                    deferred.completeExceptionally(ex)
                } else {
                    earlySendCompletions[obj.oldMessageId] = Result.failure(ex)
                }
            }
        }
    }

    private fun onAuthorizationStateChanged(state: TdApi.AuthorizationState) {
        _authorizationState.value = state
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                _lastError.value = null
                logStore?.add("TDLIB", "Durum: AuthorizationStateWaitTdlibParameters")
                if (autoApplySavedParams.get()) {
                    scope.launch {
                        val saved = runCatching { settingsStore?.current() }.getOrNull()
                        if (saved != null && saved.telegramApiId > 0 && saved.telegramApiHash.isNotBlank()) {
                            runCatching {
                                sendTdlibParametersInternal(saved.telegramApiId, saved.telegramApiHash)
                            }.onFailure { err ->
                                logStore?.add("TDLIB", "Otomatik SetTdlibParameters bilgisi: ${err.message}")
                            }
                        }
                    }
                }
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                _lastError.value = null
                logStore?.add("TDLIB", "Durum: AuthorizationStateWaitPhoneNumber")
            }

            is TdApi.AuthorizationStateWaitCode -> {
                _lastError.value = null
                logStore?.add("TDLIB", "Durum: AuthorizationStateWaitCode")
            }

            is TdApi.AuthorizationStateWaitPassword -> {
                _lastError.value = null
                logStore?.add("TDLIB", "Durum: AuthorizationStateWaitPassword")
            }

            is TdApi.AuthorizationStateReady -> {
                _lastError.value = null
                logStore?.add("TDLIB", "Durum: AuthorizationStateReady (çevrimdışı gizlilik modu aktif)")
                client?.send(
                    TdApi.SetOption("online", TdApi.OptionValueBoolean(false)),
                    { }
                )
                scope.launch {
                    runCatching {
                        val me = sendSuspend(TdApi.GetMe())
                        val displayName = listOf(me.firstName, me.lastName)
                            .map { it.orEmpty().trim() }
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                            .ifBlank {
                                me.usernames?.editableUsername?.let { "@$it" } ?: "Telegram Kullanıcısı"
                            }
                        val username = me.usernames?.editableUsername.orEmpty()
                        val phone = me.phoneNumber.orEmpty()
                        settingsStore?.setTelegramAccountInfo(
                            accountName = displayName,
                            userId = me.id,
                            username = username,
                            phoneNumber = phone
                        )
                        logStore?.add("TDLIB", "Bağlanan hesap: $displayName (ID: ${me.id})")
                    }.onFailure { err ->
                        logStore?.add("TDLIB", "GetMe hatası: ${err.message}")
                    }

                    runCatching {
                        verifiedChannelId = 0L
                        ensureTelegriveChannel(forceRescan = true)
                        onSessionReadyCallback?.invoke()
                    }.onFailure { err ->
                        logStore?.add("TDLIB", "Telegrive kanal/indeks hazırlığı hatası: ${err.message}")
                    }
                }
            }

            is TdApi.AuthorizationStateLoggingOut -> {
                logStore?.add("TDLIB", "Durum: AuthorizationStateLoggingOut")
            }

            is TdApi.AuthorizationStateClosing -> {
                logStore?.add("TDLIB", "Durum: AuthorizationStateClosing")
            }

            is TdApi.AuthorizationStateClosed -> {
                logStore?.add("TDLIB", "Durum: AuthorizationStateClosed")
                verifiedChannelId = 0L
                latestFiles.clear()
                synchronized(clientLock) {
                    client = null
                    configuredApiId = 0
                    configuredApiHash = ""
                }
                if (pendingRecreateClient.compareAndSet(true, false)) {
                    ensureClient()
                }
            }
        }
    }

    suspend fun <T : TdApi.Object> sendSuspend(query: TdApi.Function<T>): T =
        suspendCancellableCoroutine { cont ->
            val activeClient = ensureClient()
            activeClient.send(
                query,
                { result ->
                    if (!cont.isActive) return@send
                    when (result) {
                        is TdApi.Error -> cont.resumeWithException(
                            TdLibException(result.code, result.message ?: "TDLib hatası")
                        )
                        else -> {
                            @Suppress("UNCHECKED_CAST")
                            cont.resume(result as T)
                        }
                    }
                },
                { throwable ->
                    if (cont.isActive) {
                        cont.resumeWithException(throwable)
                    }
                }
            )
        }

    // --- Telegrive Private Channel & Root Pinned Message ---

    private data class ChannelDiscoveryCandidate(
        val chat: TdApi.Chat,
        val supergroup: TdApi.Supergroup?,
        val isCreator: Boolean,
        val isPrivate: Boolean,
        val titleMatches: Boolean,
        val titlePriority: Int,
        val hasIndex: Boolean,
        val hasValidNonEmptyIndex: Boolean,
        val hasDriveRoot: Boolean,
        val hasVfsProtocol: Boolean,
        val isPopulated: Boolean,
        val indexItemsCount: Int,
        val messageCount: Int,
        val mediaCount: Int,
        val creationDateSec: Int,
        val rootMessage: TdApi.Message?,
        val indexMessage: TdApi.Message?
    )

    suspend fun ensureTelegriveChannel(forceRescan: Boolean = false): TelegriveChannelInfo = channelMutex.withLock {
        if (!isReady()) {
            throw IllegalStateException("Telegram TDLib oturumu hazır değil.")
        }

        if (forceRescan) {
            verifiedChannelId = 0L
        }

        val savedSettings = settingsStore?.current()
        val savedId = savedSettings?.telegramChannelId ?: 0L
        var chosenCandidate: ChannelDiscoveryCandidate? = null

        // 1. Fast path for an already-verified populated channel when not forcing a rescan
        if (!forceRescan && savedId != 0L) {
            val savedChat = runCatching { sendSuspend(TdApi.GetChat(savedId)) }.getOrNull()
            val savedCand = savedChat?.let { inspectChannelCandidate(it, inspectHistoryIfPrivate = true) }
            if (savedCand != null && (verifiedChannelId == savedId || savedCand.hasIndex || savedCand.isPopulated)) {
                chosenCandidate = savedCand
            }
        }

        // 2. Smart full dialog scan across Main, Archive, and alias searches before ever creating a channel
        if (chosenCandidate == null) {
            repeat(20) {
                val res = runCatching { sendSuspend(TdApi.LoadChats(TdApi.ChatListMain(), 100)) }
                if (res.isFailure) return@repeat
            }
            repeat(20) {
                val res = runCatching { sendSuspend(TdApi.LoadChats(TdApi.ChatListArchive(), 100)) }
                if (res.isFailure) return@repeat
            }

            val candidateIds = LinkedHashSet<Long>()
            if (savedId != 0L) {
                candidateIds.add(savedId)
            }
            for (query in TelegriveProtocol.KNOWN_CHANNEL_TITLE_ALIASES) {
                runCatching {
                    sendSuspend(TdApi.SearchChats(query, 50)).chatIds.forEach { candidateIds.add(it) }
                }
                runCatching {
                    sendSuspend(TdApi.SearchChatsOnServer(query, 50)).chatIds.forEach { candidateIds.add(it) }
                }
            }
            runCatching {
                sendSuspend(TdApi.GetChats(TdApi.ChatListMain(), 500)).chatIds.forEach { candidateIds.add(it) }
            }
            runCatching {
                sendSuspend(TdApi.GetChats(TdApi.ChatListArchive(), 500)).chatIds.forEach { candidateIds.add(it) }
            }

            val inspectedCandidates = mutableListOf<ChannelDiscoveryCandidate>()
            for (cid in candidateIds) {
                val chat = runCatching { sendSuspend(TdApi.GetChat(cid)) }.getOrNull() ?: continue
                val candidate = inspectChannelCandidate(chat, inspectHistoryIfPrivate = true) ?: continue
                if (candidate.titleMatches || candidate.hasIndex || candidate.hasDriveRoot || candidate.hasVfsProtocol) {
                    inspectedCandidates.add(candidate)
                }
            }

            chosenCandidate = inspectedCandidates.sortedWith(
                compareByDescending<ChannelDiscoveryCandidate> { it.hasValidNonEmptyIndex }
                    .thenByDescending { it.isPopulated }
                    .thenByDescending { it.hasIndex }
                    .thenByDescending { it.messageCount }
                    .thenByDescending { it.mediaCount }
                    .thenByDescending { it.indexItemsCount }
                    .thenByDescending { it.hasDriveRoot }
                    .thenByDescending { it.hasVfsProtocol }
                    .thenBy { it.creationDateSec } // smaller = older creation date
                    .thenByDescending { it.isPrivate }
                    .thenByDescending { it.isCreator }
                    .thenByDescending { it.titlePriority }
            ).firstOrNull()

            if (inspectedCandidates.size > 1) {
                val summary = inspectedCandidates.joinToString(" | ") { c ->
                    "${c.chat.title}(id=${c.chat.id}, idx=${c.hasIndex}, msgs=${c.messageCount}, date=${c.creationDateSec})"
                }
                logStore?.add("TDLIB", "Bulut kanal adayları tarandı: $summary")
            }
        }

        // 3. Create new private "TG TV+" channel ONLY if zero matching channels exist in the account
        var createdNewChannel = false
        val channelChat: TdApi.Chat = if (chosenCandidate == null) {
            createdNewChannel = true
            logStore?.add("TDLIB", "Mevcut TG+TV / TG TV+ kanalı bulunamadı, yeni özel kanal oluşturuluyor...")
            val created = sendSuspend(
                TdApi.CreateNewSupergroupChat(
                    TelegriveProtocol.CHANNEL_TITLE,
                    false,
                    true,
                    "TG TV+ Cloud Storage VFS",
                    null,
                    0,
                    false
                )
            )
            logStore?.add("TDLIB", "Yeni özel '${created.title}' kanalı oluşturuldu (ID: ${created.id})")
            created
        } else {
            val picked = chosenCandidate.chat
            logStore?.add(
                "TDLIB",
                "Mevcut '${picked.title}' kanalı seçildi (ID: ${picked.id}, tgindex2=${chosenCandidate.hasIndex}, mesaj=${chosenCandidate.messageCount})"
            )
            picked
        }

        val chatId = channelChat.id
        val actualChannelTitle = channelChat.title.ifBlank { TelegriveProtocol.CHANNEL_TITLE }

        // 4. Only move newly created channels to Archive; never alter an existing channel's title or placement unnecessarily
        if (createdNewChannel) {
            runCatching {
                sendSuspend(TdApi.AddChatToList(chatId, TdApi.ChatListArchive()))
            }
        }

        // 5. Find or initialize tgdrive2 root metadata message while preserving any existing tgindex2 message ID
        var rootMsg: TdApi.Message? = chosenCandidate?.rootMessage
            ?: runCatching { sendSuspend(TdApi.GetChatPinnedMessage(chatId)) }
                .getOrNull()
                ?.takeIf { msg ->
                    extractFormattedText(msg)?.let { TelegriveProtocol.parseRecord(it) is TelegriveRecord.DriveRoot } == true
                }

        if (rootMsg == null) {
            val history = fetchRecentMessagesWithWarmup(chatId, limit = 50)
            rootMsg = history.firstOrNull { msg ->
                extractFormattedText(msg)?.let { TelegriveProtocol.parseRecord(it) is TelegriveRecord.DriveRoot } == true
            }
        }

        val detectedIndexMsgId = chosenCandidate?.indexMessage?.id ?: 0L
        var driveUuid = UUID.randomUUID().toString()
        var indexMsgId = detectedIndexMsgId

        if (rootMsg == null) {
            val now = System.currentTimeMillis()
            val formatted = TelegriveProtocol.buildDriveRootFormattedText(
                driveUuid = driveUuid,
                indexMessageId = detectedIndexMsgId,
                addedMs = now
            )
            rootMsg = sendTextMessageAndWait(chatId, formatted)
            runCatching {
                sendSuspend(TdApi.PinChatMessage(chatId, rootMsg.id, true, false))
            }
            logStore?.add("TDLIB", "tgdrive2 kök mesajı oluşturuldu (msgId=${rootMsg.id}, index=$detectedIndexMsgId)")
        } else {
            val parsed = TelegriveProtocol.parseRecord(extractFormattedText(rootMsg)) as? TelegriveRecord.DriveRoot
            if (parsed != null) {
                driveUuid = parsed.id.ifBlank { driveUuid }
                indexMsgId = if (parsed.indexMessageId > 0L) parsed.indexMessageId else detectedIndexMsgId
            }
            runCatching {
                sendSuspend(TdApi.PinChatMessage(chatId, rootMsg.id, true, false))
            }
        }

        verifiedChannelId = chatId

        settingsStore?.setTelegramChannelInfo(
            channelId = chatId,
            rootMessageId = rootMsg.id,
            indexMessageId = indexMsgId,
            channelTitle = actualChannelTitle
        )

        TelegriveChannelInfo(
            channelId = chatId,
            rootMessageId = rootMsg.id,
            driveUuid = driveUuid,
            indexMessageId = indexMsgId,
            channelTitle = actualChannelTitle
        )
    }

    private suspend fun inspectChannelCandidate(
        chat: TdApi.Chat,
        inspectHistoryIfPrivate: Boolean
    ): ChannelDiscoveryCandidate? {
        val type = chat.type as? TdApi.ChatTypeSupergroup ?: return null
        if (!type.isChannel) return null

        val supergroup = runCatching { sendSuspend(TdApi.GetSupergroup(type.supergroupId)) }.getOrNull()
        val status = supergroup?.status
        val isCreator = status is TdApi.ChatMemberStatusCreator
        val isAdmin = status is TdApi.ChatMemberStatusAdministrator
        if (supergroup != null && !isCreator && !isAdmin) {
            return null
        }

        val isPrivate = supergroup?.usernames?.activeUsernames?.isEmpty() != false
        val titleMatches = TelegriveProtocol.matchesStorageChannelTitle(chat.title)
        val lastMsgHasSig = messageHasStorageSignature(chat.lastMessage)

        // Avoid expensive history scans on unrelated public/broadcast channels
        if (!titleMatches && !lastMsgHasSig && (!inspectHistoryIfPrivate || !isPrivate)) {
            return null
        }

        val pinnedMsg = runCatching { sendSuspend(TdApi.GetChatPinnedMessage(chat.id)) }.getOrNull()
        val recentMsgs = fetchRecentMessagesWithWarmup(chat.id, limit = 50)
        val searchIndexMsgs = buildList {
            if (titleMatches || lastMsgHasSig || messageHasStorageSignature(pinnedMsg) || isPrivate) {
                runCatching {
                    sendSuspend(TdApi.SearchChatMessages(chat.id, null, "tgindex2", null, 0L, 0, 10, null))
                        .messages.orEmpty()
                        .forEach { add(it) }
                }
                runCatching {
                    sendSuspend(TdApi.SearchChatMessages(chat.id, null, "TG TV+ Index", null, 0L, 0, 10, null))
                        .messages.orEmpty()
                        .forEach { add(it) }
                }
            }
        }

        val inspectedMsgs = (listOfNotNull(chat.lastMessage, pinnedMsg) + recentMsgs + searchIndexMsgs)
            .distinctBy { it.id }

        val driveRootMsg = inspectedMsgs.firstOrNull { msg ->
            TelegriveProtocol.parseRecord(extractFormattedText(msg)) is TelegriveRecord.DriveRoot
        }
        val driveRootRecord = driveRootMsg?.let {
            TelegriveProtocol.parseRecord(extractFormattedText(it)) as? TelegriveRecord.DriveRoot
        }

        val indexMsg = inspectedMsgs
            .filter { isIndexBackupMessage(it) }
            .maxByOrNull { it.id }

        val indexRecord = indexMsg?.let {
            TelegriveProtocol.parseRecord(extractFormattedText(it)) as? TelegriveRecord.IndexBackup
        }
        val indexItemsCount = indexRecord?.itemsCount ?: -1
        val hasIndex = indexMsg != null || (driveRootRecord?.indexMessageId ?: 0L) > 0L
        val hasFileOrFolderRecord = inspectedMsgs.any { msg ->
            when (TelegriveProtocol.parseRecord(extractFormattedText(msg))) {
                is TelegriveRecord.FilePart1,
                is TelegriveRecord.FilePartN,
                is TelegriveRecord.Folder -> true
                else -> false
            }
        }
        val hasVfsProtocol = inspectedMsgs.any { messageHasStorageSignature(it) }
        val mediaCount = inspectedMsgs.count { msg ->
            val docName = (msg.content as? TdApi.MessageDocument)?.document?.fileName
            !docName.equals(TelegriveProtocol.INDEX_FILE_NAME, ignoreCase = true) && extractMediaFile(msg) != null
        }
        val serverMsgCount = runCatching {
            sendSuspend(TdApi.GetChatMessageCount(chat.id, null, null, false)).count
        }.getOrDefault(inspectedMsgs.size).coerceAtLeast(inspectedMsgs.size)

        val isPopulated = mediaCount > 0 ||
            indexItemsCount > 0 ||
            hasFileOrFolderRecord ||
            inspectedMsgs.any { it.id != driveRootMsg?.id && it.id != indexMsg?.id }
        val hasValidNonEmptyIndex = hasIndex && (indexItemsCount > 0 || mediaCount > 0 || hasFileOrFolderRecord)

        val creationDateSec = supergroup?.date?.takeIf { it > 0 }
            ?: inspectedMsgs.mapNotNull { it.date.takeIf { d -> d > 0 } }.minOrNull()
            ?: Int.MAX_VALUE

        return ChannelDiscoveryCandidate(
            chat = chat,
            supergroup = supergroup,
            isCreator = isCreator,
            isPrivate = isPrivate,
            titleMatches = titleMatches,
            titlePriority = TelegriveProtocol.channelTitlePriority(chat.title),
            hasIndex = hasIndex,
            hasValidNonEmptyIndex = hasValidNonEmptyIndex,
            hasDriveRoot = driveRootMsg != null,
            hasVfsProtocol = hasVfsProtocol,
            isPopulated = isPopulated,
            indexItemsCount = indexItemsCount.coerceAtLeast(0),
            messageCount = serverMsgCount,
            mediaCount = mediaCount,
            creationDateSec = creationDateSec,
            rootMessage = driveRootMsg,
            indexMessage = indexMsg
        )
    }

    private suspend fun fetchRecentMessagesWithWarmup(chatId: Long, limit: Int): List<TdApi.Message> {
        val first = runCatching {
            sendSuspend(TdApi.GetChatHistory(chatId, 0L, 0, limit, false)).messages.orEmpty().toList()
        }.getOrDefault(emptyList())
        if (first.size > 1) return first
        delay(150L)
        val second = runCatching {
            sendSuspend(TdApi.GetChatHistory(chatId, 0L, 0, limit, false)).messages.orEmpty().toList()
        }.getOrDefault(emptyList())
        return if (second.size >= first.size) second else first
    }

    private fun isIndexBackupMessage(msg: TdApi.Message?): Boolean {
        if (msg == null) return false
        val docName = (msg.content as? TdApi.MessageDocument)?.document?.fileName
        if (docName.equals(TelegriveProtocol.INDEX_FILE_NAME, ignoreCase = true)) return true
        val formatted = extractFormattedText(msg)
        if (TelegriveProtocol.parseRecord(formatted) is TelegriveRecord.IndexBackup) return true
        return TelegriveProtocol.containsIndexSignature(formatted?.text, docName)
    }

    private fun messageHasStorageSignature(msg: TdApi.Message?): Boolean {
        if (msg == null) return false
        val docName = (msg.content as? TdApi.MessageDocument)?.document?.fileName
        val formatted = extractFormattedText(msg)
        return TelegriveProtocol.containsStorageSignature(formatted?.text, docName)
    }

    fun extractFormattedText(msg: TdApi.Message?): TdApi.FormattedText? {
        if (msg == null) return null
        return when (val c = msg.content) {
            is TdApi.MessageText -> c.text
            is TdApi.MessageDocument -> c.caption
            is TdApi.MessageVideo -> c.caption
            is TdApi.MessageAudio -> c.caption
            is TdApi.MessageAnimation -> c.caption
            is TdApi.MessagePhoto -> c.caption
            is TdApi.MessageVoiceNote -> c.caption
            else -> null
        }
    }

    fun extractMediaFile(msg: TdApi.Message?): TdApi.File? {
        if (msg == null) return null
        return when (val c = msg.content) {
            is TdApi.MessageDocument -> c.document?.document
            is TdApi.MessageVideo -> c.video?.video
            is TdApi.MessageAudio -> c.audio?.audio
            is TdApi.MessageAnimation -> c.animation?.animation
            is TdApi.MessageVoiceNote -> c.voiceNote?.voice
            is TdApi.MessageVideoNote -> c.videoNote?.video
            is TdApi.MessagePhoto -> c.photo?.sizes
                ?.maxByOrNull { size ->
                    size.photo?.size?.takeIf { it > 0L } ?: (size.width.toLong() * size.height.toLong())
                }
                ?.photo
            else -> null
        }
    }

    fun extractMediaDurationMs(msg: TdApi.Message?): Long {
        if (msg == null) return 0L
        val seconds = when (val c = msg.content) {
            is TdApi.MessageVideo -> c.video?.duration ?: 0
            is TdApi.MessageAudio -> c.audio?.duration ?: 0
            is TdApi.MessageAnimation -> c.animation?.duration ?: 0
            is TdApi.MessageVoiceNote -> c.voiceNote?.duration ?: 0
            is TdApi.MessageVideoNote -> c.videoNote?.duration ?: 0
            else -> 0
        }
        return if (seconds > 0) seconds.toLong() * 1000L else 0L
    }

    suspend fun getMessageMediaDurationMs(chatId: Long, messageId: Long): Long {
        if (chatId == 0L || messageId == 0L) return 0L
        val msg = runCatching { sendSuspend(TdApi.GetMessage(chatId, messageId)) }.getOrNull() ?: return 0L
        return extractMediaDurationMs(msg)
    }

    // --- Messaging, File Upload & Caption/Text Edits ---

    suspend fun sendTextMessageAndWait(
        chatId: Long,
        formattedText: TdApi.FormattedText
    ): TdApi.Message {
        val options = TdApi.MessageSendOptions().apply {
            disableNotification = true
            fromBackground = true
        }
        val content = TdApi.InputMessageText(formattedText, null, true)
        val tempMsg = sendSuspend(TdApi.SendMessage(chatId, null, null, options, null, content))
        return awaitMessageSendCompletion(tempMsg)
    }

    suspend fun sendDocumentAndWaitUpload(
        chatId: Long,
        localFilePath: String,
        caption: TdApi.FormattedText,
        onUploadProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        abortCheck: () -> Boolean = { false }
    ): TdApi.Message = coroutineScope {
        val options = TdApi.MessageSendOptions().apply {
            disableNotification = true
            fromBackground = true
        }
        val docInput = TdApi.InputMessageDocument(
            TdApi.InputFileLocal(localFilePath),
            null,
            true,
            caption
        )
        val tempMsg = sendSuspend(TdApi.SendMessage(chatId, null, null, options, null, docInput))
        val tempId = tempMsg.id
        val docFile = (tempMsg.content as? TdApi.MessageDocument)?.document?.document
        val uploadFileId = docFile?.id ?: 0
        val fileLen = File(localFilePath).length().coerceAtLeast(1L)

        val deferred = CompletableDeferred<TdApi.Message>()
        pendingMessageSends[tempId] = deferred
        val early = earlySendCompletions.remove(tempId)
        if (early != null) {
            pendingMessageSends.remove(tempId)
            return@coroutineScope early.getOrThrow()
        }
        if (tempMsg.sendingState == null) {
            pendingMessageSends.remove(tempId)
            val finalDoc = (tempMsg.content as? TdApi.MessageDocument)?.document?.document
            if (finalDoc != null) {
                latestFiles[finalDoc.id] = finalDoc
            }
            onUploadProgress(fileLen, fileLen)
            return@coroutineScope tempMsg
        }

        val progressJob = launch {
            if (uploadFileId > 0) {
                fileUpdates.collect { f ->
                    if (f.id == uploadFileId) {
                        val expected = f.expectedSize.takeIf { it > 0L } ?: f.size.takeIf { it > 0L } ?: fileLen
                        val uploaded = f.remote?.uploadedSize ?: 0L
                        onUploadProgress(uploaded.coerceAtMost(expected), expected)
                    }
                }
            }
        }

        val pollProgressJob = launch {
            if (uploadFileId > 0) {
                while (!deferred.isCompleted) {
                    delay(650L)
                    if (deferred.isCompleted) break
                    val polled = runCatching { sendSuspend(TdApi.GetFile(uploadFileId)) }.getOrNull()
                    if (polled != null) {
                        latestFiles[polled.id] = polled
                        val expected = polled.expectedSize.takeIf { it > 0L }
                            ?: polled.size.takeIf { it > 0L }
                            ?: fileLen
                        val uploaded = polled.remote?.uploadedSize ?: 0L
                        onUploadProgress(uploaded.coerceAtMost(expected), expected)
                    }
                }
            }
        }

        val abortWatcher = launch {
            while (!deferred.isCompleted) {
                if (abortCheck()) {
                    pendingMessageSends.remove(tempId)
                    runCatching { sendSuspend(TdApi.DeleteMessages(chatId, longArrayOf(tempId), true)) }
                    deferred.cancel(CancellationException("Yükleme kullanıcı tarafından durduruldu"))
                    break
                }
                delay(200L)
            }
        }

        try {
            val sent = deferred.await()
            val finalDoc = (sent.content as? TdApi.MessageDocument)?.document?.document
            if (finalDoc != null) {
                latestFiles[finalDoc.id] = finalDoc
            }
            onUploadProgress(fileLen, fileLen)
            sent
        } finally {
            pendingMessageSends.remove(tempId)
            progressJob.cancel()
            pollProgressJob.cancel()
            abortWatcher.cancel()
        }
    }

    private suspend fun awaitMessageSendCompletion(tempMsg: TdApi.Message): TdApi.Message {
        val tempId = tempMsg.id
        val early = earlySendCompletions.remove(tempId)
        if (early != null) return early.getOrThrow()
        if (tempMsg.sendingState == null) return tempMsg

        val deferred = CompletableDeferred<TdApi.Message>()
        pendingMessageSends[tempId] = deferred
        return try {
            withTimeout(30_000L) { deferred.await() }
        } finally {
            pendingMessageSends.remove(tempId)
        }
    }

    suspend fun editMessageCaption(
        chatId: Long,
        messageId: Long,
        caption: TdApi.FormattedText
    ): TdApi.Message {
        return sendSuspend(TdApi.EditMessageCaption(chatId, messageId, null, caption, false))
    }

    suspend fun editMessageText(
        chatId: Long,
        messageId: Long,
        formattedText: TdApi.FormattedText
    ): TdApi.Message {
        val content = TdApi.InputMessageText(formattedText, null, true)
        return sendSuspend(TdApi.EditMessageText(chatId, messageId, null, content))
    }

    suspend fun deleteMessages(chatId: Long, messageIds: List<Long>) {
        val valid = messageIds.filter { it != 0L }.distinct().toLongArray()
        if (valid.isEmpty()) return
        // TDLib supports up to 100 message IDs per DeleteMessages call
        valid.toList().chunked(100).forEach { batch ->
            sendSuspend(TdApi.DeleteMessages(chatId, batch.toLongArray(), true))
        }
    }

    suspend fun getMessage(chatId: Long, messageId: Long): TdApi.Message {
        return sendSuspend(TdApi.GetMessage(chatId, messageId))
    }

    suspend fun openChat(chatId: Long) {
        if (chatId == 0L) return
        runCatching { sendSuspend(TdApi.OpenChat(chatId)) }
    }

    suspend fun closeChat(chatId: Long) {
        if (chatId == 0L) return
        runCatching { sendSuspend(TdApi.CloseChat(chatId)) }
    }

    suspend fun getChat(chatId: Long): TdApi.Chat? {
        if (chatId == 0L) return null
        return runCatching { sendSuspend(TdApi.GetChat(chatId)) }.getOrNull()
    }

    suspend fun getChatHistoryBatch(
        chatId: Long,
        fromMessageId: Long = 0L,
        limit: Int = 100
    ): List<TdApi.Message> {
        val res = sendSuspend(TdApi.GetChatHistory(chatId, fromMessageId, 0, limit, false))
        return res.messages?.toList().orEmpty()
    }

    // --- File Resolution & Partial / Full Downloads ---

    suspend fun resolveDocumentFile(
        chatId: Long,
        tdMessageId: Long,
        remoteFileId: String,
        cachedTdFileId: Int
    ): TdApi.File {
        if (cachedTdFileId > 0) {
            val cached = runCatching { sendSuspend(TdApi.GetFile(cachedTdFileId)) }.getOrNull()
            if (cached != null) {
                latestFiles[cached.id] = cached
                return cached
            }
        }
        if (chatId != 0L && tdMessageId != 0L) {
            val msg = runCatching { sendSuspend(TdApi.GetMessage(chatId, tdMessageId)) }.getOrNull()
            val mediaFile = extractMediaFile(msg)
            if (mediaFile != null) {
                latestFiles[mediaFile.id] = mediaFile
                return mediaFile
            }
        }
        if (remoteFileId.isNotBlank()) {
            val fileTypes = listOf(
                TdApi.FileTypeDocument(),
                TdApi.FileTypeVideo(),
                TdApi.FileTypeAudio(),
                TdApi.FileTypeAnimation(),
                TdApi.FileTypeVoiceNote(),
                TdApi.FileTypePhoto()
            )
            for (ft in fileTypes) {
                val remote = runCatching { sendSuspend(TdApi.GetRemoteFile(remoteFileId, ft)) }.getOrNull()
                if (remote != null) {
                    latestFiles[remote.id] = remote
                    return remote
                }
            }
        }
        throw IllegalStateException("TDLib dosya kimliği çözümlenemedi (msgId=$tdMessageId)")
    }

    suspend fun downloadWholeFile(
        fileId: Int,
        priority: Int = 16,
        onProgress: (downloadedBytes: Long, expectedBytes: Long) -> Unit = { _, _ -> },
        abortCheck: () -> Boolean = { false }
    ): TdApi.File = coroutineScope {
        val current = sendSuspend(TdApi.GetFile(fileId))
        latestFiles[fileId] = current
        if (isWholeFileReady(current)) {
            val total = current.size.takeIf { it > 0L } ?: current.expectedSize
            onProgress(total, total)
            return@coroutineScope current
        }

        val triggered = sendSuspend(TdApi.DownloadFile(fileId, priority, 0L, 0L, false))
        latestFiles[fileId] = triggered
        if (isWholeFileReady(triggered)) {
            val total = triggered.size.takeIf { it > 0L } ?: triggered.expectedSize
            onProgress(total, total)
            return@coroutineScope triggered
        }

        val done = CompletableDeferred<TdApi.File>()
        val collector = launch {
            fileUpdates.collect { f ->
                if (f.id == fileId) {
                    val expected = f.expectedSize.takeIf { it > 0L } ?: f.size
                    val downloaded = f.local?.downloadedSize ?: 0L
                    onProgress(downloaded, expected)
                    if (isWholeFileReady(f)) {
                        done.complete(f)
                    }
                }
            }
        }

        val poller = launch {
            while (!done.isCompleted) {
                if (abortCheck()) {
                    runCatching { sendSuspend(TdApi.CancelDownloadFile(fileId, false)) }
                    done.cancel(CancellationException("İndirme durduruldu"))
                    break
                }
                delay(750L)
                val polled = runCatching { sendSuspend(TdApi.GetFile(fileId)) }.getOrNull()
                if (polled != null) {
                    latestFiles[fileId] = polled
                    val expected = polled.expectedSize.takeIf { it > 0L } ?: polled.size
                    val downloaded = polled.local?.downloadedSize ?: 0L
                    onProgress(downloaded, expected)
                    if (isWholeFileReady(polled)) {
                        done.complete(polled)
                        break
                    }
                }
            }
        }

        try {
            done.await()
        } finally {
            collector.cancel()
            poller.cancel()
        }
    }

    fun acquireStreamReader(fileId: Int) {
        if (fileId <= 0) return
        activeStreamReaders.computeIfAbsent(fileId) { AtomicInteger(0) }.incrementAndGet()
    }

    fun releaseStreamReader(fileId: Int) {
        if (fileId <= 0) return
        val remaining = activeStreamReaders[fileId]?.decrementAndGet() ?: 0
        if (remaining <= 0) {
            activeStreamReaders.remove(fileId)
            val cached = latestFiles[fileId]
            if (cached?.local?.isDownloadingCompleted != true) {
                cancelDownloadNonBlocking(fileId)
            }
        }
    }

    /**
     * Ensures at least [minBytes] starting at [offset] (capped by [windowLimit]) are locally available
     * in [TdApi.LocalFile.path] for random-access HTTP Range streaming.
     */
    suspend fun ensureSliceAvailable(
        fileId: Int,
        offset: Long,
        minBytes: Long,
        windowLimit: Long,
        priority: Int = 32,
        timeoutMs: Long = 40_000L,
        abortCheck: () -> Boolean = { false }
    ): TdApi.File = coroutineScope {
        val current = latestFiles[fileId] ?: sendSuspend(TdApi.GetFile(fileId)).also { latestFiles[fileId] = it }
        val totalKnown = current.size.takeIf { it > 0L } ?: current.expectedSize
        val effectiveMin = if (totalKnown > 0L) {
            minBytes.coerceAtMost((totalKnown - offset).coerceAtLeast(1L)).coerceAtLeast(1L)
        } else {
            minBytes.coerceAtLeast(1L)
        }
        val effectiveWindow = if (totalKnown > 0L) {
            windowLimit.coerceAtMost((totalKnown - offset).coerceAtLeast(effectiveMin)).coerceAtLeast(effectiveMin)
        } else {
            windowLimit.coerceAtLeast(effectiveMin)
        }

        if (isSliceAvailable(current, offset, effectiveMin)) {
            return@coroutineScope current
        }

        val mutex = sliceRequestMutexes.computeIfAbsent(fileId) { Mutex() }
        val triggered = mutex.withLock {
            val fresh = runCatching { sendSuspend(TdApi.GetFile(fileId)) }.getOrNull()
                ?.also { latestFiles[fileId] = it }
                ?: current
            if (isSliceAvailable(fresh, offset, effectiveMin)) {
                fresh
            } else {
                sendSuspend(TdApi.DownloadFile(fileId, priority, offset, effectiveWindow, false))
                    .also { latestFiles[fileId] = it }
            }
        }
        if (isSliceAvailable(triggered, offset, effectiveMin)) {
            return@coroutineScope triggered
        }

        val ready = CompletableDeferred<TdApi.File>()
        val collector = launch {
            fileUpdates.collect { f ->
                if (f.id == fileId && isSliceAvailable(f, offset, effectiveMin)) {
                    ready.complete(f)
                }
            }
        }
        val poller = launch {
            var lastPrefix = triggered.local?.downloadedPrefixSize ?: 0L
            var lastDlOffset = triggered.local?.downloadOffset ?: -1L
            var stagnantMs = 0L
            while (!ready.isCompleted) {
                if (abortCheck()) {
                    ready.cancel(CancellationException("Akış istemcisi bağlantıyı kapattı"))
                    break
                }
                delay(350L)
                val polled = runCatching { sendSuspend(TdApi.GetFile(fileId)) }.getOrNull()
                if (polled != null) {
                    latestFiles[fileId] = polled
                    if (isSliceAvailable(polled, offset, effectiveMin)) {
                        ready.complete(polled)
                        break
                    }
                    val curLocal = polled.local
                    val curPrefix = curLocal?.downloadedPrefixSize ?: 0L
                    val curDlOffset = curLocal?.downloadOffset ?: -1L
                    val madeProgress = curPrefix > lastPrefix && curDlOffset == lastDlOffset
                    if (madeProgress) {
                        lastPrefix = curPrefix
                        lastDlOffset = curDlOffset
                        stagnantMs = 0L
                    } else {
                        stagnantMs += 350L
                    }
                    // Recover cleanly if TDLib stopped downloading or another seek shifted downloadOffset
                    val needsRetrigger = curLocal?.isDownloadingActive == false ||
                        (curDlOffset != offset && stagnantMs >= 1_400L) ||
                        stagnantMs >= 3_500L
                    if (needsRetrigger && !abortCheck()) {
                        stagnantMs = 0L
                        runCatching {
                            mutex.withLock {
                                val latestNow = latestFiles[fileId]
                                if (latestNow != null && isSliceAvailable(latestNow, offset, effectiveMin)) {
                                    ready.complete(latestNow)
                                } else {
                                    val re = sendSuspend(TdApi.DownloadFile(fileId, priority, offset, effectiveWindow, false))
                                    latestFiles[fileId] = re
                                    lastPrefix = re.local?.downloadedPrefixSize ?: 0L
                                    lastDlOffset = re.local?.downloadOffset ?: -1L
                                    if (isSliceAvailable(re, offset, effectiveMin)) {
                                        ready.complete(re)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        try {
            withTimeoutOrNull(timeoutMs) { ready.await() }
                ?: throw TdLibException(504, "TDLib parça akışı zaman aşımına uğradı (offset=$offset)")
        } finally {
            collector.cancel()
            poller.cancel()
        }
    }

    suspend fun ensureSliceAvailableWithRetry(
        fileId: Int,
        offset: Long,
        minBytes: Long,
        windowLimit: Long,
        priority: Int = 32,
        totalTimeoutMs: Long = 40_000L,
        maxAttempts: Int = 3,
        abortCheck: () -> Boolean = { false }
    ): TdApi.File {
        val attempts = maxAttempts.coerceAtLeast(1)
        val deadlineMs = System.currentTimeMillis() + totalTimeoutMs.coerceAtLeast(5_000L)
        var lastError: Throwable? = null
        for (attempt in 1..attempts) {
            if (abortCheck()) throw CancellationException("Akış istemcisi bağlantıyı kapattı")
            val remainingBudget = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
            val attemptTimeout = if (attempt == attempts) {
                remainingBudget
            } else {
                minOf(remainingBudget, maxOf(totalTimeoutMs / attempts, 13_500L))
            }
            try {
                return ensureSliceAvailable(
                    fileId = fileId,
                    offset = offset,
                    minBytes = minBytes,
                    windowLimit = windowLimit,
                    priority = priority,
                    timeoutMs = attemptTimeout,
                    abortCheck = abortCheck
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = t
                if (attempt >= attempts || System.currentTimeMillis() >= deadlineMs - 1_000L) {
                    throw t
                }
                delay(minOf(400L * attempt, 1_200L))
                runCatching { sendSuspend(TdApi.GetFile(fileId)) }.getOrNull()?.let { latestFiles[fileId] = it }
            }
        }
        throw lastError ?: TdLibException(504, "TDLib parça akışı zaman aşımına uğradı (offset=$offset)")
    }

    suspend fun prefetchChunkSlice(
        fileId: Int,
        offset: Long,
        bytes: Long,
        priority: Int = 16,
        timeoutMs: Long = 25_000L
    ): TdApi.File? {
        if (fileId <= 0 || bytes <= 0L || !isReady()) return null
        return runCatching {
            ensureSliceAvailable(
                fileId = fileId,
                offset = offset.coerceAtLeast(0L),
                minBytes = bytes,
                windowLimit = bytes,
                priority = priority,
                timeoutMs = timeoutMs
            )
        }.getOrNull()
    }

    fun cancelDownloadNonBlocking(fileId: Int) {
        if (fileId <= 0) return
        client?.send(TdApi.CancelDownloadFile(fileId, false)) { }
    }

    suspend fun deleteLocalFileCache(fileId: Int) {
        if (fileId <= 0) return
        runCatching { sendSuspend(TdApi.DeleteFile(fileId)) }
        latestFiles.remove(fileId)
    }

    private fun isWholeFileReady(file: TdApi.File): Boolean {
        val local = file.local ?: return false
        return local.isDownloadingCompleted && local.path.isNotBlank() && File(local.path).exists()
    }

    fun isSliceAvailable(file: TdApi.File, offset: Long, minBytes: Long): Boolean {
        val local = file.local ?: return false
        if (local.path.isBlank()) return false
        val diskFile = File(local.path)
        if (!diskFile.exists()) return false
        if (local.isDownloadingCompleted) return diskFile.length() > offset || file.size == 0L

        val totalKnown = file.size.takeIf { it > 0L } ?: file.expectedSize
        val targetEnd = if (totalKnown > 0L) minOf(offset + minBytes, totalKnown) else (offset + minBytes)
        val availStart = local.downloadOffset
        val availEnd = local.downloadOffset + local.downloadedPrefixSize
        return availStart <= offset && availEnd >= targetEnd && diskFile.length() > offset
    }

    // --- Authentication Flow ---

    private fun buildTdlibParameters(apiId: Int, apiHash: String): TdApi.SetTdlibParameters {
        val ctx = appContext ?: error("TdLibManager başlatılmadı")
        val dbDir = File(ctx.filesDir, "tdlib").apply { mkdirs() }.absolutePath
        val filesDir = File(ctx.cacheDir, "tdlib_files").apply { mkdirs() }.absolutePath

        return TdApi.SetTdlibParameters().apply {
            useTestDc = false
            databaseDirectory = dbDir
            filesDirectory = filesDir
            databaseEncryptionKey = ByteArray(0)
            useFileDatabase = true
            useChatInfoDatabase = true
            useMessageDatabase = true
            useSecretChats = false
            this.apiId = apiId
            this.apiHash = apiHash
            systemLanguageCode = "tr"
            deviceModel = Build.MODEL ?: "Android"
            systemVersion = Build.VERSION.RELEASE ?: "14"
            applicationVersion = "2.3.4"
        }
    }

    private suspend fun sendTdlibParametersInternal(apiId: Int, apiHash: String) {
        val params = buildTdlibParameters(apiId, apiHash)
        sendSuspend(params)
        configuredApiId = apiId
        configuredApiHash = apiHash
    }

    suspend fun submitPhoneLogin(
        apiId: Int,
        apiHash: String,
        phoneNumber: String
    ): Result<TdApi.AuthorizationState?> = authMutex.withLock {
        _isBusy.value = true
        _lastError.value = null
        autoApplySavedParams.set(false)
        try {
            val cleanHash = apiHash.trim()
            val cleanPhone = phoneNumber.trim().replace(" ", "").replace("-", "")
            settingsStore?.setTelegramCredentials(apiId, cleanHash, cleanPhone)

            ensureClient()
            withTimeoutOrNull(12_000L) {
                _authorizationState.first { it != null }
            }

            val currentAuth = _authorizationState.value
            if (currentAuth is TdApi.AuthorizationStateWaitPhoneNumber &&
                configuredApiId != 0 &&
                (configuredApiId != apiId || configuredApiHash != cleanHash)
            ) {
                pendingRecreateClient.set(true)
                runCatching { sendSuspend(TdApi.Close()) }
                withTimeoutOrNull(12_000L) {
                    _authorizationState.first { it is TdApi.AuthorizationStateWaitTdlibParameters }
                }
            } else if (currentAuth is TdApi.AuthorizationStateClosing) {
                withTimeoutOrNull(12_000L) {
                    _authorizationState.first { it is TdApi.AuthorizationStateClosed || it is TdApi.AuthorizationStateWaitTdlibParameters }
                }
            }

            if (_authorizationState.value is TdApi.AuthorizationStateClosed) {
                ensureClient()
                withTimeoutOrNull(12_000L) {
                    _authorizationState.first { it != null && it !is TdApi.AuthorizationStateClosed }
                }
            }

            if (_authorizationState.value is TdApi.AuthorizationStateWaitTdlibParameters) {
                runCatching {
                    sendTdlibParametersInternal(apiId, cleanHash)
                }.onFailure { err ->
                    // Ignore benign race if TDLib already transitioned out of WaitTdlibParameters
                    if (_authorizationState.value is TdApi.AuthorizationStateWaitTdlibParameters) {
                        throw err
                    }
                }
                withTimeoutOrNull(15_000L) {
                    _authorizationState.first {
                        it !is TdApi.AuthorizationStateWaitTdlibParameters
                    }
                }
            }

            val stateAfterParams = _authorizationState.value
            if (stateAfterParams is TdApi.AuthorizationStateReady ||
                stateAfterParams is TdApi.AuthorizationStateWaitCode ||
                stateAfterParams is TdApi.AuthorizationStateWaitPassword
            ) {
                _lastError.value = null
                return@withLock Result.success(stateAfterParams)
            }

            if (stateAfterParams is TdApi.AuthorizationStateWaitPhoneNumber) {
                sendSuspend(TdApi.SetAuthenticationPhoneNumber(cleanPhone, null))
                withTimeoutOrNull(15_000L) {
                    _authorizationState.first {
                        it !is TdApi.AuthorizationStateWaitPhoneNumber
                    }
                }
            } else if (stateAfterParams == null || stateAfterParams is TdApi.AuthorizationStateWaitTdlibParameters) {
                // Still initializing locally; don't emit premature error banner
                return@withLock Result.success(stateAfterParams)
            }

            _lastError.value = null
            Result.success(_authorizationState.value)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val st = _authorizationState.value
            if (st is TdApi.AuthorizationStateReady || st is TdApi.AuthorizationStateWaitCode) {
                _lastError.value = null
                return@withLock Result.success(st)
            }
            val msg = formatTdError(t)
            _lastError.value = msg
            logStore?.add("TDLIB", "Telefon girişi hatası: $msg")
            Result.failure(t)
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun verifyAuthCode(code: String): Result<TdApi.AuthorizationState?> = authMutex.withLock {
        _isBusy.value = true
        _lastError.value = null
        try {
            val cleanCode = code.trim().filter { it.isDigit() }
            sendSuspend(TdApi.CheckAuthenticationCode(cleanCode))
            withTimeoutOrNull(15_000L) {
                _authorizationState.first {
                    it is TdApi.AuthorizationStateReady || it is TdApi.AuthorizationStateWaitPassword
                }
            }
            _lastError.value = null
            Result.success(_authorizationState.value)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val st = _authorizationState.value
            if (st is TdApi.AuthorizationStateReady || st is TdApi.AuthorizationStateWaitPassword) {
                _lastError.value = null
                return@withLock Result.success(st)
            }
            val msg = formatTdError(t)
            _lastError.value = msg
            logStore?.add("TDLIB", "Kod doğrulama hatası: $msg")
            Result.failure(t)
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun verifyAuthPassword(password: String): Result<TdApi.AuthorizationState?> = authMutex.withLock {
        _isBusy.value = true
        _lastError.value = null
        try {
            sendSuspend(TdApi.CheckAuthenticationPassword(password))
            withTimeoutOrNull(15_000L) {
                _authorizationState.first { it is TdApi.AuthorizationStateReady }
            }
            _lastError.value = null
            Result.success(_authorizationState.value)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (_authorizationState.value is TdApi.AuthorizationStateReady) {
                _lastError.value = null
                return@withLock Result.success(_authorizationState.value)
            }
            val msg = formatTdError(t)
            _lastError.value = msg
            logStore?.add("TDLIB", "2FA şifre hatası: $msg")
            Result.failure(t)
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun cancelPendingAuthStep(): Result<Unit> = authMutex.withLock {
        _isBusy.value = true
        _lastError.value = null
        verifiedChannelId = 0L
        autoApplySavedParams.set(false)
        try {
            settingsStore?.clearTelegramAccountInfo(clearCredentials = false)
            val current = _authorizationState.value
            if (current != null &&
                current !is TdApi.AuthorizationStateWaitTdlibParameters &&
                current !is TdApi.AuthorizationStateClosed
            ) {
                pendingRecreateClient.set(true)
                runCatching { sendSuspend(TdApi.Close()) }
                withTimeoutOrNull(10_000L) {
                    _authorizationState.first { it is TdApi.AuthorizationStateWaitTdlibParameters }
                }
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.success(Unit)
        } finally {
            _isBusy.value = false
        }
    }

    suspend fun logOut(): Result<Unit> = authMutex.withLock {
        _isBusy.value = true
        _lastError.value = null
        verifiedChannelId = 0L
        autoApplySavedParams.set(false)
        try {
            settingsStore?.clearTelegramAccountInfo(clearCredentials = false)
            val current = _authorizationState.value
            if (current != null &&
                current !is TdApi.AuthorizationStateWaitTdlibParameters &&
                current !is TdApi.AuthorizationStateClosed
            ) {
                pendingRecreateClient.set(true)
                runCatching { sendSuspend(TdApi.LogOut()) }
                withTimeoutOrNull(15_000L) {
                    _authorizationState.first { it is TdApi.AuthorizationStateWaitTdlibParameters }
                }
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val msg = formatTdError(t)
            _lastError.value = msg
            logStore?.add("TDLIB", "Çıkış hatası: $msg")
            Result.failure(t)
        } finally {
            _isBusy.value = false
        }
    }

    private fun formatTdError(t: Throwable): String {
        return when (t) {
            is TdLibException -> {
                val raw = t.message
                val friendly = when {
                    raw.contains("PHONE_NUMBER_INVALID", ignoreCase = true) -> "Telefon numarası geçersiz (örn: +905xxxxxxxxx)"
                    raw.contains("API_ID_INVALID", ignoreCase = true) ||
                        raw.contains("API_HASH_INVALID", ignoreCase = true) -> "API ID veya API Hash geçersiz"
                    raw.contains("PHONE_CODE_INVALID", ignoreCase = true) -> "Doğrulama kodu hatalı"
                    raw.contains("PHONE_CODE_EXPIRED", ignoreCase = true) -> "Doğrulama kodunun süresi doldu"
                    raw.contains("PASSWORD_HASH_INVALID", ignoreCase = true) -> "2FA bulut şifresi hatalı"
                    raw.contains("FLOOD_WAIT", ignoreCase = true) -> "Telegram hız sınırı: $raw"
                    else -> raw
                }
                "TDLib [${t.code}]: $friendly"
            }
            else -> t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
        }
    }
}
