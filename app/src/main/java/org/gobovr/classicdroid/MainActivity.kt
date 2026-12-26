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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.AssistChip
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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.launch
import java.io.File
import rikka.shizuku.Shizuku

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
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(0) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var repoUrl by remember { mutableStateOf(repo.repoUrl) }
    var shizukuOn by remember { mutableStateOf(repo.shizukuEnabled) }
    var bundledNotice by remember { mutableStateOf(false) }
    var themeMode by remember { mutableStateOf(repo.theme) }
    var genre by rememberSaveable { mutableStateOf("") }
    var portFilter by rememberSaveable { mutableStateOf("") }
    var pendingImport by remember { mutableStateOf<ImportTarget?>(null) }
    var settingsTick by remember { mutableStateOf(0) }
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
        // Try a fresh copy from the repo; keep the cached/bundled one if offline.
        try {
            catalog = repo.refresh()
        } catch (t: Throwable) {
            bundledNotice = true
        }
    }

    LaunchedEffect(Unit) {
        InstallEvents.flow.collect { ev ->
            busy = false
            status = ""
            settingsTick++
            if (ev is InstallEvent.Done) snackbar.showSnackbar(ev.message)
        }
    }

    fun refresh() {
        scope.launch {
            loading = true
            status = "Loading catalog..."
            try {
                catalog = repo.refresh()
                bundledNotice = false
                snackbar.showSnackbar("Catalog updated (${catalog.games.size} games)")
            } catch (t: Throwable) {
                snackbar.showSnackbar("Could not load the repo: ${t.message ?: "network error"}")
            }
            status = ""
            loading = false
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
                snackbar.showSnackbar("Allow ClassicDroid to install apps, then press Install again.")
                try {
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")))
                } catch (_: Throwable) {}
            }
            return false
        }
        if (repo.shizukuEnabled && ShizukuInstaller.binderAlive() && !ShizukuInstaller.permitted()) {
            ShizukuInstaller.requestPermission()
            scope.launch { snackbar.showSnackbar("Allow Shizuku access, then press Install again.") }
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
                InstallEvents.emit(InstallEvent.Done(true, "Installed with Shizuku" + if (set.obbNote.isNotBlank()) ". ${set.obbNote}" else ""))
            }
            // on failure ShizukuInstaller already emitted an error event
        } else {
            installer.install(set)
            status = "Confirm the install in the Android dialog..."
            if (set.obbNote.isNotBlank()) scope.launch { snackbar.showSnackbar(set.obbNote, withDismissAction = true, duration = SnackbarDuration.Long) }
        }
    }

    fun startInstall(game: Game, ver: GameVersion) {
        if (busy) return
        val saveOnlyHint = game.compatibility.status == "needs_arm32_revive" || game.compatibility.status == "not_arm64"
        if (!saveOnlyHint && !prepareInstaller()) return
        busy = true
        progress = 0f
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
                    return@launch
                }
                installVerified(set)
            } catch (t: Throwable) {
                busy = false
                status = ""
                progress = 0f
                report(t)
            }
        }
    }

    fun startToolInstall(tool: CatalogTool, out: ToolOutput) {
        if (busy) return
        if (out.url.isBlank()) {
            report(IllegalStateException("This build has no download link yet. Use Import file instead."))
            return
        }
        if (!prepareInstaller()) return
        busy = true
        progress = 0f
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
                report(t)
            }
        }
    }

    fun startImport(target: ImportTarget, uri: Uri) {
        if (busy) return
        busy = true
        progress = 0f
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
                    return@launch
                }
                installVerified(set)
            } catch (t: Throwable) {
                busy = false
                status = ""
                progress = 0f
                report(t)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = pendingImport
        pendingImport = null
        if (uri != null && target != null) startImport(target, uri)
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
                        IconButton(onClick = { refresh() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh catalog")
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
                DetailScreen(
                    game, busy, status, progress,
                    onInstall = { ver -> startInstall(game, ver) },
                    onImport = { ver -> chooseImport(downloader.importTarget(game, ver)) },
                )
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("Search games") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        )
                    }
                    FlowRow(Modifier.padding(horizontal = 16.dp)) {
                        FilterChip(selected = category == 0, onClick = { category = 0 },
                            label = { Text("All") }, modifier = Modifier.padding(end = 8.dp))
                        for (c in 1..3) {
                            FilterChip(selected = category == c, onClick = { category = c },
                                label = { Text(Badges.categoryShort(c)) }, modifier = Modifier.padding(end = 8.dp))
                        }
                    }
                    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                        FilterChip(selected = portFilter.isEmpty(), onClick = { portFilter = "" },
                            label = { Text("All types") }, modifier = Modifier.padding(end = 8.dp))
                        FilterChip(selected = portFilter == "port", onClick = { portFilter = if (portFilter == "port") "" else "port" },
                            label = { Text("Ports") }, modifier = Modifier.padding(end = 8.dp))
                        FilterChip(selected = portFilter == "original", onClick = { portFilter = if (portFilter == "original") "" else "original" },
                            label = { Text("Originals") }, modifier = Modifier.padding(end = 8.dp))
                    }
                    if (catalog.genres.isNotEmpty()) {
                        FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                            FilterChip(selected = genre.isEmpty(), onClick = { genre = "" },
                                label = { Text("All genres") }, modifier = Modifier.padding(end = 8.dp))
                            for (gname in catalog.genres) {
                                FilterChip(selected = genre == gname, onClick = { genre = if (genre == gname) "" else gname },
                                    label = { Text(gname) }, modifier = Modifier.padding(end = 8.dp))
                            }
                        }
                    }
                    if (bundledNotice) {
                        Text(
                            "Showing the bundled catalog. The repo URL did not answer (offline or not published yet).",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    if (busy || status.isNotBlank()) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Text(status, style = MaterialTheme.typography.bodySmall)
                            if (busy) {
                                Spacer(Modifier.height(4.dp))
                                if (progress > 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    if (loading) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    val q = query.trim().lowercase()
                    val list = catalog.games.filter { g ->
                        (category == 0 || g.category == category) &&
                            (genre.isEmpty() || genre in g.genres) &&
                            (portFilter.isEmpty() || (portFilter == "port" && g.port) || (portFilter == "original" && !g.port)) &&
                            (q.isEmpty() || g.title.lowercase().contains(q) || g.`package`.lowercase().contains(q) ||
                                g.engine.lowercase().contains(q) || g.genres.any { it.lowercase().contains(q) })
                    }.sortedWith(compareBy({ it.category }, { it.title.lowercase() }))
                    val toolList = if (portFilter == "original") emptyList() else catalog.tools.filter { t ->
                        q.isEmpty() || t.name.lowercase().contains(q) || t.summary.lowercase().contains(q) ||
                            t.license.lowercase().contains(q) || t.note.lowercase().contains(q)
                    }
                    val guideList = if (portFilter == "original") emptyList() else catalog.guides.filter { gd ->
                        q.isEmpty() || gd.title.lowercase().contains(q) || gd.summary.lowercase().contains(q) ||
                            gd.needs.any { it.lowercase().contains(q) } || gd.steps.any { it.lowercase().contains(q) } ||
                            gd.note.lowercase().contains(q)
                    }
                    if (list.isEmpty() && toolList.isEmpty() && guideList.isEmpty() && !loading) {
                        Text("No games match.", modifier = Modifier.padding(16.dp))
                    }
                    val grouped = list.groupBy { it.category }.toSortedMap()
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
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
                                GameCard(g) { selectedId = g.id }
                            }
                        }
                        if ((toolList.isNotEmpty() || guideList.isNotEmpty()) && category == 0 && genre.isEmpty()) {
                            item(key = "tools_header") {
                                Text(
                                    "Tools and guides (not games)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                            }
                            items(toolList, key = { "tool_${it.id}" }) { t ->
                                ToolCard(
                                    t,
                                    onDownload = t.output?.let { out ->
                                        if (out.url.isNotBlank()) ({ startToolInstall(t, out) }) else null
                                    },
                                    onImport = t.output?.let { out ->
                                        { chooseImport(downloader.importTarget(t, out)) }
                                    },
                                )
                            }
                            items(guideList, key = { "guide_${it.id}" }) { gd ->
                                GuideCard(gd)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Settings") },
            text = {
                Column {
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
        v.localBuild -> "Import file (local build)"
        v.importFallback -> "Import file only (needs file from you)"
        else -> "No download source yet"
    }
}

private fun catalogSourceText(game: Game): String {
    val v = game.versions.firstOrNull { hasDownload(it) } ?: game.versions.firstOrNull()
        ?: return if (game.compatibility.status == "needs_build") "Build from source" else "No download source yet"
    return sourceText(v)
}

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BadgeRow(game: Game) {
    val v = game.versions.firstOrNull()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Tag(Badges.categoryLabel(game.category))
        Tag(if (game.port) "Port" else "Original")
        for (gname in game.genres) Tag(gname)
        val arch = if (v != null && !v.verified && v.abis.isEmpty()) "Architecture not verified" else Badges.archLabel(v?.abis ?: emptyList())
        Tag(arch, warn = v != null && "arm64-v8a" !in v.abis && v.abis.isNotEmpty())
        game.releaseYear?.let { Tag("Released $it") }
        if (game.engine.isNotBlank()) Tag(game.engine)
        Tag("targetSdk ${v?.targetSdk ?: "?"}")
        if (game.availability == "unavailable" && game.versions.none { it.localBuild }) Tag("Unavailable", warn = true)
        else Tag(Badges.compatLabel(game.compatibility.status), warn = game.compatibility.status == "not_arm64" || game.compatibility.status == "needs_build")
    }
}

@Composable
private fun ToolCard(tool: CatalogTool, onDownload: (() -> Unit)? = null, onImport: (() -> Unit)? = null) {
    val uri = LocalUriHandler.current
    Card(
        modifier = Modifier.fillMaxWidth().clickable {
            if (tool.url.isNotBlank()) try { uri.openUri(tool.url) } catch (_: Throwable) {}
        },
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tool.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (tool.license.isNotBlank()) Tag(tool.license, warn = tool.license.contains("GPL"))
            }
            if (tool.summary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(tool.summary, style = MaterialTheme.typography.bodySmall)
            }
            if (tool.url.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(tool.url, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            if (tool.note.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(tool.note, style = MaterialTheme.typography.bodySmall)
            }
            tool.output?.let { out ->
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Built APK", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    if (out.localBuild) Tag("Local only", warn = true)
                    else if (out.url.isNotBlank()) Tag("GitHub release")
                }
                Text(
                    "Source: " + when {
                        out.url.isNotBlank() -> sourceNameForUrl(out.url)
                        out.localBuild -> "Import file (local build)"
                        else -> "Import file only (needs file from you)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(out.file, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                Text("Package: ${out.`package`} | Version ${out.version}${out.versionCode?.let { " (vc $it)" } ?: ""}", style = MaterialTheme.typography.bodySmall)
                Text("ABIs: ${out.abis.joinToString(", ").ifEmpty { "none (pure Java)" }} | minSdk ${out.minSdk ?: "?"} | targetSdk ${out.targetSdk ?: "?"}", style = MaterialTheme.typography.bodySmall)
                Text("Size: ${out.size} bytes", style = MaterialTheme.typography.bodySmall)
                Text("SHA-256: ${out.sha256}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                if (out.signer.isNotBlank()) Text("Signed by: ${out.signer}", style = MaterialTheme.typography.bodySmall)
                if (out.note.isNotBlank()) Text(out.note, style = MaterialTheme.typography.bodySmall)
                if (onDownload != null || onImport != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onDownload != null) {
                            Button(onClick = onDownload) { Text("Download and install") }
                        }
                        if (onDownload != null && onImport != null) Spacer(Modifier.width(8.dp))
                        if (onImport != null) {
                            OutlinedButton(onClick = onImport) { Text("Import file") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideCard(guide: CatalogGuide) {
    val uri = LocalUriHandler.current
    Card(
        modifier = Modifier.fillMaxWidth().clickable {
            if (guide.url.isNotBlank()) try { uri.openUri(guide.url) } catch (_: Throwable) {}
        },
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(guide.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Tag("Guide")
            }
            if (guide.summary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(guide.summary, style = MaterialTheme.typography.bodySmall)
            }
            if (guide.needs.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("What you need", style = MaterialTheme.typography.labelLarge)
                for (n in guide.needs) Text("- $n", style = MaterialTheme.typography.bodySmall)
            }
            if (guide.steps.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Steps", style = MaterialTheme.typography.labelLarge)
                guide.steps.forEachIndexed { i, s ->
                    Text("${i + 1}. $s", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (guide.note.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(guide.note, style = MaterialTheme.typography.bodySmall)
            }
            if (guide.url.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(guide.url, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun GameCard(game: Game, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(game.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(game.`package`, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            Text("Source: ${catalogSourceText(game)}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            BadgeRow(game)
            if (game.notes.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(game.notes, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun DetailScreen(
    game: Game,
    busy: Boolean,
    status: String,
    progress: Float,
    onInstall: (GameVersion) -> Unit,
    onImport: (GameVersion) -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(game.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(game.`package`, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.height(8.dp))
        BadgeRow(game)
        Spacer(Modifier.height(12.dp))

        Section("Compatibility with Galaxy S25 Ultra (Android 15, arm64-v8a only)") {
            Text(Badges.compatLabel(game.compatibility.status), fontWeight = FontWeight.SemiBold)
            if (game.compatibility.notes.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(game.compatibility.notes, style = MaterialTheme.typography.bodyMedium)
            }
            if (game.compatibility.status == "not_arm64") {
                Spacer(Modifier.height(4.dp))
                Text("This entry stays in the catalog for history. It has no arm64 code and cannot run on the S25 Ultra.",
                    style = MaterialTheme.typography.bodySmall)
            }
            if (game.compatibility.status == "needs_arm32_revive") {
                Spacer(Modifier.height(4.dp))
                Text("This is the original 32-bit APK for the arm32-revive profile. ClassicDroid downloads and verifies it, then saves it in the app downloads folder. The S25 Ultra cannot install it directly.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (game.eraNote.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Section("History") { Text(game.eraNote, style = MaterialTheme.typography.bodyMedium) }
        }
        if (game.notes.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Section("Notes") { Text(game.notes, style = MaterialTheme.typography.bodyMedium) }
        }
        if (game.patch != null && game.patch.recipe != "none") {
            Spacer(Modifier.height(12.dp))
            Section("Patch recipe: ${game.patch.recipe}") {
                if (game.patch.note.isNotBlank()) Text(game.patch.note, style = MaterialTheme.typography.bodySmall)
                for (s in game.patch.steps) {
                    Text("- ${s.op}${if (s.value.isNotBlank()) " = ${s.value}" else ""}",
                        style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
                Text("Patch your own copy with: python3 tools/classicdroid.py patch --id ${game.id} --input your.apk -o patched.apk",
                    style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Versions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (game.versions.isEmpty()) {
            Text(
                when {
                    game.compatibility.status == "needs_build" -> "No ready APK. Build it from the upstream source; see Notes for the build steps."
                    game.availability == "unavailable" -> "This entry is marked unavailable. No working download source was found yet."
                    else -> "No downloads in the catalog yet."
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
        for (v in game.versions) {
            Spacer(Modifier.height(8.dp))
            Card(Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Version ${v.version}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (v.verified) Tag("SHA-256 checked") else Tag("Unverified", warn = true)
                    }
                    Text(
                        buildString {
                            append(if (v.kind == "bundle") "Bundle, ${v.splits} splits" else "Single APK")
                            append(" | ${"%.1f".format(v.size / 1048576.0)} MB")
                            if (v.date.isNotBlank()) append(" | ${v.date}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("Source: ${sourceText(v)}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "ABIs: ${v.abis.joinToString(", ").ifEmpty { "none (pure Java)" }} | minSdk ${v.minSdk ?: "?"} | targetSdk ${v.targetSdk ?: "?"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (v.note.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(v.note, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val downloadable = hasDownload(v)
                        if (v.localBuild || (!downloadable && v.importFallback)) {
                            Button(onClick = { onImport(v) }, enabled = !busy) { Text("Import file") }
                        } else {
                            Button(onClick = { onInstall(v) }, enabled = !busy && downloadable) {
                                Text(
                                    when {
                                        !downloadable -> "No download source yet"
                                        game.compatibility.status == "needs_arm32_revive" -> "Download APK"
                                        game.compatibility.status == "not_arm64" -> "Try anyway"
                                        else -> "Download and install"
                                    }
                                )
                            }
                            if (v.importFallback) {
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(onClick = { onImport(v) }, enabled = !busy) { Text("Import file") }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("SHA-256: ${v.sha256.take(12)}...", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    if (v.localBuild || v.importFallback) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when {
                                v.localBuild -> "Pick the local APK from your phone. ClassicDroid checks its SHA-256, package, version and ABI before installing."
                                !hasDownload(v) -> "No public download source. Pick your own copy with Import file. ClassicDroid checks its SHA-256, size, package, version and ABI before saving it."
                                else -> "Download from the source shown, or use Import file if the download fails. ClassicDroid checks SHA-256, package, version and ABI before installing."
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        if (busy) {
            Spacer(Modifier.height(12.dp))
            Text(status, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            if (progress > 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(16.dp))
        Section("Entry") {
            Text("Verified by catalog author: ${if (game.verified) "yes" else "no"}", style = MaterialTheme.typography.bodySmall)
            if (game.source.license.isNotBlank()) Text("License: ${game.source.license}", style = MaterialTheme.typography.bodySmall)
            if (game.source.upstream.isNotBlank()) Text("Source: ${game.source.upstream}", style = MaterialTheme.typography.bodySmall)
            if (game.source.downloadPage.isNotBlank()) Text("Download page: ${game.source.downloadPage}", style = MaterialTheme.typography.bodySmall)
            Text("Catalog SHA-256: ${v(game)}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun v(game: Game): String = game.versions.firstOrNull()?.sha256 ?: "-"

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            content()
        }
    }
}
