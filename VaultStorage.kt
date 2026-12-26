package com.vaultguard.offline

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VaultStorage(context: Context) {
    private val prefs = context.getSharedPreferences("vaultguard_offline_prefs", Context.MODE_PRIVATE)

    fun getWhitelist(): Set<String> {
        return prefs.getStringSet(KEY_WHITELIST, emptySet())?.toSet() ?: emptySet()
    }

    fun addToWhitelist(packageName: String) {
        val updated = getWhitelist().toMutableSet()
        updated.add(packageName)
        prefs.edit().putStringSet(KEY_WHITELIST, updated).apply()
    }

    fun removeFromWhitelist(packageName: String) {
        val updated = getWhitelist().toMutableSet()
        updated.remove(packageName)
        prefs.edit().putStringSet(KEY_WHITELIST, updated).apply()
    }

    fun getCustomIocPackages(): Set<String> {
        return prefs.getStringSet(KEY_CUSTOM_IOC_PKGS, emptySet())?.toSet() ?: emptySet()
    }

    fun getCustomIocHashes(): Set<String> {
        return prefs.getStringSet(KEY_CUSTOM_IOC_HASHES, emptySet())?.toSet() ?: emptySet()
    }

    fun importCustomIocJson(rawJson: String): Pair<Int, Int> {
        val root = JSONObject(rawJson)
        val pkgs = getCustomIocPackages().toMutableSet()
        val hashes = getCustomIocHashes().toMutableSet()

        var addedPkgs = 0
        var addedHashes = 0

        val pkgArray = root.optJSONArray("malicious_packages")
        if (pkgArray != null) {
            for (i in 0 until pkgArray.length()) {
                val p = pkgArray.optString(i).trim()
                if (p.isNotEmpty() && pkgs.add(p)) addedPkgs++
            }
        }

        val hashArray = root.optJSONArray("malicious_sha256")
        if (hashArray != null) {
            for (i in 0 until hashArray.length()) {
                val h = hashArray.optString(i).trim().lowercase(Locale.ROOT)
                if (h.length == 64 && hashes.add(h)) addedHashes++
            }
        }

        prefs.edit()
            .putStringSet(KEY_CUSTOM_IOC_PKGS, pkgs)
            .putStringSet(KEY_CUSTOM_IOC_HASHES, hashes)
            .apply()

        return Pair(addedPkgs, addedHashes)
    }

    fun saveScanSummary(report: ScanReport) {
        val existing = getScanHistoryRaw()
        val obj = JSONObject().apply {
            put("timestamp", report.timestampMillis)
            put("score", report.score)
            put("shizukuUsed", report.shizukuUsed)
            put("totalPackages", report.totalPackagesScanned)
            put("criticalCount", report.findings.count { it.severity == Severity.CRITICAL })
            put("warningCount", report.findings.count { it.severity == Severity.WARNING })
        }
        val newArray = JSONArray()
        newArray.put(obj)
        for (i in 0 until minOf(existing.length(), 19)) {
            newArray.put(existing.getJSONObject(i))
        }
        prefs.edit().putString(KEY_HISTORY, newArray.toString()).apply()
    }

    fun getScanHistorySummaries(): List<String> {
        val arr = getScanHistoryRaw()
        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val ts = fmt.format(Date(o.optLong("timestamp", 0L)))
            val score = o.optInt("score", 0)
            val crit = o.optInt("criticalCount", 0)
            val warn = o.optInt("warningCount", 0)
            val shizuku = if (o.optBoolean("shizukuUsed")) "Shizuku" else "Estándar"
            list.add("$ts • Puntaje: $score/100 • Críticos: $crit • Advertencias: $warn ($shizuku)")
        }
        return list
    }

    private fun getScanHistoryRaw(): JSONArray {
        val str = prefs.getString(KEY_HISTORY, "[]") ?: "[]"
        return try {
            JSONArray(str)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    fun getChecklist(): List<ChecklistItem> {
        val defaults = listOf(
            ChecklistItem("sim_pin", "PIN de tarjeta SIM activado", "Evita que clonen o usen tu SIM en otro equipo para robar códigos SMS bancarios.", false),
            ChecklistItem("passkeys", "2FA por app autenticadora o Passkey", "Usa autenticador o llave física en Binance, Google y bancos en lugar de solo SMS.", false),
            ChecklistItem("dns_privado", "DNS Privado de seguridad (dns.quad9.net)", "Bloquea sitios de phishing y servidores maliciosos antes de que carguen.", false),
            ChecklistItem("play_protect", "Google Play Protect activo", "Mantiene verificación continua contra APKs maliciosos conocidos.", false),
            ChecklistItem("family_code", "Palabra clave familiar anti-IA", "Acordada con familia cercana para verificar llamadas urgentes ante clonación de voz.", false),
            ChecklistItem("sessions", "Sesiones vinculadas revisadas", "Verifica dispositivos activos en WhatsApp, Google, Binance y apps bancarias.", false)
        )
        return defaults.map { item ->
            item.copy(checked = prefs.getBoolean("chk_${item.id}", false))
        }
    }

    fun toggleChecklist(id: String, checked: Boolean) {
        prefs.edit().putBoolean("chk_$id", checked).apply()
    }

    fun exportReportAsJson(report: ScanReport?): String {
        val root = JSONObject()
        root.put("app", "VaultGuard Offline")
        root.put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date()))
        root.put("whitelistCount", getWhitelist().size)

        if (report != null) {
            root.put("score", report.score)
            root.put("shizukuUsed", report.shizukuUsed)
            root.put("totalPackagesScanned", report.totalPackagesScanned)
            val findingsArr = JSONArray()
            for (f in report.findings) {
                findingsArr.put(JSONObject().apply {
                    put("title", f.title)
                    put("packageName", f.packageName ?: "")
                    put("appName", f.appName ?: "")
                    put("category", f.category.label)
                    put("severity", f.severity.name)
                    put("reason", f.reason)
                    put("recommendation", f.recommendation)
                })
            }
            root.put("findings", findingsArr)
        }
        return root.toString(2)
    }

    companion object {
        private const val KEY_WHITELIST = "trusted_packages"
        private const val KEY_CUSTOM_IOC_PKGS = "custom_ioc_packages"
        private const val KEY_CUSTOM_IOC_HASHES = "custom_ioc_hashes"
        private const val KEY_HISTORY = "scan_history_json"
    }
}
