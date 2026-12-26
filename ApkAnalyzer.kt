package com.vaultguard.offline

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class ApkAnalyzer(
    private val context: Context,
    private val iocMatcher: IocMatcher
) {

    private val highRiskPermissions = setOf(
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.BIND_DEVICE_ADMIN",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.READ_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.SEND_SMS",
        "android.permission.READ_CALL_LOG",
        "android.permission.RECORD_AUDIO",
        "android.permission.CAMERA",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.READ_CONTACTS",
        "android.permission.QUERY_ALL_PACKAGES"
    )

    fun analyzeUri(uri: Uri): ApkAnalysisResult? {
        val fileName = resolveFileName(uri)
        val tempFile = File(context.cacheDir, "inspect_${System.currentTimeMillis()}.apk")

        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val fileSize = tempFile.length()
            val fileSha256 = iocMatcher.computeFileSha256(tempFile)
            val pm = context.packageManager

            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
            }

            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    tempFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(tempFile.absolutePath, flags)
            }

            val packageName = pkgInfo?.packageName ?: "No es un APK válido (solo hash calculado)"
            val versionName = pkgInfo?.versionName ?: "N/A"
            val appLabel = pkgInfo?.applicationInfo?.let { info ->
                info.sourceDir = tempFile.absolutePath
                info.publicSourceDir = tempFile.absolutePath
                try {
                    pm.getApplicationLabel(info).toString()
                } catch (_: Exception) {
                    fileName
                }
            } ?: fileName

            val requested = pkgInfo?.requestedPermissions?.toList()?.sorted() ?: emptyList()
            val dangerous = requested.filter { it in highRiskPermissions }

            val certSha = extractCertSha256(pkgInfo)
            val db = iocMatcher.loadDatabase()
            val isIoc = (pkgInfo != null && iocMatcher.isPackageSuspicious(packageName, db)) ||
                (fileSha256 in db.hashes)

            val risk = when {
                isIoc -> Severity.CRITICAL
                dangerous.any {
                    it.contains("ACCESSIBILITY") || it.contains("DEVICE_ADMIN") || it.contains("SMS")
                } -> Severity.CRITICAL
                dangerous.size >= 3 -> Severity.WARNING
                else -> Severity.INFO
            }

            ApkAnalysisResult(
                fileName = fileName,
                packageName = packageName,
                appLabel = appLabel,
                versionName = versionName,
                fileSizeBytes = fileSize,
                sha256 = fileSha256,
                certSha256 = certSha,
                requestedPermissions = requested,
                dangerousPermissions = dangerous,
                isIocMatch = isIoc,
                riskLevel = risk
            )
        } catch (_: Exception) {
            null
        } finally {
            tempFile.delete()
        }
    }

    private fun extractCertSha256(pkgInfo: android.content.pm.PackageInfo?): String {
        if (pkgInfo == null) return "N/A"
        return try {
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = pkgInfo.signingInfo
                val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            } ?: return "Sin firma detectada"

            val md = MessageDigest.getInstance("SHA-256")
            md.digest(certBytes).joinToString(":") { "%02X".format(it) }
        } catch (_: Exception) {
            "No disponible"
        }
    }

    private fun resolveFileName(uri: Uri): String {
        var name = "archivo.apk"
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    name = cursor.getString(idx) ?: name
                }
            }
        } catch (_: Exception) {
            // Fallback
        }
        return name
    }
}
