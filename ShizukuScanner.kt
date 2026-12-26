package com.vaultguard.offline

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

class ShizukuScanner {

    data class DeepScanResult(
        val available: Boolean,
        val processCount: Int,
        val activeSocketCount: Int,
        val findings: List<AuditFinding>
    )

    fun isBinderAlive(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    fun hasPermission(): Boolean {
        return try {
            if (!isBinderAlive()) return false
            if (Shizuku.isPreV11()) return false
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun requestPermission(requestCode: Int = 9001) {
        try {
            if (isBinderAlive() && !hasPermission()) {
                Shizuku.requestPermission(requestCode)
            }
        } catch (_: Throwable) {
            // Shizuku no disponible
        }
    }

    fun runShellCommand(command: String): String {
        if (!hasPermission()) return ""
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val output = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor()
            output.trim()
        } catch (_: Throwable) {
            ""
        }
    }

    fun revokeOverlayForPackage(packageName: String): Boolean {
        if (!hasPermission()) return false
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        if (safePkg.isEmpty()) return false
        runShellCommand("cmd appops set $safePkg SYSTEM_ALERT_WINDOW deny")
        return true
    }

    fun performDeepScan(): DeepScanResult {
        if (!hasPermission()) {
            return DeepScanResult(
                available = false,
                processCount = 0,
                activeSocketCount = 0,
                findings = emptyList()
            )
        }

        val findings = mutableListOf<AuditFinding>()

        // 1. Procesos activos reales
        val psOut = runShellCommand("ps -A -o PID,USER,NAME")
        val processLines = psOut.lines().filter { it.isNotBlank() }.drop(1)

        val suspiciousNames = listOf("frida", "tcpdump", "ncat", "socat", "keylog", "mspy", "flexispy")
        for (line in processLines) {
            val lower = line.lowercase()
            val match = suspiciousNames.firstOrNull { lower.contains(it) }
            if (match != null) {
                findings.add(
                    AuditFinding(
                        id = "shz_proc_${line.hashCode()}",
                        title = "Proceso sospechoso en memoria ($match)",
                        packageName = null,
                        appName = "Proceso del sistema",
                        category = AuditCategory.SHIZUKU,
                        severity = Severity.CRITICAL,
                        reason = "Shizuku detectó un proceso inusual activo: $line",
                        recommendation = "Investiga su origen de inmediato; herramientas como frida o keyloggers no deberían correr sin tu autorización.",
                        canWhitelist = false
                    )
                )
            }
        }

        // 2. Sockets TCP/UDP activos
        val netOut = runShellCommand("ss -tun 2>/dev/null || netstat -tun 2>/dev/null")
        val socketLines = netOut.lines().filter {
            it.contains("ESTAB", ignoreCase = true) || it.contains("LISTEN", ignoreCase = true)
        }

        val suspiciousPorts = listOf(":4444", ":5555", ":1337", ":31337", ":6667")
        for (sLine in socketLines) {
            val portHit = suspiciousPorts.firstOrNull { sLine.contains(it) }
            if (portHit != null) {
                findings.add(
                    AuditFinding(
                        id = "shz_port_${sLine.hashCode()}",
                        title = "Puerto de red inusual detectado ($portHit)",
                        packageName = null,
                        appName = "Conexión local",
                        category = AuditCategory.SHIZUKU,
                        severity = Severity.WARNING,
                        reason = "Conexión o escucha detectada en puerto atípico: $sLine",
                        recommendation = "El puerto 5555 suele corresponder a ADB inalámbrico; otros puertos pueden indicar shells remotos.",
                        canWhitelist = false
                    )
                )
            }
        }

        return DeepScanResult(
            available = true,
            processCount = processLines.size,
            activeSocketCount = socketLines.size,
            findings = findings
        )
    }
}
