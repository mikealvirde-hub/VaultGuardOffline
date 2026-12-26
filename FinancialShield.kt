package com.vaultguard.offline

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build

class FinancialShield(
    private val context: Context,
    private val permissionAuditor: PermissionAuditor,
    private val integrityAuditor: SystemIntegrityAuditor
) {

    private val knownFinancialPackages = mapOf(
        // Cripto
        "com.binance.dev" to Pair("Binance", "Cripto"),
        "com.bitso.wallet" to Pair("Bitso", "Cripto"),
        "com.coinbase.android" to Pair("Coinbase", "Cripto"),
        "com.wallet.crypto.trustapp" to Pair("Trust Wallet", "Cripto"),
        "io.metamask" to Pair("MetaMask", "Cripto"),
        // Bancas México / LatAm
        "com.bancomer.mbanking" to Pair("BBVA México", "Banca"),
        "com.citibanamex.banamexmobile" to Pair("Citibanamex", "Banca"),
        "mx.bancosantander.supermovil" to Pair("Santander", "Banca"),
        "com.banorte.movil" to Pair("Banorte Móvil", "Banca"),
        "mx.hsbc.hsbcmexico" to Pair("HSBC México", "Banca"),
        "com.scotiabank.mobile.mx" to Pair("Scotiabank", "Banca"),
        "com.nu.production" to Pair("Nu", "Banca"),
        "com.mercadopago.wallet" to Pair("Mercado Pago", "Banca"),
        "com.oxxo.spin" to Pair("Spin by OXXO", "Banca"),
        "mx.klar.app" to Pair("Klar", "Banca"),
        "com.heybanco.app" to Pair("Hey Banco", "Banca"),
        "mx.com.bancoazteca.bazdigitalmovil" to Pair("Banco Azteca", "Banca"),
        "com.inbursa.mobile" to Pair("Inbursa Móvil", "Banca"),
        "com.bancoppel.movil" to Pair("BanCoppel", "Banca"),
        // Compras y pagos con tarjeta
        "com.mercadolibre" to Pair("Mercado Libre", "Compras"),
        "com.amazon.mShop.android.shopping" to Pair("Amazon", "Compras"),
        "com.paypal.android.p2pmobile" to Pair("PayPal", "Pagos"),
        "mx.com.liverpool.shoppingapp" to Pair("Liverpool", "Compras"),
        "com.walmart.mg.mx" to Pair("Walmart México", "Compras"),
        "com.einnovation.temu" to Pair("Temu", "Compras"),
        "com.zzkko" to Pair("SHEIN", "Compras")
    )

    fun getInstalledFinancialApps(): List<FinancialAppInfo> {
        val pm = context.packageManager
        val found = mutableListOf<FinancialAppInfo>()
        for ((pkg, meta) in knownFinancialPackages) {
            try {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                val realLabel = pm.getApplicationLabel(appInfo).toString()
                found.add(
                    FinancialAppInfo(
                        appName = realLabel.ifBlank { meta.first },
                        packageName = pkg,
                        category = meta.second
                    )
                )
            } catch (_: Exception) {
                // No instalada
            }
        }
        return found.sortedBy { it.category }
    }

    fun clearClipboardAntiClipper(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm.clearPrimaryClip()
            } else {
                cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun runPreTransactionCheck(whitelist: Set<String>): FinancialShieldStatus {
        val packages = permissionAuditor.getInstalledPackagesSafe()
        val myPkg = context.packageName

        val activeAccessibilityUser = permissionAuditor.getActiveAccessibilityPackages().filter { pkg ->
            pkg != myPkg && pkg !in whitelist && packages.firstOrNull { it.packageName == pkg }
                ?.applicationInfo?.let { !permissionAuditor.isSystemApp(it) } == true
        }

        val activeOverlaysUser = packages.filter { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@filter false
            pkgInfo.packageName != myPkg &&
                pkgInfo.packageName !in whitelist &&
                !permissionAuditor.isSystemApp(appInfo) &&
                permissionAuditor.hasOverlayPermission(appInfo)
        }

        val userCa = integrityAuditor.getUserInstalledCaCertificatesCount()
        val adbOn = integrityAuditor.isAdbEnabled()
        val vpnOn = integrityAuditor.isVpnActive()
        val lockOk = integrityAuditor.isDeviceSecure()

        val checks = listOf(
            FinancialCheckItem(
                title = "Accesibilidad de terceros",
                isSafe = activeAccessibilityUser.isEmpty(),
                detail = if (activeAccessibilityUser.isEmpty()) {
                    "Ninguna app externa está leyendo tu pantalla."
                } else {
                    "Alerta: ${activeAccessibilityUser.size} app(s) externa(s) con Accesibilidad activa."
                }
            ),
            FinancialCheckItem(
                title = "Ventanas superpuestas (Overlay)",
                isSafe = activeOverlaysUser.isEmpty(),
                detail = if (activeOverlaysUser.isEmpty()) {
                    "Sin apps externas con permiso para cubrir tus bancas."
                } else {
                    "${activeOverlaysUser.size} app(s) pueden dibujarse sobre tu pantalla."
                }
            ),
            FinancialCheckItem(
                title = "Certificados CA de usuario",
                isSafe = userCa == 0,
                detail = if (userCa == 0) {
                    "Sin certificados HTTPS inyectados."
                } else {
                    "Crítico: $userCa certificado(s) de usuario detectado(s)."
                }
            ),
            FinancialCheckItem(
                title = "Depuración USB (ADB)",
                isSafe = !adbOn,
                detail = if (!adbOn) "ADB desactivado." else "ADB activo (evita puertos USB públicos)."
            ),
            FinancialCheckItem(
                title = "Red y bloqueo de dispositivo",
                isSafe = lockOk && !vpnOn,
                detail = when {
                    !lockOk -> "El equipo no tiene PIN/biometría."
                    vpnOn -> "VPN activa: confirma que sea de tu confianza."
                    else -> "Bloqueo seguro activo y sin VPN desconocida."
                }
            )
        )

        return FinancialShieldStatus(
            installedFinancialApps = getInstalledFinancialApps(),
            checks = checks,
            overallSafe = checks.all { it.isSafe },
            timestampMillis = System.currentTimeMillis()
        )
    }
}
