package com.vaultguard.offline

import android.app.KeyguardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import java.security.KeyStore

class SystemIntegrityAuditor(private val context: Context) {

    fun getUserInstalledCaCertificatesCount(): Int {
        return try {
            val ks = KeyStore.getInstance("AndroidCAStore")
            ks.load(null)
            var count = 0
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                if (alias.startsWith("user:")) {
                    count++
                }
            }
            count
        } catch (_: Exception) {
            0
        }
    }

    fun isAdbEnabled(): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        } catch (_: Exception) {
            false
        }
    }

    fun isDeveloperOptionsEnabled(): Boolean {
        return try {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                0
            ) == 1
        } catch (_: Exception) {
            false
        }
    }

    fun isDeviceSecure(): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return true
        return km.isDeviceSecure
    }

    fun isVpnActive(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val activeNet = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(activeNet) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        } catch (_: Exception) {
            false
        }
    }

    fun audit(): List<AuditFinding> {
        val findings = mutableListOf<AuditFinding>()

        val userCaCount = getUserInstalledCaCertificatesCount()
        if (userCaCount > 0) {
            findings.add(
                AuditFinding(
                    id = "sys_user_ca",
                    title = "Certificados CA de usuario detectados ($userCaCount)",
                    packageName = null,
                    appName = "Sistema Android",
                    category = AuditCategory.INTEGRITY,
                    severity = Severity.CRITICAL,
                    reason = "Existen $userCaCount certificado(s) raíz instalados por el usuario. Un atacante puede usarlos para interceptar tráfico HTTPS.",
                    recommendation = "Revisa Ajustes > Seguridad > Credenciales de confianza > Usuario y elimina los que no reconozcas.",
                    canWhitelist = false
                )
            )
        }

        if (!isDeviceSecure()) {
            findings.add(
                AuditFinding(
                    id = "sys_no_lock",
                    title = "Pantalla sin bloqueo seguro (PIN/Biometría)",
                    packageName = null,
                    appName = "Sistema Android",
                    category = AuditCategory.INTEGRITY,
                    severity = Severity.CRITICAL,
                    reason = "Tu dispositivo no tiene PIN, patrón o contraseña segura configurada.",
                    recommendation = "Configura bloqueo con PIN/huella de inmediato en Ajustes > Seguridad.",
                    canWhitelist = false
                )
            )
        }

        if (isAdbEnabled()) {
            findings.add(
                AuditFinding(
                    id = "sys_adb",
                    title = "Depuración USB (ADB) activa",
                    packageName = null,
                    appName = "Opciones de desarrollador",
                    category = AuditCategory.INTEGRITY,
                    severity = Severity.WARNING,
                    reason = "ADB está habilitado. Si conectas el equipo a un puerto USB desconocido, podrían intentar extraer datos o instalar paquetes.",
                    recommendation = "Desactiva la depuración USB cuando no estés desarrollando o usando Shizuku por cable.",
                    canWhitelist = false
                )
            )
        }

        if (isVpnActive()) {
            findings.add(
                AuditFinding(
                    id = "sys_vpn",
                    title = "Túnel VPN activo detectado",
                    packageName = null,
                    appName = "Red local",
                    category = AuditCategory.INTEGRITY,
                    severity = Severity.INFO,
                    reason = "Hay una VPN activa en este momento. Asegúrate de que sea un servicio de tu entera confianza antes de abrir bancas o Binance.",
                    recommendation = "Verifica en Ajustes > Red e internet > VPN qué aplicación controla el túnel.",
                    canWhitelist = false
                )
            )
        }

        return findings
    }
}
