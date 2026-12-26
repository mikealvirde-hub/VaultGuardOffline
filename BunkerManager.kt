package com.vaultguard.offline

import android.content.Context

class BunkerManager(
    private val context: Context,
    private val permissionAuditor: PermissionAuditor,
    private val financialShield: FinancialShield,
    private val shizukuScanner: ShizukuScanner
) {

    fun activateBunkerMode(whitelist: Set<String>): BunkerResult {
        val clipboardCleared = financialShield.clearClipboardAntiClipper()
        val revokedPackages = mutableListOf<String>()
        val shizukuReady = shizukuScanner.hasPermission()

        if (shizukuReady) {
            val myPkg = context.packageName
            val packages = permissionAuditor.getInstalledPackagesSafe()
            for (pkgInfo in packages) {
                val appInfo = pkgInfo.applicationInfo ?: continue
                val pkg = pkgInfo.packageName
                if (pkg == myPkg || pkg in whitelist) continue
                if (!permissionAuditor.isSystemApp(appInfo) && permissionAuditor.hasOverlayPermission(appInfo)) {
                    if (shizukuScanner.revokeOverlayForPackage(pkg)) {
                        revokedPackages.add(pkg)
                    }
                }
            }
        }

        val updatedShield = financialShield.runPreTransactionCheck(whitelist)

        return BunkerResult(
            timestampMillis = System.currentTimeMillis(),
            clipboardCleared = clipboardCleared,
            overlaysRevokedCount = revokedPackages.size,
            revokedPackages = revokedPackages,
            shieldStatus = updatedShield,
            shizukuApplied = shizukuReady
        )
    }
}
