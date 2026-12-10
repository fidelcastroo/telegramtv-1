package com.telegramplus.cloud

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.telegramplus.R

object SafeFirebaseProvider {
    private const val TAG = "SafeFirebaseProvider"

    fun isInitialized(context: Context): Boolean {
        return runCatching {
            if (FirebaseApp.getApps(context.applicationContext).isNotEmpty()) {
                true
            } else {
                FirebaseApp.initializeApp(context.applicationContext) != null
            }
        }.getOrElse { err ->
            Log.w(TAG, "FirebaseApp unavailable (google-services.json may be missing): ${err.message}")
            false
        }
    }

    fun getAuth(context: Context): FirebaseAuth? {
        if (!isInitialized(context)) return null
        return runCatching { FirebaseAuth.getInstance() }.getOrElse { err ->
            Log.w(TAG, "FirebaseAuth unavailable: ${err.message}")
            null
        }
    }

    fun getFirestore(context: Context): FirebaseFirestore? {
        if (!isInitialized(context)) return null
        return runCatching {
            val dbId = runCatching { context.getString(R.string.firestore_database_id) }
                .getOrDefault("")
                .trim()
            if (dbId.isNotBlank()) {
                FirebaseFirestore.getInstance(dbId)
            } else {
                FirebaseFirestore.getInstance()
            }
        }.getOrElse { err ->
            Log.w(TAG, "FirebaseFirestore unavailable: ${err.message}")
            null
        }
    }
}
