package com.vaultguard.offline

import android.content.Context
import android.content.pm.PackageInfo
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

class IocMatcher(
    private val context: Context,
    private val storage: VaultStorage
) {

    data class IocDatabase(
        val version: String,
        val packages: Set<String>,
        val prefixes: List<String>,
        val hashes: Set<String>
    )

    fun loadDatabase(): IocDatabase {
        val pkgs = mutableSetOf<String>()
        val prefixes = mutableListOf<String>()
        val hashes = mutableSetOf<String>()
        var version = "local"

        try {
            val raw = context.assets.open("ioc_database.json").bufferedReader().use { it.readText() }
            val root = JSONObject(raw)
            version = root.optString("version", "local")

            val pkgArr = root.optJSONArray("malicious_packages")
            if (pkgArr != null) {
                for (i in 0 until pkgArr.length()) {
                    val v = pkgArr.optString(i).trim()
                    if (v.isNotEmpty()) pkgs.add(v)
                }
            }

            val prefArr = root.optJSONArray("suspicious_prefixes")
            if (prefArr != null) {
                for (i in 0 until prefArr.length()) {
                    val v = prefArr.optString(i).trim()
                    if (v.isNotEmpty()) prefixes.add(v)
                }
            }

            val hashArr = root.optJSONArray("malicious_sha256")
            if (hashArr != null) {
                for (i in 0 until hashArr.length()) {
                    val v = hashArr.optString(i).trim().lowercase(Locale.ROOT)
                    if (v.isNotEmpty()) hashes.add(v)
                }
            }
        } catch (_: Exception) {
            // Fallback seguro si no se puede leer el asset
        }

        pkgs.addAll(storage.getCustomIocPackages())
        hashes.addAll(storage.getCustomIocHashes())

        return IocDatabase(version, pkgs, prefixes, hashes)
    }

    fun isPackageSuspicious(packageName: String, db: IocDatabase): Boolean {
        if (packageName in db.packages) return true
        return db.prefixes.any { packageName.startsWith(it, ignoreCase = true) }
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buffer = ByteArray(8192)
            var read = fis.read(buffer)
            while (read > 0) {
                digest.update(buffer, 0, read)
                read = fis.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun scanPackages(packages: List<PackageInfo>, whitelist: Set<String>): List<AuditFinding> {
        val db = loadDatabase()
        val findings = mutableListOf<AuditFinding>()
        val pm = context.packageManager

        for (pkgInfo in packages) {
            val appInfo = pkgInfo.applicationInfo ?: continue
            val pkg = pkgInfo.packageName
            if (pkg in whitelist) continue

            val label = try {
                pm.getApplicationLabel(appInfo).toString()
            } catch (_: Exception) {
                pkg
            }

            if (isPackageSuspicious(pkg, db)) {
                findings.add(
                    AuditFinding(
                        id = "ioc_pkg_$pkg",
                        title = "Coincidencia con base IoC de Spyware/Stalkerware",
                        packageName = pkg,
                        appName = label,
                        category = AuditCategory.IOC,
                        severity = Severity.CRITICAL,
                        reason = "El paquete $pkg coincide con indicadores públicos conocidos de software espía (Base ${db.version}).",
                        recommendation = "Revoca sus permisos de Accesibilidad/Administrador y desinstálalo de inmediato."
                    )
                )
            } else if (db.hashes.isNotEmpty()) {
                val apkFile = File(appInfo.sourceDir)
                if (apkFile.exists() && apkFile.canRead()) {
                    val sha = try {
                        computeFileSha256(apkFile)
                    } catch (_: Exception) {
                        ""
                    }
                    if (sha.isNotEmpty() && sha in db.hashes) {
                        findings.add(
                            AuditFinding(
                                id = "ioc_hash_$pkg",
                                title = "Hash SHA-256 marcado como malicioso",
                                packageName = pkg,
                                appName = label,
                                category = AuditCategory.IOC,
                                severity = Severity.CRITICAL,
                                reason = "El binario de $label coincide con un hash SHA-256 malicioso de tu base IoC local.",
                                recommendation = "Desinstala esta aplicación inmediatamente y cambia tus contraseñas."
                            )
                        )
                    }
                }
            }
        }
        return findings
    }
}
