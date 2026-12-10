package com.telegramplus.cloud

import android.content.Context
import androidx.compose.runtime.Immutable
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

@Immutable
data class WatchPartyRoom(
    val roomCode: String,
    val hostUid: String,
    val hostName: String,
    val mediaId: String,
    val mediaTitle: String,
    val streamUrl: String,
    val isPlaying: Boolean = true,
    val positionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val memberUids: List<String> = emptyList(),
    val isHost: Boolean = false
)

@Immutable
data class WatchPartyMessage(
    val id: String,
    val senderUid: String,
    val senderName: String,
    val text: String,
    val isReaction: Boolean,
    val createdAtMs: Long
)

class WatchPartyManager(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val auth: FirebaseAuth? by lazy { SafeFirebaseProvider.getAuth(context) }
    private val firestore: FirebaseFirestore? by lazy { SafeFirebaseProvider.getFirestore(context) }

    private val _activeRoom = MutableStateFlow<WatchPartyRoom?>(null)
    val activeRoom: StateFlow<WatchPartyRoom?> = _activeRoom.asStateFlow()

    private val _messages = MutableStateFlow<List<WatchPartyMessage>>(emptyList())
    val messages: StateFlow<List<WatchPartyMessage>> = _messages.asStateFlow()

    private val _partyError = MutableStateFlow<String?>(null)
    val partyError: StateFlow<String?> = _partyError.asStateFlow()

    private var roomListener: ListenerRegistration? = null
    private var messagesListener: ListenerRegistration? = null
    private var lastHostSyncAtMs: Long = 0L

    fun clearError() {
        _partyError.value = null
    }

    suspend fun createRoom(
        mediaId: String,
        mediaTitle: String,
        streamUrl: String,
        initialPositionMs: Long = 0L,
        playbackSpeed: Float = 1.0f,
        isPlaying: Boolean = true
    ): Result<WatchPartyRoom> {
        val firebaseAuth = auth
        val db = firestore
        if (firebaseAuth == null || db == null) {
            return Result.failure(IllegalStateException("Bulut bağlantısı bu cihazda yapılandırılmamış."))
        }
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("Birlikte İzle odası açmak için Google ile giriş yapın.")
        )
        leaveRoom()

        val roomCode = generateRoomCode()
        val hostName = (user.displayName?.takeIf { it.isNotBlank() } ?: user.email?.substringBefore('@') ?: "Yönetici")
            .take(64)
        val safeUrl = streamUrl.take(2048)
        val payload = hashMapOf<String, Any>(
            "roomCode" to roomCode,
            "hostUid" to user.uid,
            "hostName" to hostName,
            "mediaId" to mediaId.ifBlank { "media_unknown" }.take(256),
            "mediaTitle" to mediaTitle.ifBlank { "Video" }.take(256),
            "streamUrl" to safeUrl,
            "isPlaying" to isPlaying,
            "positionMs" to initialPositionMs.coerceAtLeast(0L),
            "playbackSpeed" to playbackSpeed.coerceIn(0.25f, 3.0f),
            "memberUids" to listOf(user.uid),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val path = "watch_parties/$roomCode"
        return try {
            db.collection("watch_parties").document(roomCode).set(payload).await()
            val room = WatchPartyRoom(
                roomCode = roomCode,
                hostUid = user.uid,
                hostName = hostName,
                mediaId = payload["mediaId"] as String,
                mediaTitle = payload["mediaTitle"] as String,
                streamUrl = safeUrl,
                isPlaying = isPlaying,
                positionMs = initialPositionMs.coerceAtLeast(0L),
                playbackSpeed = playbackSpeed.coerceIn(0.25f, 3.0f),
                memberUids = listOf(user.uid),
                isHost = true
            )
            _activeRoom.value = room
            _partyError.value = null
            attachListeners(db, roomCode, user.uid)
            Result.success(room)
        } catch (e: Exception) {
            val msg = FirebaseErrorUtils.handleFirestoreError(e, OperationType.CREATE, path)
            _partyError.value = msg
            Result.failure(e)
        }
    }

    suspend fun joinRoom(rawCode: String): Result<WatchPartyRoom> {
        val firebaseAuth = auth
        val db = firestore
        if (firebaseAuth == null || db == null) {
            return Result.failure(IllegalStateException("Bulut bağlantısı bu cihazda yapılandırılmamış."))
        }
        val user = firebaseAuth.currentUser ?: return Result.failure(
            IllegalStateException("Odaya katılmak için Google ile giriş yapın.")
        )
        val code = rawCode.trim().uppercase()
        if (code.length !in 4..24) {
            return Result.failure(IllegalArgumentException("Geçersiz oda kodu."))
        }
        leaveRoom()

        val path = "watch_parties/$code"
        return try {
            val docRef = db.collection("watch_parties").document(code)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("Bu kodla aktif bir oda bulunamadı."))
            }
            val currentMembers = (snap.get("memberUids") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
            if (user.uid !in currentMembers) {
                docRef.update(
                    mapOf(
                        "memberUids" to FieldValue.arrayUnion(user.uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val refreshedSnap = docRef.get().await()
            val room = mapSnapshotToRoom(refreshedSnap, user.uid)
                ?: throw IllegalStateException("Oda verisi okunamadı.")
            _activeRoom.value = room
            _partyError.value = null
            attachListeners(db, code, user.uid)
            Result.success(room)
        } catch (e: Exception) {
            val msg = FirebaseErrorUtils.handleFirestoreError(e, OperationType.UPDATE, path)
            _partyError.value = msg
            Result.failure(e)
        }
    }

    fun syncHostState(isPlaying: Boolean, positionMs: Long, playbackSpeed: Float, force: Boolean = false) {
        val room = _activeRoom.value ?: return
        val db = firestore ?: return
        val uid = auth?.currentUser?.uid ?: return
        if (room.hostUid != uid) return
        val now = System.currentTimeMillis()
        if (!force && now - lastHostSyncAtMs < 1_500L) return
        lastHostSyncAtMs = now

        val clampedSpeed = playbackSpeed.coerceIn(0.25f, 3.0f)
        val safePos = positionMs.coerceAtLeast(0L)
        scope.launch {
            runCatching {
                db.collection("watch_parties")
                    .document(room.roomCode)
                    .update(
                        mapOf(
                            "isPlaying" to isPlaying,
                            "positionMs" to safePos,
                            "playbackSpeed" to clampedSpeed,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    .await()
            }.onFailure { err ->
                FirebaseErrorUtils.handleFirestoreError(err, OperationType.UPDATE, "watch_parties/${room.roomCode}")
            }
        }
    }

    fun sendChatMessage(rawText: String, senderProfileName: String) {
        sendMessageInternal(rawText = rawText, senderProfileName = senderProfileName, isReaction = false)
    }

    fun sendReaction(emoji: String, senderProfileName: String) {
        sendMessageInternal(rawText = emoji, senderProfileName = senderProfileName, isReaction = true)
    }

    private fun sendMessageInternal(rawText: String, senderProfileName: String, isReaction: Boolean) {
        val room = _activeRoom.value ?: return
        val db = firestore ?: return
        val user = auth?.currentUser ?: return
        val clean = rawText.trim().take(240)
        if (clean.isEmpty()) return
        val senderName = senderProfileName.trim().ifBlank { user.displayName ?: "İzleyici" }.take(64)

        val payload = hashMapOf<String, Any>(
            "senderUid" to user.uid,
            "senderName" to senderName,
            "text" to clean,
            "isReaction" to isReaction,
            "createdAt" to FieldValue.serverTimestamp()
        )
        scope.launch {
            runCatching {
                db.collection("watch_parties")
                    .document(room.roomCode)
                    .collection("messages")
                    .add(payload)
                    .await()
            }.onFailure { err ->
                FirebaseErrorUtils.handleFirestoreError(err, OperationType.CREATE, "watch_parties/${room.roomCode}/messages")
            }
        }
    }

    fun leaveRoom() {
        val room = _activeRoom.value
        val db = firestore
        val uid = auth?.currentUser?.uid
        roomListener?.remove()
        roomListener = null
        messagesListener?.remove()
        messagesListener = null
        _activeRoom.value = null
        _messages.value = emptyList()

        if (room != null && uid != null && db != null) {
            scope.launch {
                val docRef = db.collection("watch_parties").document(room.roomCode)
                runCatching {
                    if (room.hostUid == uid) {
                        docRef.delete().await()
                    } else {
                        docRef.update(
                            mapOf(
                                "memberUids" to FieldValue.arrayRemove(uid),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
        }
    }

    private fun attachListeners(db: FirebaseFirestore, roomCode: String, currentUid: String) {
        val docRef = db.collection("watch_parties").document(roomCode)
        roomListener = docRef.addSnapshotListener { snap, err ->
            if (err != null) {
                FirebaseErrorUtils.handleFirestoreError(err, OperationType.GET, "watch_parties/$roomCode")
                return@addSnapshotListener
            }
            if (snap == null || !snap.exists()) {
                _activeRoom.value = null
                _messages.value = emptyList()
                _partyError.value = "Birlikte İzle odası kapatıldı."
                roomListener?.remove()
                messagesListener?.remove()
                return@addSnapshotListener
            }
            val mapped = mapSnapshotToRoom(snap, currentUid)
            if (mapped != null) {
                _activeRoom.value = mapped
            }
        }

        messagesListener = docRef.collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limitToLast(60)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    FirebaseErrorUtils.handleFirestoreError(err, OperationType.LIST, "watch_parties/$roomCode/messages")
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                val msgs = snap.documents.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    WatchPartyMessage(
                        id = doc.id,
                        senderUid = data["senderUid"] as? String ?: return@mapNotNull null,
                        senderName = data["senderName"] as? String ?: "İzleyici",
                        text = data["text"] as? String ?: return@mapNotNull null,
                        isReaction = data["isReaction"] as? Boolean ?: false,
                        createdAtMs = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }
                _messages.value = msgs
            }
    }

    private fun mapSnapshotToRoom(
        snap: com.google.firebase.firestore.DocumentSnapshot,
        currentUid: String
    ): WatchPartyRoom? {
        val data = snap.data ?: return null
        val hostUid = data["hostUid"] as? String ?: return null
        val members = (data["memberUids"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        return WatchPartyRoom(
            roomCode = data["roomCode"] as? String ?: snap.id,
            hostUid = hostUid,
            hostName = data["hostName"] as? String ?: "Yönetici",
            mediaId = data["mediaId"] as? String ?: "",
            mediaTitle = data["mediaTitle"] as? String ?: "Video",
            streamUrl = data["streamUrl"] as? String ?: "",
            isPlaying = data["isPlaying"] as? Boolean ?: true,
            positionMs = (data["positionMs"] as? Number)?.toLong() ?: 0L,
            playbackSpeed = ((data["playbackSpeed"] as? Number)?.toFloat() ?: 1.0f).coerceIn(0.25f, 3.0f),
            memberUids = members,
            isHost = hostUid == currentUid
        )
    }

    private fun generateRoomCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { alphabet[Random.nextInt(alphabet.length)] }.joinToString("")
    }
}
