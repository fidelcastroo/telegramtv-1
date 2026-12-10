package com.telegramplus.data.local

enum class TransferDirection {
    UPLOAD,
    DOWNLOAD;

    val displayLabel: String
        get() = when (this) {
            UPLOAD -> "Yükleme"
            DOWNLOAD -> "İndirme"
        }
}

enum class TransferStatus {
    PENDING,
    RUNNING,
    PAUSED,
    WAITING_NETWORK,
    RETRYING,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == CANCELLED

    val isActiveOrQueued: Boolean
        get() = this == PENDING || this == RUNNING || this == WAITING_NETWORK || this == RETRYING
}

enum class MediaSortOrder(val label: String) {
    NAME_ASC("Ada göre (A-Z)"),
    MODIFIED_DESC("Son değiştirilen"),
    SIZE_DESC("Boyuta göre (Büyükten küçüğe)")
}

enum class AppThemeMode(val title: String, val subtitle: String) {
    AMOLED("AMOLED", "Saf siyah, yüksek kontrastlı karanlık tema"),
    DYNAMIC("Dinamik", "Android 12+ Material You duvar kağıdı renkleri"),
    SYSTEM("Sistem", "Cihazın açık/koyu tema ayarını takip eder"),
    LIGHT("Açık", "Temiz ve aydınlık gündüz görünümü"),
    DARK("Koyu", "Klasik koyu yüzeyli tema")
}

enum class TelegramAuthStep {
    DISCONNECTED,
    CODE_REQUIRED,
    PASSWORD_REQUIRED,
    CONNECTED
}

enum class AudioEnhancementMode(val displayLabel: String) {
    MEDIUM("Orta"),
    DOLBY_ATMOS("Dolby Atmos")
}

enum class DownloadMode(val title: String, val subtitle: String) {
    DEVICE_PUBLIC(
        title = "Cihaza İndir",
        subtitle = "Videolar Movies/TelegramTV, diğer dosyalar Downloads/TelegramTV klasörüne kaydedilir"
    ),
    APP_OFFLINE_VAULT(
        title = "Telegram TV Uygulamasında Çevrimdışı Yap",
        subtitle = "Yalnızca uygulama içinden açılabilen gizli çevrimdışı kasaya kaydedilir"
    )
}
