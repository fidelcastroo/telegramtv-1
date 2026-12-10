package com.telegramplus.cloud

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE
}

data class FirestoreErrorInfo(
    val error: String,
    val operationType: OperationType,
    val path: String?,
    val userId: String?
)

object FirebaseErrorUtils {
    private const val TAG = "TelegramTvFirestore"

    fun handleFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String?
    ): String {
        val uid = SafeFirebaseProvider.getCurrentUidOrNull()
        val info = FirestoreErrorInfo(
            error = error.message ?: "Bilinmeyen Firestore hatası",
            operationType = operationType,
            path = path,
            userId = uid
        )
        Log.e(TAG, "Firestore ${info.operationType} failed at path=${info.path} uid=${info.userId}: ${info.error}", error)

        return if (error is FirebaseFirestoreException &&
            error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        ) {
            "Erişim reddedildi veya Google oturumu doğrulanamadı."
        } else {
            info.error
        }
    }
}
