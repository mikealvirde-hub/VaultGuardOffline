package com.vaultguard.offline

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgDark = Color(0xFF090D16)
private val SurfaceDark = Color(0xFF111827)
private val SurfaceCard = Color(0xFF161F30)
private val BorderSubtle = Color(0xFF26334D)
private val Emerald = Color(0xFF10B981)
private val Amber = Color(0xFFF59E0B)
private val Crimson = Color(0xFFEF4444)
private val Sky = Color(0xFF38BDF8)
private val TextPrimary = Color(0xFFF1F5F9)
private val TextMuted = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {

    private var dynamicReceiver: PackageInstallReceiver? = null
    private var shizukuPermissionState = mutableStateOf(false)
    private var shizukuAliveState = mutableStateOf(false)

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        shizukuPermissionState.value = grantResult == PackageManager.PERMISSION_GRANTED
    }

    private val shizukuBinderListener = Shizuku.OnBinderReceivedListener {
        shizukuAliveState.value = true
        shizukuPermissionState.value = ShizukuScanner().hasPermission()
    }

    private val shizukuDeadListener = Shizuku.OnBinderDeadListener {
        shizukuAliveState.value = false
        shizukuPermissionState.value = false
    }

    private fun refreshShizukuState() {
        val scanner = ShizukuScanner()
        shizukuAliveState.value = scanner.isBinderAlive()
        shizukuPermissionState.value = scanner.hasPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
            Shizuku.addBinderReceivedListenerSticky(shizukuBinderListener)
            Shizuku.addBinderDeadListener(shizukuDeadListener)
        } catch (_: Throwable) {
            // Shizuku no instalado
        }

        refreshShizukuState()

        // Registro dinámico para monitoreo inmediato de instalaciones mientras la app vive
        dynamicReceiver = PackageInstallReceiver()
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(
            this,
            dynamicReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )

        setContent {
            val colors = darkColorScheme(
                primary = Emerald,
                secondary = Sky,
                background = BgDark,
                surface = SurfaceDark,
                onPrimary = Color.Black,
                onBackground = TextPrimary,
                onSurface = TextPrimary
            )
            MaterialTheme(colorScheme = colors) {
                VaultGuardApp(
                    shizukuAlive = shizukuAliveState.value,
                    shizukuGranted = shizukuPermissionState.value
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshShizukuState()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
            Shizuku.removeBinderReceivedListener(shizukuBinderListener)
            Shizuku.removeBinderDeadListener(shizukuDeadListener)
        } catch (_: Throwable) {
            // Ignorar
        }
        dynamicReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {
                // Ignorar
            }
        }
    }
}

@Composable
fun VaultGuardApp(
    shizukuAlive: Boolean,
    shizukuGranted: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val storage = remember { VaultStorage(context) }
    val permAuditor = remember { PermissionAuditor(context) }
    val sysAuditor = remember { SystemIntegrityAuditor(context) }
    val iocMatcher = remember { IocMatcher(context, storage) }
    val shizukuScanner = remember { ShizukuScanner() }
    val apkAnalyzer = remember { ApkAnalyzer(context, iocMatcher) }
    val financialShield = remember { FinancialShield(context, permAuditor, sysAuditor) }
    val bunkerManager = remember { BunkerManager(context, permAuditor, financialShield, shizukuScanner) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var useShizuku by remember { mutableStateOf(shizukuGranted) }
    var isScanning by remember { mutableStateOf(false) }
    var scanSteps by remember { mutableStateOf<List<ScanStep>>(emptyList()) }
    var scanReport by remember { mutableStateOf<ScanReport?>(null) }
    var whitelist by remember { mutableStateOf(storage.getWhitelist()) }
    var history by remember { mutableStateOf(storage.getScanHistorySummaries()) }
    var checklist by remember { mutableStateOf(storage.getChecklist()) }

    var financialStatus by remember { mutableStateOf<FinancialShieldStatus?>(null) }
    var lastBunkerResult by remember { mutableStateOf<BunkerResult?>(null) }

    var apkResult by remember { mutableStateOf<ApkAnalysisResult?>(null) }
    var isAnalyzingApk by remember { mutableStateOf(false) }

    LaunchedEffect(shizukuGranted) {
        if (shizukuGranted) {
            useShizuku = true
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        financialStatus = withContext(Dispatchers.IO) {
            financialShield.runPreTransactionCheck(whitelist)
        }
    }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isAnalyzingApk = true
                apkResult = withContext(Dispatchers.IO) { apkAnalyzer.analyzeUri(uri) }
                isAnalyzingApk = false
            }
        }
    }

    val iocImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    try {
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()?.use { it.readText() } ?: return@withContext "Archivo vacío"
                        val (p, h) = storage.importCustomIocJson(text)
                        "IoCs importados: +$p paquetes, +$h hashes SHA-256"
                    } catch (e: Exception) {
                        "Error al leer JSON: ${e.message}"
                    }
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    val exportReportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        val json = storage.exportReportAsJson(scanReport)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
                Toast.makeText(
                    context,
                    if (ok) "Reporte JSON exportado en local" else "No se pudo exportar el reporte",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun runFullScan() {
        if (isScanning) return
        scope.launch {
            isScanning = true
            val steps = mutableListOf(
                ScanStep("1. Auditando permisos críticos y apps ocultas..."),
                ScanStep("2. Verificando integridad del sistema (CA, ADB, VPN)..."),
                ScanStep("3. Cruzando paquetes con base IoC offline..."),
                ScanStep("4. Inspección profunda con Shizuku...")
            )
            scanSteps = steps.toList()

            val (pkgCount, permFindings) = withContext(Dispatchers.IO) {
                permAuditor.audit(whitelist)
            }
            steps[0] = steps[0].copy(completed = true, detail = "$pkgCount paquetes revisados")
            scanSteps = steps.toList()

            val sysFindings = withContext(Dispatchers.IO) { sysAuditor.audit() }
            steps[1] = steps[1].copy(completed = true, detail = "${sysFindings.size} hallazgo(s)")
            scanSteps = steps.toList()

            val allPkgs = withContext(Dispatchers.IO) { permAuditor.getInstalledPackagesSafe() }
            val iocFindings = withContext(Dispatchers.IO) { iocMatcher.scanPackages(allPkgs, whitelist) }
            steps[2] = steps[2].copy(completed = true, detail = "${iocFindings.size} coincidencia(s)")
            scanSteps = steps.toList()

            var shizukuRes = ShizukuScanner.DeepScanResult(false, 0, 0, emptyList())
            if (useShizuku && shizukuGranted) {
                shizukuRes = withContext(Dispatchers.IO) { shizukuScanner.performDeepScan() }
                steps[3] = steps[3].copy(
                    completed = true,
                    detail = "${shizukuRes.processCount} procesos / ${shizukuRes.activeSocketCount} sockets"
                )
            } else {
                steps[3] = steps[3].copy(completed = true, detail = "Omitido (Shizuku inactivo)")
            }
            scanSteps = steps.toList()

            val allFindings = (iocFindings + permFindings + sysFindings + shizukuRes.findings)
                .sortedByDescending { it.severity.weight }

            val penalty = allFindings.sumOf { it.severity.weight }
            val score = (100 - penalty).coerceIn(0, 100)

            val report = ScanReport(
                timestampMillis = System.currentTimeMillis(),
                score = score,
                shizukuUsed = shizukuRes.available,
                totalPackagesScanned = pkgCount,
                findings = allFindings,
                shizukuProcessCount = shizukuRes.processCount,
                shizukuSocketCount = shizukuRes.activeSocketCount
            )
            scanReport = report
            storage.saveScanSummary(report)
            history = storage.getScanHistorySummaries()
            financialStatus = withContext(Dispatchers.IO) {
                financialShield.runPreTransactionCheck(whitelist)
            }
            isScanning = false
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .statusBarsPadding()
            .navigationBarsPadding(),
        containerColor = BgDark,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Emerald.copy(alpha = 0.16f))
                            .border(1.dp, Emerald.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = Emerald)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "VaultGuard Offline",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = "100% Sin Internet • Tiempo Real",
                            color = Emerald,
                            fontSize = 11.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (shizukuGranted) Emerald.copy(alpha = 0.15f) else SurfaceCard)
                        .border(
                            1.dp,
                            if (shizukuGranted) Emerald else BorderSubtle,
                            RoundedCornerShape(20.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (shizukuGranted) "Shizuku OK" else "Modo Local",
                        color = if (shizukuGranted) Emerald else TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = SurfaceDark) {
                val tabs = listOf(
                    Triple("Escáner", Icons.Default.Security, 0),
                    Triple("Búnker", Icons.Default.AccountBalance, 1),
                    Triple("APK/Hash", Icons.Default.FolderOpen, 2),
                    Triple("Bóveda", Icons.Default.Lock, 3)
                )
                tabs.forEach { (label, icon, idx) ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Emerald,
                            selectedTextColor = Emerald,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted,
                            indicatorColor = Emerald.copy(alpha = 0.15f)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> ScannerScreen(
                    report = scanReport,
                    isScanning = isScanning,
                    steps = scanSteps,
                    shizukuAlive = shizukuAlive,
                    shizukuGranted = shizukuGranted,
                    useShizuku = useShizuku,
                    onToggleShizuku = { checked ->
                        if (checked && !shizukuGranted) {
                            if (shizukuAlive) {
                                shizukuScanner.requestPermission()
                            } else {
                                Toast.makeText(
                                    context,
                                    "Inicia el servicio de Shizuku primero para activar Modo Profundo.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        } else {
                            useShizuku = checked
                        }
                    },
                    onStartScan = { runFullScan() },
                    onOpenAppSettings = { pkg -> openAppDetails(context, pkg) },
                    onWhitelist = { pkg ->
                        storage.addToWhitelist(pkg)
                        whitelist = storage.getWhitelist()
                        Toast.makeText(context, "$pkg agregado a lista blanca", Toast.LENGTH_SHORT).show()
                        runFullScan()
                    }
                )

                1 -> FinancialBunkerScreen(
                    status = financialStatus,
                    bunkerResult = lastBunkerResult,
                    shizukuGranted = shizukuGranted,
                    onActivateBunker = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                bunkerManager.activateBunkerMode(whitelist)
                            }
                            lastBunkerResult = res
                            financialStatus = res.shieldStatus
                            Toast.makeText(
                                context,
                                "Modo Búnker ejecutado: Portapapeles limpio",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onClearClipboard = {
                        val cleared = financialShield.clearClipboardAntiClipper()
                        Toast.makeText(
                            context,
                            if (cleared) "Portapapeles borrado (anti-clipper)" else "No se pudo limpiar",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onRefresh = {
                        scope.launch {
                            financialStatus = withContext(Dispatchers.IO) {
                                financialShield.runPreTransactionCheck(whitelist)
                            }
                        }
                    },
                    onLaunchApp = { pkg ->
                        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
                        if (intent != null) {
                            context.startActivity(intent)
                        } else {
                            Toast.makeText(context, "No se pudo abrir $pkg", Toast.LENGTH_SHORT).show()
                        }
                    }
                )

                2 -> ApkAnalyzerScreen(
                    result = apkResult,
                    isAnalyzing = isAnalyzingApk,
                    onPickApk = { apkPickerLauncher.launch(arrayOf("*/*")) },
                    onCopyHash = { hash ->
                        copyToClipboard(context, "SHA-256", hash)
                        Toast.makeText(context, "SHA-256 copiado al portapapeles", Toast.LENGTH_SHORT).show()
                    }
                )

                3 -> VaultScreen(
                    whitelist = whitelist.toList().sorted(),
                    history = history,
                    checklist = checklist,
                    onRemoveWhitelist = { pkg ->
                        storage.removeFromWhitelist(pkg)
                        whitelist = storage.getWhitelist()
                    },
                    onToggleChecklist = { id, checked ->
                        storage.toggleChecklist(id, checked)
                        checklist = storage.getChecklist()
                    },
                    onImportIoc = { iocImportLauncher.launch(arrayOf("application/json", "*/*")) },
                    onExportReport = {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        exportReportLauncher.launch("VaultGuard_Report_$stamp.json")
                    }
                )
            }
        }
    }
}

@Composable
private fun ScannerScreen(
    report: ScanReport?,
    isScanning: Boolean,
    steps: List<ScanStep>,
    shizukuAlive: Boolean,
    shizukuGranted: Boolean,
    useShizuku: Boolean,
    onToggleShizuku: (Boolean) -> Unit,
    onStartScan: () -> Unit,
    onOpenAppSettings: (String) -> Unit,
    onWhitelist: (String) -> Unit
) {
    val scoreColor = when {
        report == null -> Sky
        report.score >= 85 -> Emerald
        report.score >= 60 -> Amber
        else -> Crimson
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    report == null -> "Listo para auditar"
                                    report.score >= 85 -> "Dispositivo Seguro"
                                    report.score >= 60 -> "Revisar Permisos"
                                    else -> "Riesgo Detectado"
                                },
                                color = scoreColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp
                            )
                            Text(
                                text = if (report != null) {
                                    "Paquetes analizados: ${report.totalPackagesScanned} • Hallazgos: ${report.findings.size}"
                                } else {
                                    "Escaneo real en tiempo real sin conexión a internet."
                                },
                                color = TextMuted,
                                fontSize = 12.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(scoreColor.copy(alpha = 0.15f))
                                .border(2.dp, scoreColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = report?.score?.toString() ?: "--",
                                color = scoreColor,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(BgDark)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Terminal, contentDescription = null, tint = Sky, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("Modo Profundo (Shizuku)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = when {
                                        shizukuGranted -> "Conectado: procesos y puertos activos"
                                        shizukuAlive -> "Shizuku activo (toca para dar permiso)"
                                        else -> "Opcional: inspecciona procesos/sockets"
                                    },
                                    color = TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Switch(
                            checked = useShizuku && shizukuGranted,
                            onCheckedChange = onToggleShizuku,
                            colors = SwitchDefaults.colors(checkedThumbColor = BgDark, checkedTrackColor = Emerald)
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Button(
                        onClick = onStartScan,
                        enabled = !isScanning,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = BgDark),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = BgDark, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Auditando dispositivo...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Security, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Iniciar Auditoría Real", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (steps.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Progreso de Motores", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        steps.forEach { step ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (step.completed) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = if (step.completed) Emerald else Amber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(step.name, color = TextPrimary, fontSize = 12.sp)
                                    if (step.detail.isNotEmpty()) {
                                        Text(step.detail, color = TextMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (report != null) {
            item {
                Text(
                    text = "Hallazgos Detectados (${report.findings.size})",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            if (report.findings.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Emerald.copy(alpha = 0.12f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, Emerald.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    ) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = Emerald)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "No se detectaron amenazas, permisos abusivos ni indicadores de spyware fuera de tu lista blanca.",
                                color = TextPrimary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            } else {
                items(report.findings, key = { it.id }) { finding ->
                    FindingCard(
                        finding = finding,
                        onOpenSettings = { finding.packageName?.let(onOpenAppSettings) },
                        onWhitelist = { finding.packageName?.let(onWhitelist) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FindingCard(
    finding: AuditFinding,
    onOpenSettings: () -> Unit,
    onWhitelist: () -> Unit
) {
    val accent = when (finding.severity) {
        Severity.CRITICAL -> Crimson
        Severity.WARNING -> Amber
        Severity.INFO -> Sky
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${finding.severity.label.uppercase()} • ${finding.category.label}",
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(finding.title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            if (!finding.packageName.isNullOrBlank()) {
                Text(
                    text = "${finding.appName ?: ""} (${finding.packageName})",
                    color = Sky,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(finding.reason, color = TextPrimary, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Text("Acción: ${finding.recommendation}", color = TextMuted, fontSize = 11.sp)

            if (finding.packageName != null) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ajustes", fontSize = 12.sp)
                    }
                    if (finding.canWhitelist) {
                        OutlinedButton(
                            onClick = onWhitelist,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Confiable", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinancialBunkerScreen(
    status: FinancialShieldStatus?,
    bunkerResult: BunkerResult?,
    shizukuGranted: Boolean,
    onActivateBunker: () -> Unit,
    onClearClipboard: () -> Unit,
    onRefresh: () -> Unit,
    onLaunchApp: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, Emerald.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Modo Búnker Pre-Transacción", color = Emerald, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Antes de abrir tus bancas, Binance o apps de compras: limpia el portapapeles anti-clipper, verifica el entorno y (si Shizuku está activo) revoca overlays de apps no confiables.",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onActivateBunker,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = BgDark),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (shizukuGranted) "Activar Búnker Completo (Shizuku)" else "Activar Búnker Preventivo",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onClearClipboard, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Limpiar Portapapeles", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = onRefresh, modifier = Modifier.weight(1f)) {
                            Text("Re-verificar", fontSize = 11.sp)
                        }
                    }

                    if (bunkerResult != null) {
                        Spacer(Modifier.height(10.dp))
                        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(bunkerResult.timestampMillis))
                        Text(
                            text = "Último Búnker ($timeStr): Portapapeles borrado • Overlays revocados: ${bunkerResult.overlaysRevokedCount}",
                            color = Sky,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        if (status != null) {
            item {
                Text("Estado del Entorno Financiero", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            items(status.checks) { check ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (check.isSafe) Icons.Default.GppGood else Icons.Default.GppBad,
                            contentDescription = null,
                            tint = if (check.isSafe) Emerald else Crimson
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(check.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(check.detail, color = TextMuted, fontSize = 11.sp)
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Apps Financieras y de Compras Detectadas (${status.installedFinancialApps.size})",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            if (status.installedFinancialApps.isEmpty()) {
                item {
                    Text(
                        "No se detectaron apps del catálogo financiero en este dispositivo.",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
            } else {
                items(status.installedFinancialApps) { app ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                            .clickable { onLaunchApp(app.packageName) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("${app.category} • ${app.packageName}", color = TextMuted, fontSize = 11.sp)
                            }
                            Text("Abrir >", color = Emerald, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApkAnalyzerScreen(
    result: ApkAnalysisResult?,
    isAnalyzing: Boolean,
    onPickApk: () -> Unit,
    onCopyHash: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Analizador de APKs y SHA-256", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Inspecciona cualquier archivo .apk antes de instalarlo: extrae sus permisos peligrosos, certificado de firma y huella SHA-256 real en local.",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onPickApk,
                        enabled = !isAnalyzing,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Sky, contentColor = BgDark),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = BgDark, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Calculando SHA-256 y permisos...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Seleccionar Archivo APK", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (result != null) {
            val riskColor = when (result.riskLevel) {
                Severity.CRITICAL -> Crimson
                Severity.WARNING -> Amber
                Severity.INFO -> Emerald
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, riskColor.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = when (result.riskLevel) {
                                    Severity.CRITICAL -> Icons.Default.GppBad
                                    Severity.WARNING -> Icons.Default.GppMaybe
                                    Severity.INFO -> Icons.Default.GppGood
                                },
                                contentDescription = null,
                                tint = riskColor
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Nivel de riesgo: ${result.riskLevel.label}",
                                color = riskColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                        if (result.isIocMatch) {
                            Text("ALERTA: Coincide con tu base local de Spyware/IoC.", color = Crimson, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Text("Archivo: ${result.fileName}", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("App: ${result.appLabel} (v${result.versionName})", color = TextMuted, fontSize = 12.sp)
                        Text("Paquete: ${result.packageName}", color = Sky, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        Text("Tamaño: ${result.fileSizeBytes / 1024} KB", color = TextMuted, fontSize = 12.sp)

                        HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))

                        Text("SHA-256 (copia para verificar en VirusTotal):", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(result.sha256, color = Emerald, fontSize = 11.sp, fontFamily = FontFamily.Monospace)

                        OutlinedButton(
                            onClick = { onCopyHash(result.sha256) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copiar SHA-256")
                        }

                        Text("Firma del certificado:", color = TextMuted, fontSize = 11.sp)
                        Text(result.certSha256, color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)

                        HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))

                        Text(
                            "Permisos críticos solicitados (${result.dangerousPermissions.size}):",
                            color = if (result.dangerousPermissions.isNotEmpty()) Amber else Emerald,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        if (result.dangerousPermissions.isEmpty()) {
                            Text("Ningún permiso de alto riesgo detectado.", color = TextMuted, fontSize = 12.sp)
                        } else {
                            result.dangerousPermissions.forEach { p ->
                                Text("• ${p.substringAfterLast('.')}", color = TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultScreen(
    whitelist: List<String>,
    history: List<String>,
    checklist: List<ChecklistItem>,
    onRemoveWhitelist: (String) -> Unit,
    onToggleChecklist: (String, Boolean) -> Unit,
    onImportIoc: () -> Unit,
    onExportReport: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Base IoC Offline y Reportes", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onImportIoc, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Importar IoC", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = onExportReport, modifier = Modifier.weight(1f)) {
                            Text("Exportar JSON", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Text("Checklist Anti-Fraude y Robo de Identidad", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        items(checklist, key = { it.id }) { item ->
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = item.checked,
                        onCheckedChange = { onToggleChecklist(item.id, it) },
                        colors = CheckboxDefaults.colors(checkedColor = Emerald, checkmarkColor = BgDark)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(item.description, color = TextMuted, fontSize = 11.sp)
                    }
                }
            }
        }

        item {
            Text("Lista Blanca Confiable (${whitelist.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        if (whitelist.isEmpty()) {
            item {
                Text("Aún no hay apps en lista blanca.", color = TextMuted, fontSize = 12.sp)
            }
        } else {
            items(whitelist) { pkg ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceCard)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        pkg,
                        color = Sky,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Quitar",
                        color = Crimson,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onRemoveWhitelist(pkg) }
                    )
                }
            }
        }

        item {
            Text("Historial de Auditorías (${history.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        if (history.isEmpty()) {
            item {
                Text("Ejecuta tu primera auditoría para guardar historial local.", color = TextMuted, fontSize = 12.sp)
            }
        } else {
            items(history) { entry ->
                Text("• $entry", color = TextMuted, fontSize = 11.sp)
            }
        }
    }
}

private fun openAppDetails(context: Context, packageName: String) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
    context.startActivity(intent)
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
