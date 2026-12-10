package com.telegramplus.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

data class AppSigningInfo(
    val packageName: String,
    val sha1Fingerprint: String
)

object AppSignatureHelper {

    fun getAppSigningInfo(context: Context): AppSigningInfo {
        val pkgName = context.packageName
        val sha1 = runCatching { computeSha1(context, pkgName) }
            .getOrDefault("Hesaplanamadı")
        return AppSigningInfo(
            packageName = pkgName,
            sha1Fingerprint = sha1
        )
    }

    @Suppress("DEPRECATION")
    private fun computeSha1(context: Context, packageName: String): String {
        val pm = context.packageManager
        val signatureBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val signatures = when {
                signingInfo == null -> null
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                else -> signingInfo.signingCertificateHistory
            }
            signatures?.firstOrNull()?.toByteArray()
        } else {
            val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()?.toByteArray()
        }

        if (signatureBytes == null) return "Sertifika bulunamadı"
        val digest = MessageDigest.getInstance("SHA-1").digest(signatureBytes)
        return digest.joinToString(":") { byte -> "%02X".format(byte.toInt() and 0xFF) }
    }
}
