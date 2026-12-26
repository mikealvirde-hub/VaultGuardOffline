package com.vaultguard.offline

enum class Severity(val label: String, val weight: Int) {
    CRITICAL("Crítico", 25),
    WARNING("Advertencia", 10),
    INFO("Informativo", 0)
}

enum class AuditCategory(val label: String) {
    PERMISSIONS("Permisos Críticos"),
    APPS("Apps Ocultas / Externas"),
    IOC("Indicadores IoC"),
    INTEGRITY("Integridad del Sistema"),
    SHIZUKU("Modo Profundo Shizuku"),
    FINANCE("Escudo Financiero")
}

data class AuditFinding(
    val id: String,
    val title: String,
    val packageName: String?,
    val appName: String?,
    val category: AuditCategory,
    val severity: Severity,
    val reason: String,
    val recommendation: String,
    val canWhitelist: Boolean = packageName != null
)

data class ScanStep(
    val name: String,
    val completed: Boolean = false,
    val detail: String = ""
)

data class ScanReport(
    val timestampMillis: Long,
    val score: Int,
    val shizukuUsed: Boolean,
    val totalPackagesScanned: Int,
    val findings: List<AuditFinding>,
    val shizukuProcessCount: Int = 0,
    val shizukuSocketCount: Int = 0
)

data class FinancialAppInfo(
    val appName: String,
    val packageName: String,
    val category: String
)

data class FinancialCheckItem(
    val title: String,
    val isSafe: Boolean,
    val detail: String
)

data class FinancialShieldStatus(
    val installedFinancialApps: List<FinancialAppInfo>,
    val checks: List<FinancialCheckItem>,
    val overallSafe: Boolean,
    val timestampMillis: Long
)

data class ApkAnalysisResult(
    val fileName: String,
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val fileSizeBytes: Long,
    val sha256: String,
    val certSha256: String,
    val requestedPermissions: List<String>,
    val dangerousPermissions: List<String>,
    val isIocMatch: Boolean,
    val riskLevel: Severity
)

data class BunkerResult(
    val timestampMillis: Long,
    val clipboardCleared: Boolean,
    val overlaysRevokedCount: Int,
    val revokedPackages: List<String>,
    val shieldStatus: FinancialShieldStatus,
    val shizukuApplied: Boolean
)

data class ChecklistItem(
    val id: String,
    val title: String,
    val description: String,
    val checked: Boolean
)
