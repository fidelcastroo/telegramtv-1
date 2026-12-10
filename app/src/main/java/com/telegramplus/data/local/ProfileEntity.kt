package com.telegramplus.data.local

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest

object ProfileConstraints {
    const val MAX_PROFILES = 30
    const val DEFAULT_PROFILE_ID = "profile_default_1"
}

enum class ProfileAvatarTheme(
    val id: Int,
    val label: String,
    val topColor: Color,
    val bottomColor: Color
) {
    BLUE(0, "Mavi", Color(0xFF2E9CFF), Color(0xFF1066D1)),
    CORAL(1, "Mercan", Color(0xFFFF834A), Color(0xFFE64860)),
    GREEN(2, "Yeşil", Color(0xFF6CD984), Color(0xFF2D9A5E)),
    GOLD(3, "Altın", Color(0xFFFFD147), Color(0xFFF59B1A)),
    PURPLE(4, "Mor", Color(0xFFA855F7), Color(0xFF6D28D9)),
    CYAN(5, "Turkuaz", Color(0xFF22D3EE), Color(0xFF0284C7)),
    ROSE(6, "Pembe", Color(0xFFFB7185), Color(0xFFE11D48)),
    INDIGO(7, "İndigo", Color(0xFF818CF8), Color(0xFF4338CA));

    companion object {
        fun fromIndex(idx: Int): ProfileAvatarTheme = entries.getOrElse(idx.coerceIn(0, entries.lastIndex)) { BLUE }
    }
}

enum class ProfileFaceStyle(val id: Int, val label: String) {
    SMILE(0, "Gülümseyen"),
    WINK(1, "Göz Kırpan"),
    CHILL(2, "Sakin"),
    HAPPY(3, "Neşeli"),
    COOL(4, "Havalı"),
    SPARK(5, "Parlak");

    companion object {
        fun fromIndex(idx: Int): ProfileFaceStyle = entries.getOrElse(idx.coerceIn(0, entries.lastIndex)) { SMILE }
    }
}

@Immutable
@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val avatarColorIndex: Int = 0,
    val faceStyleIndex: Int = 0,
    val pinHash: String? = null,
    val isChild: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    val hasPin: Boolean
        get() = !pinHash.isNullOrBlank()

    companion object {
        fun hashPin(rawPin: String): String {
            val clean = rawPin.trim()
            val bytes = MessageDigest.getInstance("SHA-256").digest("tvp_pin:$clean".toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun verifyPin(rawPin: String, expectedHash: String?): Boolean {
            if (expectedHash.isNullOrBlank()) return true
            return hashPin(rawPin) == expectedHash
        }
    }
}

@Dao
interface ProfileDao {

    @Query("SELECT * FROM profiles ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAllProfiles(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAllProfiles(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id LIMIT 1")
    suspend fun getProfileById(id: String): ProfileEntity?

    @Query("SELECT COUNT(*) FROM profiles")
    suspend fun countProfiles(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: ProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfiles(profiles: List<ProfileEntity>)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteProfileById(id: String)

    @Query("DELETE FROM profiles WHERE id IN ('profile_default_1', 'profile_default_2', 'profile_default_3', 'profile_default_4') OR LOWER(TRIM(name)) = 'ahmet'")
    suspend fun purgeStarterAndDefaultProfiles()

    @Query("DELETE FROM profiles")
    suspend fun deleteAllProfiles()
}

