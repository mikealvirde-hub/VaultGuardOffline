package com.vaultguard.offline

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

class PermissionAuditor(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    private val trustedInstallers = setOf(
        "com.android.vending",
        "com.google.android.feedback",
        "com.sec.android.app.samsungapps",
        "com.huawei.appmarket",
        "com.xiaomi.mipicks",
        "com.amazon.venezia"
    )

    private val sensitivePermissions = setOf(
        "android.permission.READ_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.READ_CALL_LOG",
        "android.permission.RECORD_AUDIO",
        "android.permission.CAMERA",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.READ_CONTACTS"
    )

    fun getInstalledPackagesSafe(): List<PackageInfo> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getActiveAccessibilityPackages(): Set<String> {
        val raw = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return emptySet()

        return raw.split(":")
            .mapNotNull { entry ->
                val pkg = entry.substringBefore("/").trim()
                if (pkg.isNotEmpty()) pkg else null
            }
            .toSet()
    }

    fun getActiveDeviceAdminPackages(): Set<String> {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return emptySet()
        return dpm.activeAdmins?.map { it.packageName }?.toSet() ?: emptySet()
    }

    fun getNotificationListenerPackages(): Set<String> {
        val raw = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return emptySet()

        return raw.split(":")
            .mapNotNull { entry ->
                val pkg = entry.substringBefore("/").trim()
                if (pkg.isNotEmpty()) pkg else null
            }
            .toSet()
    }

    fun hasOverlayPermission(appInfo: ApplicationInfo): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        return try {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    appInfo.uid,
                    appInfo.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    appInfo.uid,
                    appInfo.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    fun getInstallerPackage(packageName: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isSystemApp(appInfo: ApplicationInfo): Boolean {
        return (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
            (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }

    fun audit(whitelist: Set<String>): Pair<Int, List<AuditFinding>> {
        val packages = getInstalledPackagesSafe()
        val findings = mutableListOf<AuditFinding>()
        val myPkg = context.packageName

        val accessibilityPkgs = getActiveAccessibilityPackages()
        val adminPkgs = getActiveDeviceAdminPackages()
        val notifPkgs = getNotificationListenerPackages()
        val now = System.currentTimeMillis()
        val fortyEightHoursMs = 48L * 60L * 60L * 1000L

        for (pkgInfo in packages) {
            val appInfo = pkgInfo.applicationInfo ?: continue
            val pkg = pkgInfo.packageName
            if (pkg == myPkg || pkg in whitelist) continue

            val isSystem = isSystemApp(appInfo)
            val appLabel = try {
                pm.getApplicationLabel(appInfo).toString()
            } catch (_: Exception) {
                pkg
            }

            // 1. Servicios de Accesibilidad activos en apps de usuario
            if (pkg in accessibilityPkgs && !isSystem) {
                findings.add(
                    AuditFinding(
                        id = "acc_$pkg",
                        title = "Servicio de Accesibilidad activo",
                        packageName = pkg,
                        appName = appLabel,
                        category = AuditCategory.PERMISSIONS,
                        severity = Severity.CRITICAL,
                        reason = "$appLabel tiene permiso de Accesibilidad activo. Puede leer contenido de pantalla, contraseñas y códigos bancarios.",
                        recommendation = "Verifica si confías plenamente en esta app. Si no, desactívala en Ajustes > Accesibilidad."
                    )
                )
            }

            // 2. Administradores de dispositivo en apps de usuario
            if (pkg in adminPkgs && !isSystem) {
                findings.add(
                    AuditFinding(
                        id = "adm_$pkg",
                        title = "Administrador del dispositivo activo",
                        packageName = pkg,
                        appName = appLabel,
                        category = AuditCategory.PERMISSIONS,
                        severity = Severity.CRITICAL,
                        reason = "$appLabel es Administrador del dispositivo. Este permiso impide su desinstalación normal y permite bloquear/controlar el equipo.",
                        recommendation = "Revoca el permiso en Ajustes > Seguridad > Apps de administración de dispositivos."
                    )
                )
            }

            // 3. Lectura de notificaciones en apps de usuario
            if (pkg in notifPkgs && !isSystem) {
                findings.add(
                    AuditFinding(
                        id = "not_$pkg",
                        title = "Acceso a lectura de notificaciones",
                        packageName = pkg,
                        appName = appLabel,
                        category = AuditCategory.PERMISSIONS,
                        severity = Severity.WARNING,
                        reason = "$appLabel puede leer tus notificaciones, incluidos códigos OTP de bancos, Binance y mensajes de WhatsApp.",
                        recommendation = "Revoca el acceso si esta app no necesita leer tus alertas."
                    )
                )
            }

            // 4. Superposición sobre otras apps (Overlay)
            if (!isSystem && hasOverlayPermission(appInfo)) {
                findings.add(
                    AuditFinding(
                        id = "ovr_$pkg",
                        title = "Permiso de superposición (Overlay)",
                        packageName = pkg,
                        appName = appLabel,
                        category = AuditCategory.PERMISSIONS,
                        severity = Severity.WARNING,
                        reason = "$appLabel puede dibujarse encima de apps bancarias o de compras (riesgo de tapjacking o pantallas falsas).",
                        recommendation = "Desactiva 'Mostrar sobre otras apps' o usa el Modo Búnker antes de abrir tus bancos."
                    )
                )
            }

            // 5. Apps de usuario ocultas (sin ícono en el launcher) con permisos sensibles
            if (!isSystem) {
                val hasLauncher = pm.getLaunchIntentForPackage(pkg) != null
                val requested = pkgInfo.requestedPermissions?.toSet() ?: emptySet()
                val matchedSensitive = requested.intersect(sensitivePermissions)

                if (!hasLauncher && matchedSensitive.isNotEmpty()) {
                    findings.add(
                        AuditFinding(
                            id = "hid_$pkg",
                            title = "App sin ícono en el menú con permisos sensibles",
                            packageName = pkg,
                            appName = appLabel,
                            category = AuditCategory.APPS,
                            severity = Severity.CRITICAL,
                            reason = "$appLabel no aparece en tu pantalla de inicio pero solicita ${matchedSensitive.size} permisos sensibles (${matchedSensitive.take(3).joinToString { it.substringAfterLast('.') }}).",
                            recommendation = "Comportamiento típico de stalkerware o complementos ocultos. Revisa su ficha y desinstálala si no la reconoces."
                        )
                    )
                }

                // 6. Sideloading (instalada fuera de tiendas oficiales)
                val installer = getInstallerPackage(pkg)
                if (installer == null || installer !in trustedInstallers) {
                    val isRecent = (now - pkgInfo.firstInstallTime) in 0..fortyEightHoursMs
                    findings.add(
                        AuditFinding(
                            id = "side_$pkg",
                            title = if (isRecent) "App externa instalada recientemente (<48h)" else "App instalada fuera de Play Store",
                            packageName = pkg,
                            appName = appLabel,
                            category = AuditCategory.APPS,
                            severity = if (isRecent && matchedSensitive.isNotEmpty()) Severity.WARNING else Severity.INFO,
                            reason = "$appLabel proviene de origen externo (${installer ?: "APK manual / desconocido"}). Permisos sensibles: ${matchedSensitive.size}.",
                            recommendation = "Si es una app tuya o de confianza, márcala como confiable para excluirla de futuras alertas."
                        )
                    )
                }
            }
        }

        return Pair(packages.size, findings)
    }
}
