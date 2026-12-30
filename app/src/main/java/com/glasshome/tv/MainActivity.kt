package com.glasshome.tv

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.Date

class MainActivity : AppCompatActivity() {

    private lateinit var repo: AppRepository
    private lateinit var inputsCtrl: TvInputsController
    private lateinit var fileBrowser: UsbFileBrowser
    private lateinit var cleaner: CleanerEngine

    private lateinit var wallpaperView: ImageView
    private lateinit var blurredStrip: ImageView
    private lateinit var heroTitle: TextView
    private lateinit var heroSubtitle: TextView
    private lateinit var btnHeroOpen: Button
    private lateinit var clockText: TextView
    private lateinit var dateText: TextView
    private lateinit var wifiText: TextView
    private lateinit var expandOverlay: View
    private lateinit var homeWallpaperSpacer: View
    private lateinit var favSection: View
    private lateinit var recentSection: View

    private lateinit var homeScroll: View
    private lateinit var appsGridContainer: View
    private lateinit var inputsContainer: View
    private lateinit var filesContainer: View
    private lateinit var cleanerContainer: View

    private lateinit var favAdapter: TileAdapter
    private lateinit var recentAdapter: TileAdapter
    private lateinit var allAdapter: TileAdapter
    private lateinit var appsGridAdapter: TileAdapter

    private var allApps: List<TvAppItem> = emptyList()
    private var currentHeroApp: TvAppItem? = null
    private var currentDir: File? = null
    private var currentCleanables: List<CleanableFile> = emptyList()
    private var activeTab: String = "home"

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateClockAndWifi()
        }
    }

    private val wallpaperReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            WallpaperBlurCache.invalidate(this@MainActivity)
            applyWallpaperAndMode()
            Toast.makeText(this@MainActivity, "Wallpaper updated from Wi-Fi", Toast.LENGTH_SHORT).show()
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = AppRepository(this)
        inputsCtrl = TvInputsController(this)
        fileBrowser = UsbFileBrowser(this)
        cleaner = CleanerEngine(this)

        bindViews()
        setupTabs()
        setupAdapters()
        applyWallpaperAndMode()
        startKeeperService()

        if (Prefs.showCrashNotice) {
            Prefs.showCrashNotice = false
            Toast.makeText(this, R.string.settings_crash_notice, Toast.LENGTH_LONG).show()
        }

        CrashGuard.markHealthyLaunch()
        handleIncomingIntent(intent)
        refreshApps(forceReload = true)
        updateClockAndWifi()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Double-pressing Home within 650ms opens the original stock launcher cleanly
        val isHomePress = intent?.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_HOME)
        if (isHomePress) {
            val now = android.os.SystemClock.elapsedRealtime()
            val prev = HomeSwitchState.lastHomePressMs
            if (prev > 0L && now - prev < 650L) {
                HomeSwitchState.lastHomePressMs = 0L
                openOriginalStockLauncher()
                return
            }
            HomeSwitchState.lastHomePressMs = now
            HomeSwitchState.allowStockUntilNextAppOrHome = false
            switchTab("home")
        }
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
        }
        registerReceiver(timeReceiver, filter)
        registerReceiver(
            wallpaperReceiver,
            IntentFilter(WallpaperSyncServer.ACTION_WALLPAPER_UPDATED)
        )
        // Avoid expensive synchronous icon reloads on every return Home (keeps TV snappy!)
        if (allApps.isEmpty()) {
            refreshApps(forceReload = true)
        }
        updateClockAndWifi()
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(timeReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(wallpaperReceiver) } catch (_: Exception) {}
    }

    override fun onBackPressed() {
        // Inside Files tab, Back steps up one folder cleanly before returning to Home
        if (activeTab == "files" && currentDir != null) {
            goUpFolder()
            return
        }
        // On Home screen, Back does nothing (always-on home behavior)
        if (activeTab != "home") {
            switchTab("home")
        }
    }

    private fun goUpFolder() {
        val dir = currentDir ?: return
        val mountRoots = fileBrowser.listMountedRoots().map { it.file.absolutePath }.toSet()
        if (mountRoots.contains(dir.absolutePath)) {
            renderFilesTab(null)
        } else {
            val parent = dir.parentFile
            renderFilesTab(if (parent != null && parent.canRead()) parent else null)
        }
    }

    private fun bindViews() {
        wallpaperView = findViewById(R.id.wallpaperImage)
        blurredStrip = findViewById(R.id.blurredBackdrop)
        heroTitle = findViewById(R.id.heroTitle)
        heroSubtitle = findViewById(R.id.heroSubtitle)
        btnHeroOpen = findViewById(R.id.btnHeroOpen)
        clockText = findViewById(R.id.clockText)
        dateText = findViewById(R.id.dateText)
        wifiText = findViewById(R.id.wifiText)
        expandOverlay = findViewById(R.id.expandGlassOverlay)
        homeWallpaperSpacer = findViewById(R.id.homeWallpaperSpacer)
        favSection = findViewById(R.id.favSection)
        recentSection = findViewById(R.id.recentSection)

        homeScroll = findViewById(R.id.homeScroll)
        appsGridContainer = findViewById(R.id.appsGridContainer)
        inputsContainer = findViewById(R.id.inputsContainer)
        filesContainer = findViewById(R.id.filesContainer)
        cleanerContainer = findViewById(R.id.cleanerContainer)

        val screenWidthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        dateText.visibility = if (screenWidthDp >= 940f) View.VISIBLE else View.GONE

        homeScroll.post {
            val density = resources.displayMetrics.density
            val reservedPx = (196f * density).toInt()
            val minSpacerPx = (150f * density).toInt()
            val spacerHeight = (homeScroll.height - reservedPx).coerceAtLeast(minSpacerPx)
            homeWallpaperSpacer.layoutParams = homeWallpaperSpacer.layoutParams.apply {
                height = spacerHeight
            }
        }

        btnHeroOpen.setOnClickListener {
            val target = currentHeroApp ?: allApps.firstOrNull() ?: return@setOnClickListener
            HomeSwitchState.allowStockUntilNextAppOrHome = false
            repo.launchApp(target.packageName)
        }
    }

    private fun openOriginalStockLauncher() {
        HomeSwitchState.allowStockUntilNextAppOrHome = true
        val stockPkg = repo.findStockHomePackage()
        if (stockPkg.isNotBlank()) {
            val launch = packageManager.getLaunchIntentForPackage(stockPkg)
                ?: Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(stockPkg)
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(launch)
                Toast.makeText(this, "Original Launcher", Toast.LENGTH_SHORT).show()
                return
            } catch (_: Exception) {}
        }
        val fallback = Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(fallback) } catch (_: Exception) {}
    }

    private fun setupTabs() {
        findViewById<Button>(R.id.tabHome).setOnClickListener { switchTab("home") }
        findViewById<Button>(R.id.tabApps).setOnClickListener { switchTab("apps") }
        findViewById<Button>(R.id.tabInputs).setOnClickListener { switchTab("inputs") }
        findViewById<Button>(R.id.tabFiles).setOnClickListener { switchTab("files") }
        findViewById<Button>(R.id.tabCleaner).setOnClickListener { switchTab("cleaner") }
        findViewById<Button>(R.id.btnSettings).setOnClickListener { openSettingsDialog() }
    }

    private fun setupAdapters() {
        val onFocused: (TvAppItem) -> Unit = { app ->
            currentHeroApp = app
            heroTitle.text = app.label
            heroSubtitle.text = if (app.isLeanback) "TV App · Hold OK for options" else "App · Hold OK for options"
        }
        // Instant launch (no blocking overlay animation so apps open fast with zero stutter!)
        val onLaunch: (TvAppItem, View) -> Unit = { app, _ ->
            HomeSwitchState.allowStockUntilNextAppOrHome = false
            repo.launchApp(app.packageName)
        }
        val onLongPress: (TvAppItem) -> Unit = { showAppContextMenu(it) }

        favAdapter = TileAdapter(onFocused, onLaunch, onLongPress)
        recentAdapter = TileAdapter(onFocused, onLaunch, onLongPress)
        allAdapter = TileAdapter(onFocused, onLaunch, onLongPress)
        appsGridAdapter = TileAdapter(onFocused, onLaunch, onLongPress)

        findViewById<RecyclerView>(R.id.rvFavorites).apply {
            layoutManager = LinearLayoutManager(this@MainActivity, RecyclerView.HORIZONTAL, false)
            setHasFixedSize(true)
            setItemViewCacheSize(16)
            itemAnimator = null
            isNestedScrollingEnabled = false
            descendantFocusability = RecyclerView.FOCUS_AFTER_DESCENDANTS
            adapter = favAdapter
        }
        findViewById<RecyclerView>(R.id.rvRecent).apply {
            layoutManager = LinearLayoutManager(this@MainActivity, RecyclerView.HORIZONTAL, false)
            setHasFixedSize(true)
            setItemViewCacheSize(16)
            itemAnimator = null
            isNestedScrollingEnabled = false
            descendantFocusability = RecyclerView.FOCUS_AFTER_DESCENDANTS
            adapter = recentAdapter
        }
        findViewById<RecyclerView>(R.id.rvAllHome).apply {
            layoutManager = LinearLayoutManager(this@MainActivity, RecyclerView.HORIZONTAL, false)
            setHasFixedSize(true)
            setItemViewCacheSize(24)
            itemAnimator = null
            isNestedScrollingEnabled = false
            descendantFocusability = RecyclerView.FOCUS_AFTER_DESCENDANTS
            adapter = allAdapter
        }
        val screenDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val gridSpan = ((screenDp - 56f) / 158f).toInt().coerceIn(4, 6)
        findViewById<RecyclerView>(R.id.rvAppsGrid).apply {
            layoutManager = GridLayoutManager(this@MainActivity, gridSpan)
            setHasFixedSize(true)
            setItemViewCacheSize(24)
            itemAnimator = null
            descendantFocusability = RecyclerView.FOCUS_AFTER_DESCENDANTS
            adapter = appsGridAdapter
        }
    }

    private fun applyWallpaperAndMode() {
        val orig = WallpaperBlurCache.getOriginal(this)
        wallpaperView.setImageBitmap(orig)

        // Keep wallpaper 100% razor-sharp on Home (no blurred haze wash over artwork)
        blurredStrip.visibility = View.GONE

        val panelBg = if (Prefs.isLiteMode) R.drawable.bg_lite_panel else R.drawable.bg_glass_top_bar
        findViewById<View>(R.id.topBarPanel).setBackgroundResource(panelBg)
    }

    private fun startKeeperService() {
        val intent = Intent(this, KeeperForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val tab = intent?.getStringExtra("open_tab") ?: return
        when (tab) {
            "settings" -> openSettingsDialog()
            "recent" -> switchTab("home")
            else -> switchTab(tab)
        }
    }

    private fun switchTab(tab: String) {
        activeTab = tab
        homeScroll.visibility = if (tab == "home") View.VISIBLE else View.GONE
        appsGridContainer.visibility = if (tab == "apps") View.VISIBLE else View.GONE
        inputsContainer.visibility = if (tab == "inputs") View.VISIBLE else View.GONE
        filesContainer.visibility = if (tab == "files") View.VISIBLE else View.GONE
        cleanerContainer.visibility = if (tab == "cleaner") View.VISIBLE else View.GONE

        findViewById<Button>(R.id.tabHome).isSelected = tab == "home"
        findViewById<Button>(R.id.tabApps).isSelected = tab == "apps"
        findViewById<Button>(R.id.tabInputs).isSelected = tab == "inputs"
        findViewById<Button>(R.id.tabFiles).isSelected = tab == "files"
        findViewById<Button>(R.id.tabCleaner).isSelected = tab == "cleaner"

        when (tab) {
            "apps" -> {
                val grid = findViewById<RecyclerView>(R.id.rvAppsGrid)
                grid.post { grid.getChildAt(0)?.requestFocus() }
            }
            "inputs" -> renderInputsTab()
            "files" -> renderFilesTab(currentDir)
            "cleaner" -> renderCleanerTab()
        }
    }

    private fun refreshApps(forceReload: Boolean = false) {
        if (!forceReload && allApps.isNotEmpty()) {
            applyAppLists(allApps)
            return
        }
        Thread {
            val loaded = repo.loadAllApps()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps = loaded
                applyAppLists(loaded)
            }
        }.start()
    }

    private fun applyAppLists(loaded: List<TvAppItem>) {
        val favs = repo.getFavorites(loaded)
        val recents = repo.getRecent(loaded)

        favAdapter.submit(favs)
        recentAdapter.submit(recents)
        allAdapter.submit(loaded)
        appsGridAdapter.submit(loaded)

        favSection.visibility = if (favs.isEmpty()) View.GONE else View.VISIBLE
        recentSection.visibility = if (recents.isEmpty()) View.GONE else View.VISIBLE

        val initialApp = loaded.firstOrNull()
        currentHeroApp = initialApp
        initialApp?.let {
            heroTitle.text = it.label
            heroSubtitle.text = if (it.isLeanback) "TV App · Hold OK for options" else "App · Hold OK for options"
        }
    }

    private fun updateClockAndWifi() {
        val now = Date()
        clockText.text = DateFormat.format("hh:mm a", now)
        dateText.text = DateFormat.format("EEE, d MMM", now)
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(net)
        val connected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        wifiText.text = getString(if (connected) R.string.wifi_connected else R.string.wifi_offline)
    }

    private fun showAppContextMenu(app: TvAppItem) {
        val isFav = Prefs.favorites.contains(app.packageName)
        val actions = arrayOf(
            getString(R.string.action_open),
            getString(if (isFav) R.string.action_unfavorite else R.string.action_favorite),
            getString(R.string.action_move_left),
            getString(R.string.action_move_right),
            getString(R.string.action_hide),
            getString(R.string.action_app_info),
            getString(R.string.action_uninstall)
        )
        AlertDialog.Builder(this, R.style.Theme_GlassDialog)
            .setTitle(app.label)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> repo.launchApp(app.packageName)
                    1 -> { Prefs.toggleFavorite(app.packageName); refreshApps(forceReload = true) }
                    2 -> { Prefs.moveApp(app.packageName, -1, allApps.map { it.packageName }); refreshApps(forceReload = true) }
                    3 -> { Prefs.moveApp(app.packageName, +1, allApps.map { it.packageName }); refreshApps(forceReload = true) }
                    4 -> {
                        val h = Prefs.hidden
                        h.add(app.packageName)
                        Prefs.hidden = h
                        refreshApps(forceReload = true)
                    }
                    5 -> repo.openAppInfo(app.packageName)
                    6 -> repo.uninstallApp(app.packageName)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun renderInputsTab() {
        val list = findViewById<LinearLayout>(R.id.inputsList)
        list.removeAllViews()
        val inputs = inputsCtrl.listHardwareInputs()
        if (inputs.isEmpty()) {
            val tv = TextView(this).apply {
                text = getString(R.string.inputs_empty)
                setTextColor(getColor(R.color.text_secondary))
                setPadding(24, 24, 24, 24)
            }
            list.addView(tv)
            return
        }
        inputs.forEach { input ->
            val btn = Button(this).apply {
                text = "${input.label}  ·  ${input.typeName}"
                setBackgroundResource(R.drawable.bg_action_button)
                setTextColor(getColor(R.color.text_primary))
                isAllCaps = false
                isFocusable = true
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                setPadding(24, 16, 24, 16)
                setOnClickListener { inputsCtrl.switchTo(input.id) }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
            list.addView(btn, lp)
        }
        list.post { list.getChildAt(0)?.requestFocus() }
    }

    private fun renderFilesTab(dir: File?) {
        currentDir = dir
        val list = findViewById<LinearLayout>(R.id.filesList)
        list.removeAllViews()
        val pathLabel = findViewById<TextView>(R.id.filesPathLabel)
        pathLabel.text = dir?.absolutePath ?: getString(R.string.files_title)

        if (dir != null) {
            val upBtn = Button(this).apply {
                text = "←  " + getString(R.string.files_up)
                setBackgroundResource(R.drawable.bg_action_button)
                setTextColor(getColor(R.color.text_primary))
                isAllCaps = false
                isFocusable = true
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                setPadding(24, 16, 24, 16)
                setOnClickListener { goUpFolder() }
            }
            list.addView(upBtn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 })
        }

        val entries = if (dir == null) fileBrowser.listMountedRoots() else fileBrowser.listDirectory(dir)
        if (entries.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.files_empty)
                setTextColor(getColor(R.color.text_secondary))
                setPadding(16, 16, 16, 16)
            }
            list.addView(empty)
            list.post { list.getChildAt(0)?.requestFocus() }
            return
        }

        entries.forEach { entry ->
            val sizeText = if (entry.isDirectory) "Folder" else cleaner.formatBytes(entry.sizeBytes)
            val btn = Button(this).apply {
                text = "${entry.name}  ·  $sizeText"
                setBackgroundResource(R.drawable.bg_action_button)
                setTextColor(getColor(R.color.text_primary))
                isAllCaps = false
                isFocusable = true
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                setPadding(24, 16, 24, 16)
                setOnClickListener {
                    when (entry.mimeCategory) {
                        FileCategory.FOLDER -> renderFilesTab(entry.file)
                        FileCategory.VIDEO -> {
                            if (!fileBrowser.openVideo(entry.file)) {
                                Toast.makeText(this@MainActivity, R.string.files_no_video_app, Toast.LENGTH_LONG).show()
                            }
                        }
                        FileCategory.APK -> fileBrowser.installApk(entry.file)
                        FileCategory.OTHER -> fileBrowser.openGeneric(entry.file)
                    }
                }
            }
            list.addView(btn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 })
        }
        // Keep remote focus cleanly anchored on first entry when opening a folder
        list.post { list.getChildAt(0)?.requestFocus() }
    }

    private fun renderCleanerTab() {
        val ramLabel = findViewById<TextView>(R.id.cleanerRamLabel)
        val storageLabel = findViewById<TextView>(R.id.cleanerStorageLabel)
        val resultLabel = findViewById<TextView>(R.id.cleanerResultLabel)
        val list = findViewById<LinearLayout>(R.id.cleanerFilesList)

        fun updateMetrics() {
            val ram = cleaner.readRam()
            val freeSt = cleaner.freeStorageBytes()
            val totalSt = cleaner.totalStorageBytes()
            ramLabel.text = getString(R.string.cleaner_free_ram, cleaner.formatBytes(ram.first), cleaner.formatBytes(ram.second))
            storageLabel.text = getString(R.string.cleaner_free_storage, cleaner.formatBytes(freeSt), cleaner.formatBytes(totalSt))
        }
        updateMetrics()

        findViewById<Button>(R.id.btnStopBg).setOnClickListener {
            val report = cleaner.stopBackgroundApps()
            resultLabel.text = getString(
                R.string.cleaner_bg_result,
                report.stoppedCount,
                cleaner.formatBytes(report.ramBeforeBytes),
                cleaner.formatBytes(report.ramAfterBytes)
            )
            updateMetrics()
        }

        findViewById<Button>(R.id.btnScanFiles).setOnClickListener {
            currentCleanables = cleaner.scanCleanableFiles()
            list.removeAllViews()
            if (currentCleanables.isEmpty()) {
                resultLabel.text = getString(R.string.cleaner_no_files)
                return@setOnClickListener
            }
            currentCleanables.forEach { cf ->
                val btn = Button(this).apply {
                    text = "[ ] ${cf.file.name} · ${cf.reason} · ${cleaner.formatBytes(cf.sizeBytes)}"
                    setBackgroundResource(R.drawable.bg_action_button)
                    setTextColor(getColor(R.color.text_primary))
                    isAllCaps = false
                    setOnClickListener {
                        cf.selected = !cf.selected
                        val mark = if (cf.selected) "[x]" else "[ ]"
                        text = "$mark ${cf.file.name} · ${cf.reason} · ${cleaner.formatBytes(cf.sizeBytes)}"
                    }
                }
                list.addView(btn, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 })
            }
        }

        findViewById<Button>(R.id.btnDeleteSelected).setOnClickListener {
            val picked = currentCleanables.filter { it.selected }
            if (picked.isEmpty()) return@setOnClickListener
            val total = picked.sumOf { it.sizeBytes }
            AlertDialog.Builder(this, R.style.Theme_GlassDialog)
                .setMessage(getString(R.string.cleaner_confirm_delete, picked.size, cleaner.formatBytes(total)))
                .setPositiveButton(R.string.action_delete) { _, _ ->
                    val before = cleaner.freeStorageBytes()
                    val deleted = cleaner.deleteFiles(picked)
                    val after = cleaner.freeStorageBytes()
                    resultLabel.text = getString(
                        R.string.cleaner_deleted_result,
                        deleted,
                        cleaner.formatBytes(before),
                        cleaner.formatBytes(after)
                    )
                    currentCleanables = currentCleanables.filter { it.file.exists() }
                    updateMetrics()
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }

        findViewById<Button>(R.id.btnOpenCacheInfo).setOnClickListener {
            val apps = allApps.map { it.label }.toTypedArray()
            if (apps.isEmpty()) return@setOnClickListener
            AlertDialog.Builder(this, R.style.Theme_GlassDialog)
                .setTitle(R.string.cleaner_app_cache_btn)
                .setItems(apps) { _, idx -> repo.openAppInfo(allApps[idx].packageName) }
                .show()
        }
    }

    private fun openSettingsDialog() {
        SettingsDialog.show(this, repo,
            onModeOrLocaleChanged = {
                WallpaperBlurCache.invalidate(this)
                recreate()
            },
            onPickWallpaper = {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                try { startActivityForResult(intent, 404) } catch (_: Exception) {
                    Toast.makeText(this, "No image picker available", Toast.LENGTH_SHORT).show()
                }
            },
            onUnhideAll = {
                Prefs.hidden = mutableSetOf()
                refreshApps(forceReload = true)
            },
            onAppsChanged = {
                refreshApps(forceReload = true)
            }
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 404 && resultCode == Activity.RESULT_OK) {
            val uri: Uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            Prefs.wallpaperUri = uri.toString()
            WallpaperBlurCache.invalidate(this)
            applyWallpaperAndMode()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU && event?.repeatCount == 0) {
            openSettingsDialog()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
