package com.vaultguard.offline

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class PackageInstallReceiver : BroadcastReceiver() {

    private val watchPermissions = setOf(
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.BIND_DEVICE_ADMIN",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.READ_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.RECORD_AUDIO",
        "android.permission.CAMERA",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.READ_CONTACTS"
    )

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_PACKAGE_ADDED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return

        val pkg = intent.data?.schemeSpecificPart ?: return
        if (pkg == context.packageName) return

        val pm = context.packageManager
        val pkgInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    pkg,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
            }
        } catch (_: Exception) {
            return
        }

        val appLabel = pkgInfo.applicationInfo?.let {
            try {
                pm.getApplicationLabel(it).toString()
            } catch (_: Exception) {
                pkg
            }
        } ?: pkg

        val requested = pkgInfo.requestedPermissions?.toSet() ?: emptySet()
        val risky = requested.intersect(watchPermissions)
        val storage = VaultStorage(context)
        val iocMatcher = IocMatcher(context, storage)
        val isIoc = iocMatcher.isPackageSuspicious(pkg, iocMatcher.loadDatabase())

        val title = if (isIoc) {
            "ALERTA CRÍTICA: $appLabel coincide con IoC"
        } else if (risky.isNotEmpty()) {
            "Nueva app instalada: $appLabel (${risky.size} permisos sensibles)"
        } else {
            "Nueva app monitoreada: $appLabel"
        }

        val body = if (isIoc) {
            "El paquete $pkg figura en tu base local de spyware. Toca para revisar o desinstalar."
        } else if (risky.isNotEmpty()) {
            "Solicita: ${risky.take(4).joinToString { it.substringAfterLast('.') }}. Toca para auditar."
        } else {
            "Instalación registrada por VaultGuard Offline sin permisos críticos."
        }

        showSecurityNotification(context, pkg, title, body, isIoc || risky.isNotEmpty())
    }

    private fun showSecurityNotification(
        context: Context,
        pkg: String,
        title: String,
        body: String,
        highPriority: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channelId = "vaultguard_install_monitor"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Monitor de Instalaciones",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alertas en tiempo real al instalarse nuevas aplicaciones."
            }
            nm.createNotificationChannel(channel)
        }

        val settingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", pkg, null)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pi = PendingIntent.getActivity(
            context,
            pkg.hashCode(),
            settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        nm.notify(pkg.hashCode(), notification)
    }
}
