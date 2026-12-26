package org.gobovr.classicdroid

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import rikka.shizuku.Shizuku

private const val APP_UPDATE_ID = "app-update"

class MainActivity : ComponentActivity() {
    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == ShizukuInstaller.REQUEST_CODE) {
            val ok = grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED
            InstallEvents.emit(InstallEvent.Done(
                ok,
                if (ok) "Shizuku access granted. Press Install again." else "Shizuku access denied. The normal installer will be used."
            ))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        try { Shizuku.addRequestPermissionResultListener(shizukuListener) } catch (_: Throwable) {}
        setContent {
            ClassicDroidApp(this)
        }
    }

    override fun onDestroy() {
        try { Shizuku.removeRequestPermissionResultListener(shizukuListener) } catch (_: Throwable) {}
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ClassicDroidApp(activity: ComponentActivity) {
    val context = activity.applicationContext
    val repo = remember { Repo(context) }
    val downloader = remember { Downloader(context) }
    val installer = remember { ApkInstaller(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var catalog by remember { mutableStateOf(Catalog()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var activeId by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(0) }
    var portFilter by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(0) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var repoUrl by remember { mutableStateOf(repo.repoUrl) }
    var shizukuOn by remember { mutableStateOf(repo.shizukuEnabled) }
    var themeMode by remember { mutableStateOf(repo.theme) }
    var expandedToolId by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedGuideId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<ImportTarget?>(null) }
    var settingsTick by remember { mutableStateOf(0) }
    var pendingUninstall by remember { mutableStateOf<Pair<Game, InstalledAppInfo>?>(null) }
    var installed by remember { mutableStateOf<Map<String, InstalledAppInfo>>(emptyMap()) }
    var installedTick by remember { mutableStateOf(0) }
    var appUpdate by remember { mutableStateOf<AppUpdate?>(null) }
    val updater = remember { AppUpdater(context) }
    val installedApps = remember { InstalledApps(context) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) installedTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val dark = when (themeMode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF81C784),
        secondary = Color(0xFFAED581),
        background = Color(0xFF11140F),
        surface = Color(0xFF11140F),
        surfaceVariant = Color(0xFF23281F),
    ) else lightColorScheme(
        primary = Color(0xFF2E7D32),
        secondary = Color(0xFF558B2F),
        background = Color(0xFFFFFBF5),
        surface = Color(0xFFFFFBF5),
    )

    MaterialTheme(colorScheme = scheme) {
        LaunchedEffect(Unit) {
            catalog = repo.loadCachedOrBundled()
            loading = false
            try { catalog = repo.refresh() } catch (_: Throwable) {}
        }

        // Silent app update check on launch; never a dialog.
        LaunchedEffect(Unit) {
            try { appUpdate = updater.check() } catch (_: Throwable) {}
        }

        // Re-scan installed games when the catalog changes, after actions, or on resume.
        LaunchedEffect(catalog, installedTick) {
            installed = withContext(Dispatchers.IO) { installedApps.scan(catalog) }
        }

        LaunchedEffect(Unit) {
            InstallEvents.flow.collect { ev ->
                val wasAppUpdate = activeId == APP_UPDATE_ID
                busy = false
                status = ""
                progress = 0f
                activeId = null
                settingsTick++
                installedTick++
                if (ev is InstallEvent.Done) {
                    if (ev.ok && wasAppUpdate) appUpdate = null
                    snackbar.showSnackbar(ev.message)
                }
            }
        }

        fun refresh() {
            scope.launch {
                loading = true
                try {
                    catalog = repo.refresh()
                    snackbar.showSnackbar("Catalog updated (${catalog.games.size} games)")
                } catch (t: Throwable) {
                    snackbar.showSnackbar("Could not load the catalog: ${t.message ?: "network error"}")
                }
                loading = false
            }
            scope.launch {
                try { appUpdate = updater.check() } catch (_: Throwable) {}
            }
        }

        fun report(t: Throwable) {
            scope.launch {
                snackbar.showSnackbar(
                    t.message ?: "Something went wrong",
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
            }
        }

        fun prepareInstaller(): Boolean {
            if (!activity.packageManager.canRequestPackageInstalls()) {
                scope.launch {
                    snackbar.showSnackbar("Allow ClassicDroid to install apps, then try again.")
                    try {
                        activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${activity.packageName}")))
                    } catch (_: Throwable) {}
                }
                return false
            }
            if (repo.shizukuEnabled && ShizukuInstaller.binderAlive() && !ShizukuInstaller.permitted()) {
                ShizukuInstaller.requestPermission()
                scope.launch { snackbar.showSnackbar("Allow Shizuku access, then try again.") }
                return false
            }
            return true
        }

        suspend fun installVerified(set: InstallSet) {
            val useShizuku = repo.shizukuEnabled && ShizukuInstaller.binderAlive()
            status = if (useShizuku) "Installing with Shizuku..." else "Opening the Android installer..."
            if (useShizuku) {
                val ok = ShizukuInstaller.install(context, set)
                if (ok) {
                    busy = false
                    status = ""
                    progress = 0f
                    activeId = null
                    InstallEvents.emit(InstallEvent.Done(true, "Installed with Shizuku" + if (set.obbNote.isNotBlank()) ". ${set.obbNote}" else ""))
                }
            } else {
                installer.install(set)
                status = "Confirm the install in the Android dialog..."
                activeId = null
                if (set.obbNote.isNotBlank()) scope.launch { snackbar.showSnackbar(set.obbNote, withDismissAction = true, duration = SnackbarDuration.Long) }
            }
        }

        fun startInstall(game: Game, ver: GameVersion) {
            if (busy) return
            val saveOnlyHint = game.compatibility.status == "needs_arm32_revive" || game.compatibility.status == "not_arm64"
            if (!saveOnlyHint && !prepareInstaller()) return
            busy = true
            progress = 0f
            activeId = game.id
            scope.launch {
                try {
                    status = "Downloading ${game.title} ${ver.version}..."
                    val file = downloader.download(game, ver) { done, total ->
                        progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                    }
                    status = "Checking SHA-256, package, version and ABI..."
                    val set = downloader.prepare(game, ver, file)
                    downloader.validate(downloader.importTarget(game, ver).expectation(), set)
                    if (!downloader.isRunnableOnDevice(set)) {
                        busy = false
                        status = ""
                        progress = 0f
                        activeId = null
                        settingsTick++
                        val why = if (game.compatibility.status == "needs_arm32_revive") {
                            "This is the 32-bit original for arm32-revive."
                        } else {
                            "This APK has only 32-bit native code."
                        }
                        snackbar.showSnackbar(
                            "Downloaded and verified ${file.name}. $why The S25 Ultra cannot install it directly. It is saved in the app downloads folder.",
                            withDismissAction = true,
                            duration = SnackbarDuration.Long,
                        )
                        return@launch
                    }
                    settingsTick++
                    if (saveOnlyHint && !prepareInstaller()) {
                        busy = false
                        status = ""
                        progress = 0f
                        activeId = null
                        return@launch
                    }
                    installVerified(set)
                } catch (t: Throwable) {
                    busy = false
                    status = ""
                    progress = 0f
                    activeId = null
                    report(t)
                }
            }
        }

        fun startToolInstall(tool: CatalogTool, out: ToolOutput) {
            if (busy) return
            if (out.url.isBlank()) {
                report(IllegalStateException("This build has no download link yet."))
                return
            }
            if (!prepareInstaller()) return
            busy = true
            progress = 0f
            activeId = tool.id
            scope.launch {
                try {
                    val game = Game(
                        id = tool.id,
                        title = tool.name,
                        `package` = out.`package`,
                        compatibility = Compatibility(status = "works"),
                    )
                    val ver = GameVersion(
                        version = out.version,
                        packageName = out.`package`,
                        versionCode = out.versionCode,
                        file = out.file,
                        url = out.url,
                        sha256 = out.sha256,
                        size = out.size,
                        kind = "apk",
                        abis = out.abis,
                        minSdk = out.minSdk,
                        targetSdk = out.targetSdk,
                        verified = true,
                        note = out.note,
                    )
                    status = "Downloading ${tool.name} ${out.version}..."
                    val file = downloader.download(game, ver) { done, total ->
                        progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                    }
                    status = "Checking SHA-256, package, version and ABI..."
                    val set = downloader.prepare(game, ver, file)
                    downloader.validate(downloader.importTarget(tool, out).expectation(), set)
                    if (!downloader.isRunnableOnDevice(set)) {
                        busy = false
                        status = ""
                        progress = 0f
                        activeId = null
                        settingsTick++
                        snackbar.showSnackbar(
                            "Downloaded and verified ${file.name}. It has only 32-bit code, so this phone cannot install it. It is saved in the app downloads folder.",
                            withDismissAction = true,
                            duration = SnackbarDuration.Long,
                        )
                        return@launch
                    }
                    settingsTick++
                    installVerified(set)
                } catch (t: Throwable) {
                    busy = false
                    status = ""
                    progress = 0f
                    activeId = null
                    report(t)
                }
            }
        }

        fun startImport(target: ImportTarget, uri: Uri) {
            if (busy) return
            busy = true
            progress = 0f
            activeId = target.id
            scope.launch {
                try {
                    status = "Copying ${target.fileName}..."
                    val file = downloader.importFromUri(uri, target) { done, total ->
                        progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                    }
                    status = "Checking SHA-256, package, version and ABI..."
                    val set = downloader.prepareImported(target, file)
                    downloader.validate(target.expectation(), set)
                    if (!downloader.isRunnableOnDevice(set)) {
                        busy = false
                        status = ""
                        progress = 0f
                        activeId = null
                        settingsTick++
                        snackbar.showSnackbar(
                            "Imported and verified ${file.name}. It has only 32-bit code, so this phone cannot install it. It is saved in the app downloads folder.",
                            withDismissAction = true,
                            duration = SnackbarDuration.Long,
                        )
                        return@launch
                    }
                    settingsTick++
                    if (!prepareInstaller()) {
                        busy = false
                        status = ""
                        progress = 0f
                        activeId = null
                        return@launch
                    }
                    installVerified(set)
                } catch (t: Throwable) {
                    busy = false
                    status = ""
                    progress = 0f
                    activeId = null
                    report(t)
                }
            }
        }

        fun startAppUpdate(update: AppUpdate) {
            if (busy) return
            if (!prepareInstaller()) return
            busy = true
            progress = 0f
            activeId = APP_UPDATE_ID
            scope.launch {
                try {
                    status = "Downloading ClassicDroid ${update.versionName}..."
                    val file = updater.download(update) { done, total ->
                        progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                    }
                    status = "Checking SHA-256 and version..."
                    val set = InstallSet(APP_UPDATE_ID, update.versionName, "apk", listOf(file))
                    installVerified(set)
                } catch (t: Throwable) {
                    busy = false
                    status = ""
                    progress = 0f
                    activeId = null
                    report(t)
                }
            }
        }

        val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val target = pendingImport
            pendingImport = null
            if (uri != null && target != null) startImport(target, uri)
        }

        val uninstallLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            installedTick++
        }

        fun openInstalled(info: InstalledAppInfo) {
            val pm = context.packageManager
            val intent = pm.getLaunchIntentForPackage(info.packageName)
                ?: pm.getLeanbackLaunchIntentForPackage(info.packageName)
            if (intent == null) {
                scope.launch { snackbar.showSnackbar("No launch screen found for ${info.packageName}.", withDismissAction = true) }
                return
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
            } catch (t: Throwable) {
                report(t)
            }
        }

        fun launchSystemUninstall(info: InstalledAppInfo) {
            try {
                val intent = Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:${info.packageName}"))
                    .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                uninstallLauncher.launch(intent)
            } catch (t: Throwable) {
                report(t)
            }
        }

        fun performShizukuUninstall(game: Game, info: InstalledAppInfo) {
            if (busy) return
            busy = true
            progress = 0f
            activeId = game.id
            status = "Uninstalling ${game.title}..."
            scope.launch {
                val ok = ShizukuInstaller.uninstall(context, info.packageName)
                if (ok) InstallEvents.emit(InstallEvent.Done(true, "Uninstalled ${game.title}"))
            }
        }

        fun requestUninstall(game: Game, info: InstalledAppInfo) {
            if (busy) return
            val useShizuku = repo.shizukuEnabled && ShizukuInstaller.binderAlive() && ShizukuInstaller.permitted()
            if (useShizuku) {
                pendingUninstall = game to info
            } else {
                launchSystemUninstall(info)
            }
        }

        fun chooseImport(target: ImportTarget) {
            pendingImport = target
            try {
                importLauncher.launch(arrayOf("*/*"))
            } catch (t: Throwable) {
                pendingImport = null
                report(t)
            }
        }

        fun shareFile(file: File) {
            try {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.android.package-archive"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                activity.startActivity(Intent.createChooser(send, "Share APK"))
            } catch (t: Throwable) {
                report(t)
            }
        }

        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = { Text(if (selectedId == null) "ClassicDroid" else "Game details") },
                    navigationIcon = {
                        if (selectedId != null) {
                            IconButton(onClick = { selectedId = null }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        if (selectedId == null) {
                            IconButton(onClick = { refresh() }, enabled = !busy) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh catalog and check for app update")
                            }
                        }
                        IconButton(onClick = {
                            repoUrl = repo.repoUrl
                            shizukuOn = repo.shizukuEnabled
                            settingsTick++
                            showSettings = true
                        }) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings")
                        }
                    },
                )
            },
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                val game = catalog.games.firstOrNull { it.id == selectedId }
                if (game != null) {
                    val working = busy && activeId == game.id
                    val installedInfo = installedApps.installedFor(game, installed)
                    GameDetail(
                        game = game,
                        busy = busy,
                        working = working,
                        status = status,
                        progress = progress,
                        installed = installedInfo,
                        onInstall = { ver -> startInstall(game, ver) },
                        onReinstall = { ver -> startInstall(game, ver) },
                        onUninstall = { installedInfo?.let { info -> requestUninstall(game, info) } },
                        onImport = { ver -> chooseImport(downloader.importTarget(game, ver)) },
                    )
                } else {
                    Column(Modifier.fillMaxSize()) {
                        appUpdate?.let { update ->
                            UpdateCard(
                                update = update,
                                installedVersion = BuildConfig.VERSION_NAME,
                                busy = busy,
                                working = busy && activeId == APP_UPDATE_ID,
                                status = status,
                                progress = progress,
                                onUpdate = { startAppUpdate(update) },
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = tab == 0,
                                onClick = { tab = 0; query = "" },
                                label = { Text("Games") },
                            )
                            FilterChip(
                                selected = tab == 1,
                                onClick = { tab = 1; query = "" },
                                label = { Text("Tools & guides") },
                            )
                        }
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                            singleLine = true,
                            label = { Text(if (tab == 0) "Search games" else "Search tools & guides") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        )
                        if (tab == 0) {
                            FlowRow(
                                Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                FilterChip(selected = category == 0, onClick = { category = 0 }, label = { Text("All") })
                                for (c in 1..3) {
                                    FilterChip(
                                        selected = category == c,
                                        onClick = { category = c },
                                        label = { Text(Badges.categoryShort(c)) },
                                    )
                                }
                            }
                            FlowRow(
                                Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                FilterChip(selected = portFilter.isEmpty(), onClick = { portFilter = "" }, label = { Text("All types") })
                                FilterChip(selected = portFilter == "port", onClick = { portFilter = "port" }, label = { Text("Ports") })
                                FilterChip(selected = portFilter == "original", onClick = { portFilter = "original" }, label = { Text("Originals") })
                            }
                        }
                        if (loading) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        val q = query.trim().lowercase()
                        if (tab == 0) {
                            val allGames = catalog.games.filter { g ->
                                g.availability == "available" && bestVersion(g)?.let { hasDownload(it) } == true
                            }
                            val list = allGames.filter { g ->
                                (category == 0 || g.category == category) &&
                                    (portFilter.isEmpty() || (portFilter == "port" && g.port) || (portFilter == "original" && !g.port)) &&
                                    (q.isEmpty() || g.title.lowercase().contains(q) || g.`package`.lowercase().contains(q) ||
                                        g.engine.lowercase().contains(q) || g.genres.any { it.lowercase().contains(q) })
                            }.sortedWith(compareBy({ it.category }, { it.title.lowercase() }))
                            val grouped = list.groupBy { it.category }.toSortedMap()
                            if (list.isEmpty() && !loading) {
                                Text("No games match.", modifier = Modifier.padding(16.dp))
                            }
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for ((catId, games) in grouped) {
                                    item(key = "header_$catId") {
                                        Text(
                                            Badges.categoryLabel(catId),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                    items(games, key = { it.id }) { g ->
                                        val best = bestVersion(g)
                                        if (best != null && hasDownload(best)) {
                                            val working = busy && activeId == g.id
                                            val installedInfo = installedApps.installedFor(g, installed)
                                            GameCard(
                                                game = g,
                                                best = best,
                                                installed = installedInfo != null,
                                                busy = busy,
                                                working = working,
                                                status = status,
                                                progress = progress,
                                                onOpen = { selectedId = g.id },
                                                onOpenApp = { installedInfo?.let { openInstalled(it) } },
                                                onInstall = { startInstall(g, best) },
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            val tools = catalog.tools.filter { t ->
                                t.output?.url?.isNotBlank() == true &&
                                    (q.isEmpty() || t.name.lowercase().contains(q) || t.summary.lowercase().contains(q) ||
                                        t.note.lowercase().contains(q) || t.license.lowercase().contains(q))
                            }
                            val guides = catalog.guides.filter { gd ->
                                q.isEmpty() || gd.title.lowercase().contains(q) || gd.summary.lowercase().contains(q) ||
                                    gd.needs.any { it.lowercase().contains(q) } || gd.steps.any { it.lowercase().contains(q) } ||
                                    gd.note.lowercase().contains(q)
                            }
                            if (tools.isEmpty() && guides.isEmpty() && !loading) {
                                Text("No tools or guides match.", modifier = Modifier.padding(16.dp))
                            }
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (tools.isNotEmpty()) {
                                    item(key = "tools_header") {
                                        Text("Tools", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                                    }
                                    items(tools, key = { "tool_${it.id}" }) { t ->
                                        val working = busy && activeId == t.id
                                        ToolCard(
                                            tool = t,
                                            busy = busy,
                                            working = working,
                                            status = status,
                                            progress = progress,
                                            expanded = expandedToolId == t.id,
                                            onToggle = { expandedToolId = if (expandedToolId == t.id) null else t.id },
                                            onDownload = t.output?.let { out -> if (out.url.isNotBlank()) ({ startToolInstall(t, out) }) else null },
                                            onImport = t.output?.let { out -> { chooseImport(downloader.importTarget(t, out)) } },
                                        )
                                    }
                                }
                                if (guides.isNotEmpty()) {
                                    item(key = "guides_header") {
                                        Text("Guides", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                                    }
                                    items(guides, key = { "guide_${it.id}" }) { gd ->
                                        GuideCard(
                                            guide = gd,
                                            expanded = expandedGuideId == gd.id,
                                            onToggle = { expandedGuideId = if (expandedGuideId == gd.id) null else gd.id },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        pendingUninstall?.let { (game, info) ->
            AlertDialog(
                onDismissRequest = { pendingUninstall = null },
                title = { Text("Uninstall ${game.title}?") },
                text = { Text("This removes ${info.packageName} and its saved data from this phone.") },
                confirmButton = {
                    TextButton(onClick = {
                        pendingUninstall = null
                        performShizukuUninstall(game, info)
                    }) { Text("Uninstall") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingUninstall = null }) { Text("Cancel") }
                },
            )
        }

        if (showSettings) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                title = { Text("Settings") },
                text = {
                    Column {
                        Text("ClassicDroid ${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        Text("Catalog repo URL (catalog.json)", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = repoUrl,
                            onValueChange = { repoUrl = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Theme", style = MaterialTheme.typography.labelLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            for ((mode, label) in listOf("system" to "System", "light" to "Light", "dark" to "Dark")) {
                                FilterChip(
                                    selected = themeMode == mode,
                                    onClick = { themeMode = mode; repo.theme = mode },
                                    label = { Text(label) },
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Use Shizuku when available", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    if (ShizukuInstaller.binderAlive()) "Shizuku is running on this phone."
                                    else "Shizuku is not installed or not running. The app works without it.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Switch(checked = shizukuOn, onCheckedChange = { shizukuOn = it })
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Downloads folder (app-owned)", style = MaterialTheme.typography.labelLarge)
                        val saved = remember(settingsTick) { downloader.savedFiles() }
                        if (saved.isEmpty()) {
                            Text("No saved APKs yet.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            for (f in saved.take(8)) {
                                val sizeText = if (f.length() >= 1048576) "%.1f MB".format(f.length() / 1048576.0) else "${f.length()} B"
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${f.name} ($sizeText)",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { shareFile(f) }) { Text("Share") }
                                }
                            }
                            if (saved.size > 8) {
                                Text("And ${saved.size - 8} more file(s) in the app downloads folder.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text("Files stay in the app's private downloads folder. Use Share to send one to another app or to arm32-revive.", style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        repo.repoUrl = repoUrl
                        repo.shizukuEnabled = shizukuOn
                        showSettings = false
                        refresh()
                    }) { Text("Save and refresh") }
                },
                dismissButton = {
                    TextButton(onClick = { showSettings = false }) { Text("Cancel") }
                },
            )
        }
    }
}

private fun hasDownload(v: GameVersion): Boolean = !v.localBuild && (
    v.url.isNotBlank() || v.sources.any { s ->
        when (s.type) {
            "apkmirror" -> s.page.isNotBlank()
            "uptodown" -> s.page.isNotBlank()
            "archive" -> s.url.isNotBlank()
            else -> false
        }
    }
)

private fun bestVersion(game: Game): GameVersion? =
    game.versions.firstOrNull { hasDownload(it) } ?: game.versions.firstOrNull { !it.localBuild }

/** The catalog version whose package matches the installed game (for Reinstall). */
private fun versionForPackage(game: Game, packageName: String): GameVersion? {
    val matching = game.versions.filter { it.packageName.ifBlank { game.`package` } == packageName }
    return matching.firstOrNull { hasDownload(it) } ?: matching.firstOrNull()
}

private fun sourceNameForUrl(url: String): String {
    val u = try { java.net.URI(url) } catch (_: Throwable) { return "direct link" }
    val host = (u.host ?: "").lowercase()
    val path = u.path ?: ""
    return when {
        host == "github.com" && path.contains("/releases/download/") -> "GitHub release"
        host == "raw.githubusercontent.com" -> "GitHub raw"
        host == "archive.org" || host.endsWith(".archive.org") -> "archive.org"
        host == "f-droid.org" || host.endsWith(".f-droid.org") -> "F-Droid"
        host.isNotBlank() -> host.removePrefix("www.")
        else -> "direct link"
    }
}

private fun sourceNames(v: GameVersion): List<String> {
    val out = ArrayList<String>()
    if (v.url.isNotBlank()) out.add(sourceNameForUrl(v.url))
    for (s in v.sources) {
        when (s.type) {
            "apkmirror" -> if (s.page.isNotBlank()) out.add("APKMirror")
            "uptodown" -> if (s.page.isNotBlank()) out.add("Uptodown")
            "archive" -> if (s.url.isNotBlank()) out.add("archive.org")
            else -> if (s.type.isNotBlank()) out.add(s.type)
        }
    }
    return out.distinct()
}

private fun sourceText(v: GameVersion): String {
    val names = sourceNames(v)
    return when {
        names.isNotEmpty() -> names.joinToString(", ")
        v.localBuild -> "Import file"
        else -> "No source"
    }
}

private fun catalogSourceText(game: Game): String =
    bestVersion(game)?.let { sourceText(it) } ?: "No source"

@Composable
private fun Tag(text: String, warn: Boolean = false) {
    val bg = if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (warn) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Box(
        Modifier
            .background(bg, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DownloadProgress(status: String, progress: Float) {
    Column(Modifier.fillMaxWidth()) {
        if (progress > 0f) {
            LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (status.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(status, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun UpdateCard(
    update: AppUpdate,
    installedVersion: String,
    busy: Boolean,
    working: Boolean,
    status: String,
    progress: Float,
    onUpdate: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "ClassicDroid ${update.versionName} is available",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Installed ${installedVersion}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.defaultMinSize(minWidth = 8.dp))
                Button(
                    onClick = onUpdate,
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Update", maxLines = 1)
                }
            }
            if (working) {
                Spacer(Modifier.height(8.dp))
                DownloadProgress(status, progress)
            }
        }
    }
}

@Composable
private fun GameCard(
    game: Game,
    best: GameVersion,
    installed: Boolean,
    busy: Boolean,
    working: Boolean,
    status: String,
    progress: Float,
    onOpen: () -> Unit,
    onOpenApp: () -> Unit,
    onInstall: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    game.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.defaultMinSize(minWidth = 8.dp))
                Tag(if (game.port) "Port" else "Original")
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Source: ${sourceText(best)} · v${best.version}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.defaultMinSize(minWidth = 8.dp))
                Button(
                    onClick = if (installed) onOpenApp else onInstall,
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(if (installed) "Open" else "Download and install", maxLines = 1)
                }
            }
            if (working) {
                Spacer(Modifier.height(8.dp))
                DownloadProgress(status, progress)
            }
        }
    }
}

@Composable
private fun GameDetail(
    game: Game,
    busy: Boolean,
    working: Boolean,
    status: String,
    progress: Float,
    installed: InstalledAppInfo?,
    onInstall: (GameVersion) -> Unit,
    onReinstall: (GameVersion) -> Unit,
    onUninstall: () -> Unit,
    onImport: (GameVersion) -> Unit,
) {
    val best = bestVersion(game)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                game.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.defaultMinSize(minWidth = 8.dp))
            Tag(if (game.port) "Port" else "Original")
        }
        Spacer(Modifier.height(4.dp))
        Text("Source: ${catalogSourceText(game)}", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(4.dp))
        Text(Badges.compatLabel(game.compatibility.status), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        if (working) {
            Spacer(Modifier.height(10.dp))
            DownloadProgress(status, progress)
        }
        installed?.let { info ->
            val reinstallVer = versionForPackage(game, info.packageName) ?: best
            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Installed on this phone",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Tag("Installed")
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${info.packageName} · v${info.versionName} (vc ${info.versionCode})",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    if (reinstallVer != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Reinstall downloads ${reinstallVer.version} again, checks it, and installs over this copy.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { if (reinstallVer != null) onReinstall(reinstallVer) },
                            enabled = !busy && reinstallVer != null && hasDownload(reinstallVer),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Reinstall")
                        }
                        OutlinedButton(
                            onClick = onUninstall,
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Uninstall")
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (best == null) {
            Text("No download available.", style = MaterialTheme.typography.bodyMedium)
        } else {
            VersionActionCard(game, best, featured = true, busy = busy, onInstall = { onInstall(best) }, onImport = { onImport(best) })
        }
        val older = if (best == null) emptyList() else game.versions.filter { it !== best }
        if (older.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Older versions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            for (v in older) {
                VersionActionCard(game, v, featured = false, busy = busy, onInstall = { onInstall(v) }, onImport = { onImport(v) })
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("About", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Card(Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
            Column(Modifier.padding(14.dp)) {
                val hasText = game.compatibility.notes.isNotBlank() || game.eraNote.isNotBlank() || game.notes.isNotBlank() ||
                    (game.patch != null && game.patch.recipe != "none" && game.patch.note.isNotBlank())
                if (!hasText) {
                    Text("No extra notes.", style = MaterialTheme.typography.bodySmall)
                } else {
                    if (game.compatibility.notes.isNotBlank()) {
                        Text(game.compatibility.notes, style = MaterialTheme.typography.bodySmall)
                    }
                    if (game.eraNote.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(game.eraNote, style = MaterialTheme.typography.bodySmall)
                    }
                    if (game.notes.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(game.notes, style = MaterialTheme.typography.bodySmall)
                    }
                    if (game.patch != null && game.patch.recipe != "none" && game.patch.note.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(game.patch.note, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (best != null) {
            Spacer(Modifier.height(16.dp))
            Text("File details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Card(Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Package: ${best.packageName.ifBlank { game.`package` }}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    Text("Version: ${best.version}${best.versionCode?.let { " (vc $it)" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                    Text("ABIs: ${best.abis.joinToString(", ").ifEmpty { "none (pure Java)" }} · targetSdk ${best.targetSdk ?: "?"}", style = MaterialTheme.typography.bodySmall)
                    Text("SHA-256: ${best.sha256}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    if (best.note.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(best.note, style = MaterialTheme.typography.bodySmall)
                    }
                    if (game.source.license.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text("License: ${game.source.license}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (game.source.upstream.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Upstream: ${game.source.upstream}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (game.source.downloadPage.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Download page: ${game.source.downloadPage}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun VersionActionCard(
    game: Game,
    v: GameVersion,
    featured: Boolean,
    busy: Boolean,
    onInstall: () -> Unit,
    onImport: () -> Unit,
) {
    val downloadable = hasDownload(v)
    Card(Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Version ${v.version}",
                    style = if (featured) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (v.verified) Tag("SHA-256 checked") else Tag("Unverified", warn = true)
            }
            Spacer(Modifier.height(4.dp))
            Text("Source: ${sourceText(v)}", style = MaterialTheme.typography.bodySmall)
            val kind = if (v.kind == "bundle") "Bundle, ${v.splits} splits" else "Single APK"
            Text("$kind · ${"%.1f".format(v.size / 1048576.0)} MB", style = MaterialTheme.typography.bodySmall)
            Text("ABIs: ${v.abis.joinToString(", ").ifEmpty { "none (pure Java)" }} · targetSdk ${v.targetSdk ?: "?"}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onInstall,
                enabled = !busy && downloadable,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Download and install")
            }
            if (downloadable && v.importFallback) {
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = onImport,
                    enabled = !busy,
                    modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                ) {
                    Text("Import file fallback")
                }
            }
        }
    }
}

@Composable
private fun ToolCard(
    tool: CatalogTool,
    busy: Boolean,
    working: Boolean,
    status: String,
    progress: Float,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDownload: (() -> Unit)?,
    onImport: (() -> Unit)?,
) {
    val uri = LocalUriHandler.current
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tool.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (tool.license.isNotBlank()) {
                    Spacer(Modifier.defaultMinSize(minWidth = 8.dp))
                    Tag(tool.license, warn = tool.license.contains("GPL"))
                }
            }
            if (tool.summary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(tool.summary, style = MaterialTheme.typography.bodySmall, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
            }
            tool.output?.let { out ->
                Spacer(Modifier.height(8.dp))
                Text("Built APK: ${out.file}", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Source: ${if (out.url.isNotBlank()) sourceNameForUrl(out.url) else "No source"} · v${out.version}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.defaultMinSize(minWidth = 8.dp))
                    if (onDownload != null) {
                        Button(
                            onClick = onDownload,
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Download and install", maxLines = 1)
                        }
                    }
                }
                if (onImport != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = onImport,
                        enabled = !busy,
                        modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                    ) {
                        Text("Import file fallback")
                    }
                }
                if (working) {
                    Spacer(Modifier.height(8.dp))
                    DownloadProgress(status, progress)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(if (expanded) "Hide details" else "Show details", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                if (tool.url.isNotBlank()) {
                    TextButton(onClick = { try { uri.openUri(tool.url) } catch (_: Throwable) {} }) {
                        Text("Open tool page")
                    }
                }
                if (tool.note.isNotBlank()) Text(tool.note, style = MaterialTheme.typography.bodySmall)
                tool.output?.let { out ->
                    Spacer(Modifier.height(8.dp))
                    Text("Package: ${out.`package`} · Version ${out.version}${out.versionCode?.let { " (vc $it)" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                    Text("ABIs: ${out.abis.joinToString(", ").ifEmpty { "none (pure Java)" }} · minSdk ${out.minSdk ?: "?"} · targetSdk ${out.targetSdk ?: "?"}", style = MaterialTheme.typography.bodySmall)
                    Text("Size: ${out.size} bytes", style = MaterialTheme.typography.bodySmall)
                    Text("SHA-256: ${out.sha256}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    if (out.signer.isNotBlank()) Text("Signed by: ${out.signer}", style = MaterialTheme.typography.bodySmall)
                    if (out.note.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(out.note, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideCard(
    guide: CatalogGuide,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val uri = LocalUriHandler.current
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(guide.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Spacer(Modifier.defaultMinSize(minWidth = 8.dp))
                Tag("Guide")
            }
            if (guide.summary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(guide.summary, style = MaterialTheme.typography.bodySmall, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Text(if (expanded) "Hide guide" else "Show guide", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            if (expanded) {
                if (guide.needs.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("What you need", style = MaterialTheme.typography.labelLarge)
                    for (n in guide.needs) Text("- $n", style = MaterialTheme.typography.bodySmall)
                }
                if (guide.steps.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Steps", style = MaterialTheme.typography.labelLarge)
                    guide.steps.forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodySmall) }
                }
                if (guide.note.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(guide.note, style = MaterialTheme.typography.bodySmall)
                }
                if (guide.url.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { try { uri.openUri(guide.url) } catch (_: Throwable) {} }) {
                        Text("Open guide page")
                    }
                }
            }
        }
    }
}
