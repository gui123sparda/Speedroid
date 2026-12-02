package com.example.tunerstudioandroid

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.*
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.appcompat.widget.Toolbar
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.doAfterTextChanged
import com.example.tunerstudioandroid.dashboard.*
import com.example.tunerstudioandroid.dashboard.vehicle.*
import com.example.tunerstudioandroid.trigger.TriggerScopeView
import com.example.tunerstudioandroid.vss.GpsVssBridge
import com.example.tunerstudioandroid.vss.VssOutputDefinition
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.navigationrail.NavigationRailView
import com.google.android.material.tabs.TabLayout
import com.example.tunerstudioandroid.ui.SpeedroidDesign
import com.example.tunerstudioandroid.ui.StatusChip
import com.example.tunerstudioandroid.ui.TuningJournal
import com.example.tunerstudioandroid.ui.LiveStrip
import com.example.tunerstudioandroid.ui.PendingChangesSheet
import com.example.tunerstudioandroid.ui.BurnSheet
import com.example.tunerstudioandroid.ui.ReadEcuSheet
import com.example.tunerstudioandroid.ui.MapGridView
import com.example.tunerstudioandroid.ui.MapPalette
import com.example.tunerstudioandroid.ui.CellEditorSheet
import com.hoho.android.usbserial.driver.CdcAcmSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import org.clonetuner.comm.*
import org.clonetuner.ini.IniModel
import org.clonetuner.model.*
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.*

class MainActivity : AppCompatActivity() {
    private lateinit var model: StudioModel
    private val session get() = model.session
    private lateinit var phone: PhoneSensors
    private lateinit var root: LinearLayout
    private lateinit var snackbarHost: CoordinatorLayout
    private var pendingBar: LinearLayout? = null
    private var pendingSummary: TextView? = null
    private var burnSheet: BurnSheet? = null
    private var readEcuSheet: ReadEcuSheet? = null
    private lateinit var content: LinearLayout
    private lateinit var status: StatusChip
    private lateinit var detail: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var tab = "Painel"
    private var pageScroll: ScrollView? = null
    private val pageOffsets = mutableMapOf<String, Int>()
    private var renderedTab: String? = null
    private var mapQuery = ""
    private var settingsQuery = ""
    private var mapDialog: android.app.Dialog? = null
    private var mapId: String? = null
    private var mapViewport: MapViewport? = null
    private var mapPosition: MapViewport.Position? = null
    private val wide get() = resources.configuration.screenWidthDp >= 600 ||
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // A phone in landscape does not have enough vertical room for six rail items.
    private val useNavigationRail get() = wide && resources.configuration.screenHeightDp >= 600
    private var gauge: GaugeView? = null
    private var dashView: PanelSurface? = null
    private var fullDashView: PanelSurface? = null
    private var fullScreenDialog: android.app.Dialog? = null
    private var fullScreenStatus: TextView? = null
    private var triggerDialog: android.app.Dialog? = null
    private var triggerScope: TriggerScopeView? = null
    private var triggerStatus: TextView? = null
    private var triggerSummary: TextView? = null
    private var triggerInspector: TextView? = null
    private var triggerStart: Button? = null
    private var triggerStop: Button? = null
    private var triggerExport: Button? = null
    private var triggerSelector: Spinner? = null
    private var vssStatusText: TextView? = null
    private var speedText: TextView? = null
    private var sensorText: TextView? = null
    private val readouts = linkedMapOf<String, TextView>()
    private val liveStrips = mutableListOf<LiveStrip>()
    private var pendingUsb: Bundle? = null
    private var usbOptionsDialog: AlertDialog? = null
    private var usbPermissionDenied = false
    private var activityResumed = false
    private var pendingBluetooth = false
    private var lastError: String? = null
    private var pendingDocument = 0
    private val documents = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) result.data?.data?.let { handleDocument(pendingDocument, it) }
    }
    private var lastLog = 0L
    private var layout = "Verde"
    private val extrema = mutableMapOf<String, Pair<Double,Double>>()
    private val bg by lazy { themeColor(android.R.attr.colorBackground) }
    private val panel by lazy { themeColor(com.google.android.material.R.attr.colorSurface) }
    private val raised by lazy { themeColor(R.attr.speedroidColorRaised) }
    private val primaryTextColor by lazy { themeColor(com.google.android.material.R.attr.colorOnSurface) }
    private val muted by lazy { themeColor(R.attr.speedroidColorMuted) }
    private val accent by lazy { themeColor(com.google.android.material.R.attr.colorPrimary) }
    private val secondaryAccent by lazy { themeColor(com.google.android.material.R.attr.colorSecondary) }
    private val warning by lazy { themeColor(R.attr.speedroidColorWarning) }
    private val borderColor by lazy { themeColor(R.attr.speedroidColorBorder) }
    private val errorColor by lazy { themeColor(com.google.android.material.R.attr.colorError) }
    private fun themeColor(attr: Int) = MaterialColors.getColor(this, attr, MainActivity::class.java.name)

    private val appPreferences get() = getSharedPreferences("app_settings", MODE_PRIVATE)

    private val needleColor: Int?
        get() = appPreferences.getInt("needle_color", Color.TRANSPARENT)
            .takeUnless { it == Color.TRANSPARENT }

    private enum class Appearance(val label: String, val nightMode: Int) {
        SYSTEM("Sistema", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
        LIGHT("Claro", AppCompatDelegate.MODE_NIGHT_NO),
        DARK("Escuro", AppCompatDelegate.MODE_NIGHT_YES)
    }

    private val appearance: Appearance
        get() = Appearance.entries.find { it.name == appPreferences.getString("appearance", null) }
            ?: Appearance.DARK

    private enum class ColorScheme(val label: String, val style: Int) {
        ORIGINAL("Original", R.style.Theme_TunerStudioAndroid),
        BLUE("Azul", R.style.Theme_TunerStudioAndroid_Blue),
        VIOLET("Violeta", R.style.Theme_TunerStudioAndroid_Violet),
        AMBER("Âmbar", R.style.Theme_TunerStudioAndroid_Amber),
        CYBERPUNK("Cyberpunk 2077", R.style.Theme_TunerStudioAndroid_Cyberpunk)
    }

    private val colorScheme: ColorScheme
        get() = ColorScheme.entries.find { it.name == appPreferences.getString("color_scheme", null) }
            ?: ColorScheme.ORIGINAL

    private val appPalette by lazy {
        AppPalette(bg, panel, raised, primaryTextColor, muted, accent, secondaryAccent, borderColor, warning, errorColor)
    }
    private val dashboardPalette get() = appPalette.takeUnless { colorScheme == ColorScheme.ORIGINAL }

    private val permissionAction get() = "$packageName.USB_PERMISSION"
    private val usb get() = getSystemService(UsbManager::class.java)
    private val refresh = object : Runnable {
        override fun run() { updateReadings(); handler.postDelayed(this, 50) }
    }
    private val usbReconnectCheck = object : Runnable {
        override fun run() {
            checkUsbReconnect()
            handler.postDelayed(this, 1000)
        }
    }
    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != permissionAction) return
            val request = pendingUsb ?: return
            if (intent.getStringExtra("usbToken") != request.getString("usbToken")) return
            usbPermissionDenied = usb.deviceList[request.getString("device")]?.let(usb::hasPermission) != true
            finishUsbPermission()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = appearance.nightMode
        setTheme(colorScheme.style)
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[StudioModel::class.java]
        phone = PhoneSensors(this).apply { onGpsFix = { session.gpsFix = it } }
        tab = savedInstanceState?.getString("tab") ?: "Painel"
        savedInstanceState?.getBundle("pageOffsets")?.let { offsets ->
            offsets.keySet().forEach { pageOffsets[it] = offsets.getInt(it) }
        }
        mapQuery = savedInstanceState?.getString("mapQuery").orEmpty()
        settingsQuery = savedInstanceState?.getString("settingsQuery").orEmpty()
        pendingDocument = savedInstanceState?.getInt("document") ?: 0
        if (savedInstanceState?.containsKey("mapFocusZ") == true) {
            session.focusCell = MapGridView.CellKey(
                savedInstanceState.getString("mapFocusZ").orEmpty(),
                savedInstanceState.getInt("mapFocusRow"),
                savedInstanceState.getInt("mapFocusColumn")
            )
        }
        pendingUsb = savedInstanceState?.getBundle("pendingUsb")
        usbPermissionDenied = savedInstanceState?.getBoolean("usbPermissionDenied") == true
        layout = getPreferences(MODE_PRIVATE).getString("layout", "Verde")!!.let { when(it) { "Rally"->"Verde";"Escort"->"Azul";"Mondeo"->"Âmbar";else->it } }
        root = column().apply {
            setBackgroundColor(bg)
            keepScreenOn = appPreferences.getBoolean("keep_screen_on", false)
        }
        snackbarHost = SpeedroidDesign.snackbarHost(this, root)
        snackbarHost.setBackgroundColor(bg)
        setContentView(snackbarHost)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        ContextCompat.registerReceiver(this, usbReceiver, IntentFilter(permissionAction), ContextCompat.RECEIVER_NOT_EXPORTED)
        bindSession()
        render()
        savedInstanceState?.getString("mapId")?.let { id ->
            mapPosition = MapViewport.Position(savedInstanceState.getInt("mapX"), savedInstanceState.getInt("mapY"))
            when {
                id.startsWith("table:") -> session.ini.tables.values.find { it.id == id.removePrefix("table:") }?.let(::tableEditor)
                id.startsWith("curve:") -> session.ini.curves.values.find { it.id == id.removePrefix("curve:") }?.let(::curveEditor)
            }
        }
        if(savedInstanceState?.getBoolean("fullscreen") == true) handler.post { showFullDashboard() }
        if(savedInstanceState?.getBoolean("triggerLogger") == true) handler.post { showTriggerLogger() }
    }
    private fun bindSession() {
        session.listener = {
            if (!isFinishing && !isDestroyed) {
                detail.text = connectionDetail()
                if (session.error != null && session.error != lastError) {
                    lastError = session.error
                    SpeedroidDesign.showSnackbar(snackbarHost, session.error!!)
                }
                burnSheet?.refresh()
                readEcuSheet?.refresh()
                updateReadings()
            }
        }
    }
    override fun onStart() { super.onStart(); phone.start(); handler.post(refresh) }
    override fun onPostResume() {
        super.onPostResume()
        activityResumed = true
        finishUsbPermission()
        if (tab == "Configurações") render()
        handler.post(usbReconnectCheck)
    }
    override fun onPause() {
        activityResumed = false
        handler.removeCallbacks(usbReconnectCheck)
        super.onPause()
    }
    override fun onStop() {
        handler.removeCallbacks(refresh); phone.stop()
        // End acquisition in the foreground; no background location permission is needed.
        if (!isChangingConfigurations) {
            session.background()
        }
        super.onStop()
    }
    override fun onDestroy() { mapDialog?.dismiss(); triggerDialog?.setOnDismissListener(null); triggerDialog?.dismiss(); fullScreenDialog?.dismiss(); usbOptionsDialog?.dismiss(); unregisterReceiver(usbReceiver); session.listener = null; super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("triggerLogger", triggerDialog?.isShowing == true)
        outState.putBoolean("fullscreen", fullScreenDialog?.isShowing == true)
        outState.putString("tab", tab)
        renderedTab?.let { pageOffsets[it] = pageScroll?.scrollY ?: 0 }
        outState.putBundle("pageOffsets", Bundle().apply { pageOffsets.forEach { (name, offset) -> putInt(name, offset) } })
        outState.putString("mapQuery", mapQuery)
        outState.putString("settingsQuery", settingsQuery)
        outState.putString("mapId", mapId)
        session.focusCell?.let {
            outState.putString("mapFocusZ", it.zBins)
            outState.putInt("mapFocusRow", it.row)
            outState.putInt("mapFocusColumn", it.column)
        }
        mapViewport?.position()?.let {
            outState.putInt("mapX", it.x)
            outState.putInt("mapY", it.y)
        }
        outState.putInt("document", pendingDocument)
        outState.putBundle("pendingUsb", pendingUsb)
        outState.putBoolean("usbPermissionDenied", usbPermissionDenied)
        super.onSaveInstanceState(outState)
    }

    private fun dp(n: Int) = SpeedroidDesign.dp(this, n)
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun text(value: String, size: Float = 15f, color: Int = primaryTextColor) =
        SpeedroidDesign.text(this, value, size, color)
    private fun title(value: String) = section(value, content, 27f)
    private fun section(value: String, parent: LinearLayout, size: Float = 17f) {
        parent.addView(SpeedroidDesign.section(this, value, size, primaryTextColor))
    }
    private fun note(value: String) { content.addView(text(value,14f,muted)) }
    private fun shape(color: Int, stroke: Boolean = false, radius: Int = SpeedroidDesign.Radius.CARD) =
        SpeedroidDesign.shape(this, color, borderColor.takeIf { stroke }, radius)
    private fun interactive(color: Int, border: Boolean = false, radius: Int = SpeedroidDesign.Radius.CARD) =
        SpeedroidDesign.ripple(this, appPalette, color, border, radius)
    private fun card(parent: LinearLayout = content) =
        SpeedroidDesign.card(this, parent, appPalette)
    private fun button(
        label: String,
        parent: LinearLayout = content,
        emphasized: Boolean = false,
        action: () -> Unit
    ): Button {
        val style = if (emphasized) SpeedroidDesign.ButtonStyle.FILLED else SpeedroidDesign.ButtonStyle.TONAL
        return SpeedroidDesign.button(this, label, appPalette, style) {
            if (!session.busy) action() else toast("Aguarde a operação atual")
        }.also { button ->
            if (emphasized) button.setTextColor(bg)
            parent.addView(button, LinearLayout.LayoutParams(-1,-2).apply {
                setMargins(0, dp(SpeedroidDesign.Space.TINY + 1), 0, dp(SpeedroidDesign.Space.TINY + 1))
            })
        }
    }
    private fun panes(parent: LinearLayout = content): Pair<LinearLayout, LinearLayout> {
        val first = column()
        val second = column()
        if (wide) {
            val split = row().apply { gravity = Gravity.TOP }
            split.addView(first, LinearLayout.LayoutParams(0, -2, 3f).apply { marginEnd = dp(16) })
            split.addView(second, LinearLayout.LayoutParams(0, -2, 2f))
            parent.addView(split, LinearLayout.LayoutParams(-1, -2))
        } else {
            parent.addView(first, LinearLayout.LayoutParams(-1, -2))
            parent.addView(second, LinearLayout.LayoutParams(-1, -2))
        }
        return first to second
    }

    private fun toast(message: String) { Toast.makeText(this,message,Toast.LENGTH_LONG).show() }
    private fun confirm(title: String, message: String, action: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("Cancelar",null)
            .setPositiveButton("Continuar") { _,_ -> if (!session.busy) action() }.show()
    }
    private fun connectionDetail(): String = when {
        session.busy -> "Operação em andamento…"
        session.transport.isConnected -> session.transport.description()
        model.usbReconnect?.permissionDenied == true -> "Acesso USB recusado · autorize pelo menu Conexão"
        (model.usbReconnect?.attempts ?: 0) >= USB_RECONNECT_ATTEMPTS -> "Reconexão USB pausada · reconecte o cabo"
        model.usbReconnect?.armed == true -> "Aguardando reconexão USB"
        else -> "Definição · ${session.ini.signature}"
    }
    private fun render() {
        renderedTab?.let { pageOffsets[it] = pageScroll?.scrollY ?: 0 }
        renderedTab = tab
        root.removeAllViews()
        liveStrips.clear()
        readouts.clear(); gauge = null; dashView = null; vssStatusText = null; speedText = null; sensorText = null

        val toolbar = MaterialToolbar(this).apply {
            title = getString(R.string.app_name)
            subtitle = session.ini.signature
            setTitleTextColor(secondaryAccent)
            setSubtitleTextColor(muted)
            setBackgroundColor(bg)
            elevation = 0f
            minimumHeight = dp(64)
            status = StatusChip(this@MainActivity)
            addView(status, Toolbar.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, -2))
        detail = text(connectionDetail(), 12f, muted).apply {
            setPadding(dp(16), 0, dp(16), dp(8))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        root.addView(detail)

        val workspace = if (wide) row().apply {
            gravity = Gravity.TOP
            root.addView(this, LinearLayout.LayoutParams(-1, 0, 1f))
        } else root
        val navigation = navigationView()
        if (useNavigationRail) workspace.addView(navigation, LinearLayout.LayoutParams(dp(96), -1))

        val gutter = if (wide) 24 else 16
        content = column().apply { setPadding(dp(gutter), dp(4), dp(gutter), dp(24)) }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(content) }
        pageScroll = scroll
        workspace.addView(scroll, if (wide) LinearLayout.LayoutParams(0, -1, 1f)
            else LinearLayout.LayoutParams(-1, 0, 1f))
        pageOffsets[tab]?.let { offset -> scroll.post { scroll.scrollTo(0, offset) } }
        when(tab) {
            "Painel" -> dashboard()
            "Ajustes" -> ecuAdjustments()
            "Mapas" -> maps()
            "Logs" -> logging()
            "Conexão" -> connections()
            "Configurações" -> appSettings()
        }
        pendingBar = createPendingBar()
        root.addView(pendingBar)
        if (!useNavigationRail) root.addView(navigation, LinearLayout.LayoutParams(-1, -2))
        updateReadings()
    }

    private fun createPendingBar(): LinearLayout {
        val bar = row().apply {
            setBackgroundColor(panel)
            setPadding(dp(SpeedroidDesign.Space.MEDIUM), dp(SpeedroidDesign.Space.SMALL), dp(SpeedroidDesign.Space.MEDIUM), dp(SpeedroidDesign.Space.SMALL))
        }
        pendingSummary = text("", 13f, primaryTextColor)
        bar.addView(pendingSummary, LinearLayout.LayoutParams(0, -2, 1f))
        val review = SpeedroidDesign.button(this, "Revisar", appPalette, SpeedroidDesign.ButtonStyle.TEXT) {
            PendingChangesSheet(this, session, appPalette, onOpenLocation = { location ->
                val table = session.ini.tables.values.firstOrNull {
                    it.zBins == location.zBins &&
                        (it.id == location.table || it.title == location.table)
                }
                if (table == null) {
                    toast("A tabela desta alteração não está disponível no INI atual")
                } else {
                    session.focusCell = MapGridView.CellKey(
                        location.zBins!!, location.row!!, location.column!!
                    )
                    tab = "Mapas"
                    render()
                    tableEditor(table)
                }
            }) {
                render()
                updateReadings()
            }.show()
        }
        bar.addView(review, LinearLayout.LayoutParams(-2, -2))
        val burn = SpeedroidDesign.button(this, "Gravar", appPalette, SpeedroidDesign.ButtonStyle.OUTLINE) {
            showBurnSheet()
        }
        burn.contentDescription = "Revisar e gravar as alterações pendentes na ECU"
        bar.addView(burn, LinearLayout.LayoutParams(-2, -2))
        return bar
    }

    private fun showBurnSheet() {
        val sheet = BurnSheet(this, session, appPalette) { onVerified ->
            session.runOperation(
                { session.transport.burnDirty() },
                {
                    session.clearTuningJournal()
                    burnSheet = null
                    render()
                    session.runOperation({ session.saveSession() })
                    onVerified()
                },
                { session.discardVerifiedTuningPages() }
            )
        }
        burnSheet = sheet
        sheet.show()
    }

    private fun showReadEcuSheet() {
        val sheet = ReadEcuSheet(
            this,
            session,
            appPalette,
            onSaveCopy = { createDocument(EXPORT_MSQ, "application/xml", "speedroid-antes-da-leitura.msq") },
            onRead = { onSuccess ->
                session.runOperation({ session.transport.downloadPages() }, {
                    session.clearTuningJournal()
                    readEcuSheet = null
                    render()
                    session.runOperation({ session.saveSession() })
                    onSuccess()
                })
            }
        )
        readEcuSheet = sheet
        sheet.show()
    }

    private fun navigationDestinations() = listOf(
        "Painel" to R.drawable.ic_nav_panel,
        "Ajustes" to R.drawable.ic_nav_adjustments,
        "Mapas" to R.drawable.ic_nav_maps,
        "Logs" to R.drawable.ic_nav_logs,
        "Conexão" to R.drawable.ic_nav_connection,
        "Configurações" to R.drawable.ic_nav_settings
    )

    private fun navigationView(): View {
        val destinations = navigationDestinations()
        val iconAndTextColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
            intArrayOf(accent, muted)
        )
        if (useNavigationRail) {
            return NavigationRailView(this).apply {
                menu.clear()
                destinations.forEachIndexed { index, (label, icon) ->
                    menu.add(Menu.NONE, index + 1, index, label)
                        .setIcon(icon)
                        .setContentDescription(label)
                }
                labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED
                itemIconTintList = iconAndTextColors
                itemTextColor = iconAndTextColors
                selectedItemId = (destinations.indexOfFirst { it.first == tab } + 1).coerceAtLeast(1)
                setOnItemSelectedListener { item ->
                    val selected = destinations.getOrNull(item.itemId - 1)?.first
                    if (selected != null && selected != tab) {
                        tab = selected
                        handler.post { if (!isFinishing && !isDestroyed) render() }
                    }
                    true
                }
            }
        }

        return TabLayout(this).apply {
            // Keep all six destinations visible and directly tappable on phone widths.
            tabMode = TabLayout.MODE_FIXED
            tabGravity = TabLayout.GRAVITY_FILL
            setBackgroundColor(panel)
            setTabTextColors(muted, accent)
            setTabIconTint(iconAndTextColors)
            destinations.forEach { (label, icon) ->
                addTab(newTab()
                    .setText(label)
                    .setIcon(AppCompatResources.getDrawable(this@MainActivity, icon))
                    .setContentDescription(label), label == tab)
            }
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(selected: TabLayout.Tab) {
                    val destination = selected.contentDescription?.toString() ?: selected.text?.toString()
                    if (!destination.isNullOrBlank() && destination != tab) {
                        tab = destination
                        handler.post { if (!isFinishing && !isDestroyed) render() }
                    }
                }
                override fun onTabUnselected(selected: TabLayout.Tab) = Unit
                override fun onTabReselected(selected: TabLayout.Tab) = Unit
            })
        }
    }

    private fun addLiveStrip(parent: LinearLayout): LiveStrip {
        val strip = LiveStrip(this, session, appPalette)
        liveStrips += strip
        parent.addView(strip, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, dp(SpeedroidDesign.Space.SMALL), 0, dp(SpeedroidDesign.Space.MEDIUM))
        })
        return strip
    }
    private fun newDashView(entry: DashboardStore.Entry, fullscreen: Boolean = false): PanelSurface {
        val history=session.dashHistories.getOrPut(entry.id) { DashHistory() }
        val fullscreenPalette = appPalette.takeIf { fullscreen }
        entry.vehicle?.let { model ->
            val telemetry=VehicleTelemetry(session::channel) { name ->
                if((name=="vss" || name=="vehicleSpeed") && session.gpsVssEnabled) "km/h" else session.ini.channel(name)?.units ?: ""
            }
            return VehiclePanelView(this,model,telemetry,history,dashboardPalette,needleColor,fullscreenPalette)
        }
        val signals = DashTelemetry(session::channel,
            { name -> if(session.ini.constant(name)!=null) session.ecu.get(name) else null },
            { session.gpsFix }, { SystemClock.elapsedRealtime() }, { session.fresh }, { session.recording }, { session.connectionProgress })
        // The Sweep arc has an empty upper-left corner inside its rectangular bounds.
        val statusSlot = if (entry.id == "Speeduino_Sweep.dash") DashGeometry.Box(128.0, 5.0, 134.0, 37.0) else null
        return DashView(
            this, entry.definition, signals, { value, fallback -> session.ecu.num(value, fallback) },
            ::dashboardAction, ::toast, history, dashboardPalette, needleColor, fullscreenPalette, statusSlot
        )
    }
    private fun dashboard() {
        val store=session.dashboards
        val options=store.entries.map { it.label }+"Painel nativo"
        val ids=store.entries.map { it.id }+"native"
        val selected=ids.indexOf(store.selectedId).coerceAtLeast(0)
        val top=row()
        top.addView(text("Painel",22f),LinearLayout.LayoutParams(0,-2,1f))
        val selector=Spinner(this).apply {
            contentDescription="Selecionar painel"
            adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,options)
            setSelection(selected)
            onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long) {
                    if(store.selectedId!=ids[position]) { store.selectedId=ids[position];render() }
                }
                override fun onNothingSelected(parent:AdapterView<*>?) { }
            }
        }
        top.addView(selector,LinearLayout.LayoutParams(0,-2,2f));content.addView(top)
        if(store.selectedId=="native") {
            nativeDashboard()
            button("Importar painel (.dash ou RealDash)") { openDocument(IMPORT_DASH,"*/*") }
            return
        }
        val entry=store.entries.getOrNull(selected) ?: return
        val (instruments, actions) = panes()
        dashView=newDashView(entry)
        instruments.addView(dashView?.view,LinearLayout.LayoutParams(-1,-2))
        button("Tela cheia", instruments, emphasized = true) { showFullDashboard() }
        val phoneCard=card(actions)
        section("Velocidade e sensores", phoneCard)
        val speedLine=if (wide) column() else row()
        speedText=text("— km/h",26f,secondaryAccent)
        speedLine.addView(speedText, if (wide) LinearLayout.LayoutParams(-1,-2) else LinearLayout.LayoutParams(0,-2,1f))
        sensorText=text(phone.gpsStatus,12f,muted)
        speedLine.addView(sensorText, if (wide) LinearLayout.LayoutParams(-1,-2) else LinearLayout.LayoutParams(0,-2,1f));phoneCard.addView(speedLine)
        vssStatusText=text(vssStatus(),12f,muted);phoneCard.addView(vssStatusText)
        button("VSS Mode e GPS",phoneCard) { editVss {} }
        button("Autorizar GPS e sensores",phoneCard) { locationPermission() }
        button("Importar painel (.dash ou RealDash)", actions) { openDocument(IMPORT_DASH,"*/*") }
        button("Detalhes do painel", actions) {
            val definition=entry.definition
            val format = when {
                entry.vehicle != null -> "Painel personalizado"
                entry.isRealDash -> "Arquivo RealDash"
                else -> "Arquivo .dash"
            }
            val signature = definition.firmwareSignature().takeIf { it.isNotBlank() }
                ?.let { "\nFirmware do desenho: $it" }.orEmpty()
            val info=if(entry.vehicle!=null) "${entry.label}\n\n${entry.vehicle.description}\n\nDesenho vetorial original do TunerSpeeduino, com fontes DejaVu incorporadas. A velocidade acompanha a fonte VSS selecionada, incluindo GPS. Sensores sem leitura permanecem indisponíveis." else "${entry.label}\n${definition.components().size} componentes · ${definition.resources().size} recursos embutidos$signature\n\n"+
                (dashView?.diagnostics?.joinToString("\n")?.ifBlank { "Todos os pintores e recursos do arquivo foram reconhecidos." } ?: "")+
                "\n\nToque no ícone de log para gravar. Segure um instrumento para inspecionar. Use dois dedos para ampliar; toque duas vezes para restaurar a escala."
            AlertDialog.Builder(this).setTitle(format).setMessage(info).setPositiveButton("Fechar",null).show()
        }
        button("Mínimos / máximos do painel", actions) {
            AlertDialog.Builder(this).setTitle("Sessão do painel").setMessage(dashView?.extrema()?.joinToString("\n").orEmpty().ifBlank { "Sem dados disponíveis" })
                .setPositiveButton("Fechar",null).setNeutralButton("Zerar") { _,_ -> dashView?.resetHistory();fullDashView?.resetHistory() }.show()
        }
    }
    private fun dashboardAction(command:String) {
        if(session.busy) { toast("Aguarde a operação atual");return }
        fun toggle() {
            toggleRecording()
            if(fullScreenDialog?.isShowing==true)fullDashView?.refresh() else dashView?.refresh()
            toast(if(session.recording) "Gravação iniciada" else "Gravação parada")
        }
        when(command) {
            "toggleDatalogging" -> toggle()
            "toggleDatalogging?" -> confirm("Registro de dados",if(session.recording) "Parar a gravação?" else "Iniciar gravação CSV?") { toggle() }
            else -> toast("Ação do painel não disponível: $command")
        }
    }
    private fun showFullDashboard() {
        if(fullScreenDialog?.isShowing==true)return
        val entry=session.dashboards.entries.firstOrNull { it.id==session.dashboards.selectedId } ?: return
        val dialog=android.app.Dialog(this, colorScheme.style)
        val frame = FrameLayout(this)
        val view = newDashView(entry, fullscreen = true)
        fullDashView = view

        val vss = vssStatus()
        val indicator = view.statusIndicator
        val connectionStatus = if (indicator != null) {
            indicator.update(status.text.toString(), vss, status.currentTextColor)
            frame.addView(view.view, FrameLayout.LayoutParams(-1, -1))
            null
        } else {
            val footer = text("${status.text} · $vss", 11f, muted).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setBackgroundColor(panel)
            }
            frame.addView(column().apply {
                addView(view.view, LinearLayout.LayoutParams(-1, 0, 1f))
                addView(footer, LinearLayout.LayoutParams(-1, -2))
            }, FrameLayout.LayoutParams(-1, -1))
            footer
        }
        fullScreenStatus = connectionStatus

        val close=Button(this).apply {
            text="×";contentDescription="Sair da tela cheia";textSize=24f;setTextColor(bg);background=interactive(secondaryAccent)
            setOnClickListener { dialog.dismiss() }
        }
        val controls = row().apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            addView(close, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        frame.addView(controls, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        ViewCompat.setOnApplyWindowInsetsListener(frame) { _, insets ->
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.mandatorySystemGestures()
            )
            connectionStatus?.setPadding(
                cutout.left + dp(8), dp(4), cutout.right + dp(60), cutout.bottom + dp(4)
            )
            controls.setPadding(safe.left + dp(8), 0, safe.right + dp(8), safe.bottom + dp(8))
            insets
        }
        dialog.setContentView(frame)
        dialog.setOnDismissListener { fullDashView=null;fullScreenDialog=null;fullScreenStatus=null }
        dialog.show();fullScreenDialog=dialog
        dialog.window?.let { window ->
            window.setLayout(-1,-1);window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.setDecorFitsSystemWindows(window,false)
            if (Build.VERSION.SDK_INT >= 28) {
                val mode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = mode }
            }
            WindowCompat.getInsetsController(window,frame).apply {
                systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    private fun vssStatus():String {
        if(!session.gpsVssEnabled)return "VSS: ECU · ${session.ecu.display("vssMode")}"
        val description=when(session.gpsVssStatus) {
            GpsVssBridge.Status.ACTIVE -> "enviando à ECU a 5 Hz"
            GpsVssBridge.Status.NO_FIX -> "ECU em espera por GPS válido"
            GpsVssBridge.Status.UNSUPPORTED -> "ECU precisa da extensão GPS VSS"
            GpsVssBridge.Status.CONFIGURATION_REQUIRED -> "grave VSS Mode = CAN/Serial/Analog na ECU"
            GpsVssBridge.Status.NEGOTIATING -> "verificando suporte da ECU"
            else -> "aguardando conexão com a ECU"
        }
        val reported=if(session.fresh)session.ecu.channels()["vss"]?.let { " · retorno ECU: ${fmt(it)} km/h" } ?: "" else ""
        return "VSS: GPS do celular · $description$reported"
    }
    private fun editVss(after:()->Unit) {
        val constant=session.ini.constant("vssMode") ?: run { toast("O INI atual não define VSS Mode");return }
        val native=session.ecu.visibleOptions(constant)
        val selected=if(session.gpsVssEnabled)native.size else session.ecu.visibleOptionIndex(constant,session.ecu.get("vssMode"))
        AlertDialog.Builder(this).setTitle("VSS Mode").setSingleChoiceItems((native+"GPS do celular → ECU").toTypedArray(),selected) { dialog,index ->
            if(!session.busy) {
                if(index==native.size) {
                    session.selectGpsVss(true)
                    toast("GPS selecionado. A ECU precisa da extensão GPS VSS e do modo CAN/Serial/Analog gravado.")
                } else {
                    session.selectGpsVss(false)
                    session.editConstant(constant, 0, session.ecu.actualOptionIndex(constant,index).toDouble(), "VSS Mode")
                }
                after()
            }
            dialog.dismiss()
        }.setNegativeButton("Cancelar",null).show()
    }
    private fun nativeDashboard() {
        val top = row()
        top.addView(text("Instrumentos",25f),LinearLayout.LayoutParams(0,-2,1f))
        val instrument = GaugeView(this, primaryTextColor, muted, borderColor, errorColor)
        gauge = instrument
        val selectedColor = needleColor ?: dashboardPalette?.secondary
        if (selectedColor != null) {
            instrument.accent = selectedColor
        } else {
            val options = listOf("Verde", "Azul", "Âmbar")
            val styles = Spinner(this).apply {
                contentDescription = "Cor do painel nativo"
                adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, options)
                setSelection(options.indexOf(layout).coerceAtLeast(0))
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        layout = options[position]
                        getPreferences(MODE_PRIVATE).edit().putString("layout", layout).apply()
                        instrument.accent = when (layout) {
                            "Azul" -> Color.rgb(112,178,255)
                            "Âmbar" -> Color.rgb(255,186,91)
                            else -> accent
                        }
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }
            }
            top.addView(styles)
        }
        content.addView(top)
        val instrumentCard = card()
        instrumentCard.addView(instrument,LinearLayout.LayoutParams(-1,dp(if (wide) 176 else 245)))
        val speedRow=row()
        val speedBox=column()
        speedBox.addView(text("VELOCIDADE DO CELULAR",11f,muted))
        speedText=text("— km/h",36f,secondaryAccent); speedBox.addView(speedText)
        speedRow.addView(speedBox,LinearLayout.LayoutParams(0,-2,1f))
        sensorText=text("Aguardando GPS",12f,muted); sensorText!!.gravity=Gravity.END
        speedRow.addView(sensorText,LinearLayout.LayoutParams(0,-2,1f)); instrumentCard.addView(speedRow)
        val cells=listOf("map" to "MAP · kPa","tps" to "TPS · %","afr" to "AFR","coolant" to "Motor · °C","iat" to "Admissão · °C","batteryVoltage" to "Bateria · V","advance" to "Avanço · °","pulseWidth" to "Injeção · ms")
        cells.chunked(if (wide) 4 else 2).forEach { pair ->
            val line=row()
            pair.forEach { (key,label) ->
                val box=column().apply { background=shape(panel); setPadding(dp(12),dp(10),dp(12),dp(10)) }
                box.addView(text(label,12f,muted)); val number=text("—",26f); box.addView(number)
                readouts[key]=number
                line.addView(box,LinearLayout.LayoutParams(0,-2,1f).apply { setMargins(dp(3),dp(3),dp(3),dp(3)) })
            }
            content.addView(line)
        }
        button("Mínimos / máximos da sessão") {
            AlertDialog.Builder(this).setTitle("Mínimos / máximos")
                .setMessage(if(extrema.isEmpty()) "Sem dados da ECU" else extrema.entries.joinToString("\n") { "${it.key}: ${fmt(it.value.first)} / ${fmt(it.value.second)}" })
                .setPositiveButton("Fechar",null).setNeutralButton("Zerar") { _,_ -> extrema.clear() }.show()
        }
        button("Autorizar GPS e sensores") { locationPermission() }
        note("GPS é a referência de velocidade. A estimativa inercial usa até 2 s entre leituras GPS válidas; fixe o celular no veículo. Sem sinal, a velocidade fica indisponível após 6 s.")
        button("Todos os canais ao vivo", emphasized = true) { showChannels() }
    }
    private fun fmt(value: Double) = String.format(Locale.getDefault(),"%.1f",value)
    private fun updateReadings() {
        if (!::status.isInitialized) return
        val dirtyPageCount = session.ecu.dirtyPages().count { it >= 0 }
        pendingBar?.visibility = if (dirtyPageCount > 0) View.VISIBLE else View.GONE
        pendingSummary?.text = "$dirtyPageCount página(s) pendente(s)"
        val connectionState = status.render(session, appPalette)
        val state = connectionState.panelLabel
        val statusColor = status.currentTextColor
        val connection = (if (session.ecu.isDirty) "Alterações pendentes · " else "") + connectionDetail()
        if (detail.text.toString() != connection) detail.text = connection
        val vss = vssStatus()
        if (fullScreenDialog?.isShowing == true) {
            fullDashView?.statusIndicator?.update(state, vss, statusColor)
            fullScreenStatus?.let { footer ->
                val description = "$state · $vss"
                if (footer.text.toString() != description) footer.text = description
            }
            fullDashView?.refresh()
        } else dashView?.refresh()
        vssStatusText?.text=vss
        gauge?.value=session.channel("rpm")
        val now=SystemClock.elapsedRealtime()
        liveStrips.forEach { it.refresh(now) }
        readEcuSheet?.refresh()
        val speed=phone.speed.reading(now)
        speedText?.text=speed?.let { "${fmt(it.kmh)} km/h" } ?: "— km/h"
        sensorText?.text="${speed?.source ?: phone.gpsStatus}\n${phone.acceleration?.let { "${fmt(it)} m/s²" } ?: if(phone.hasAccelerometer) "Aguardando acelerômetro" else "Aceleração indisponível"}"
        readouts.forEach { (key,view) ->
            if (key == "logCount") return@forEach
            val value=when(key) {
                "coolant" -> session.channel("coolantRaw")?.minus(40)
                "iat" -> session.channel("iatRaw")?.minus(40)
                else -> session.channel(key)
            }
            view.text=value?.let(::fmt) ?: "—"
            value?.let { v -> val old=extrema[key]; extrema[key]=if(old==null) v to v else min(old.first,v) to max(old.second,v) }
        }
        updateTriggerLogger()
        if (session.recording && now-lastLog>=200) {
            lastLog=now
            val gps=phone.speed.gpsKmh(now)
            val values=Telemetry.logValues((now-session.logStart)/1000.0, session::channel, gps, phone.acceleration, speed?.kmh)
            if(!session.log.append(values)) { session.recording=false; toast("Limite de 60.000 amostras atingido. Exporte ou limpe o log.") }
        }
        if(tab=="Logs") readouts["logCount"]?.text="${session.log.size} amostras · ${if(session.recording) "GRAVANDO" else "parado"}"
    }
    private fun showChannels() {
        val snapshot=session.ini.channels.values.joinToString("\n") { c -> "${c.name}: ${session.channel(c.name)?.let(::fmt) ?: "—"} ${c.units}" }
        AlertDialog.Builder(this).setTitle("Canais · leitura atual").setMessage(snapshot).setPositiveButton("Fechar",null).show()
    }

    private fun ecuAdjustments() {
        title("Ajustes da ECU")
        val (parameters, tools) = panes()
        val ecuActions = card(tools)
        section("Memória da ECU", ecuActions)
        ecuActions.addView(text("Edite na cópia local. Grave na ECU para transmitir e verificar as páginas alteradas.", 13f, muted))
        button("Gravar na ECU", ecuActions) { showBurnSheet() }
        button("Ler novamente da ECU", ecuActions) { showReadEcuSheet() }
        val fileRow=card(tools)
        section("Ferramentas de ajuste", fileRow)
        button("VSS Mode e GPS",fileRow) { editVss {} }
        button("Arquivos do projeto",fileRow) { tab = "Configurações"; render() }
        button("Calculadora de combustível requerido",fileRow) { requiredFuel() }
        section("Parâmetros", parameters)
        val search = searchField("Buscar parâmetro ou diálogo", settingsQuery)
        parameters.addView(search, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, dp(SpeedroidDesign.Space.MEDIUM), 0, dp(SpeedroidDesign.Space.MEDIUM))
        })
        val searchInput = search.editText!!
        val list=column(); parameters.addView(list)
        fun populate(query:String) {
            settingsQuery = query
            list.removeAllViews()
            val nested=session.ini.dialogs.values.flatMap { it.items }.filter { it.type==IniModel.Item.Type.PANEL }.map { it.constant }.toSet()
            val dialogs=session.ini.dialogs.values.filter {
                if(query.isBlank()) it.name !in nested && it.items.isNotEmpty()
                else it.title.contains(query,true) || it.name.contains(query,true)
            }
            dialogs.forEach { d -> button(d.title.ifBlank { d.name },list) { showIniDialog(d.name) } }
            if(query.isNotBlank()) session.ini.constants.values.filter { !it.isArray && it.name.contains(query,true) }.forEach { c ->
                button("${c.name} · ${session.ecu.display(c.name)} ${session.ecu.units(c)}",list) { edit(c,0) { populate(searchInput.text.toString()) } }
            }
            if (list.childCount == 0) list.addView(text("Nenhum parâmetro encontrado.", 14f, muted))
        }
        searchInput.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) { }
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) { populate(s.toString()) }
            override fun afterTextChanged(s:Editable?) { }
        }); populate(settingsQuery)
    }
    private fun showIniDialog(id: String) {
        val body=column().apply { setPadding(dp(16),dp(8),dp(16),dp(16)) }
        val seen=mutableSetOf<String>()
        lateinit var populate: () -> Unit
        fun addDialog(name:String,depth:Int) {
            if(depth>8 || !seen.add(name)) return
            val dialog=session.ini.dialogs[name]
            if(dialog==null) {
                session.ini.tables[name]?.let { table -> button(table.title.ifBlank { table.id },body) { tableEditor(table) }; return }
                session.ini.curves[name]?.let { curve -> button(curve.title.ifBlank { curve.id },body) { curveEditor(curve) }; return }
                body.addView(text("Painel $name não disponível neste INI",13f,muted)); return
            }
            dialog.items.forEach { item ->
                if(item.vis.isNotBlank() && !session.ecu.test(item.vis)) return@forEach
                when(item.type) {
                    IniModel.Item.Type.PANEL -> addDialog(item.constant,depth+1)
                    IniModel.Item.Type.FIELD, IniModel.Item.Type.SLIDER -> {
                        val c=session.ini.constant(item.constant)
                        if(c!=null) {
                            fun label() = "${item.label.ifBlank { c.name }}: ${if(c.name=="vssMode" && session.gpsVssEnabled) "GPS do celular → ECU" else session.ecu.display(c.name)} ${session.ecu.units(c)}"
                            button(label(),body) {
                                if(item.enable.isBlank() || session.ecu.test(item.enable)) edit(c,0) { populate() }
                                else toast("Campo desabilitado pelas condições do INI")
                            }
                        }
                    }
                    IniModel.Item.Type.COMMAND -> button(item.label.ifBlank { item.command },body) {
                        when {
                            item.command=="reqFuelCalc" -> requiredFuel()
                            item.command.startsWith("url:") -> runCatching {
                                startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(item.command.removePrefix("url:"))))
                            }.onFailure { toast("Não foi possível abrir a ajuda: ${it.message}") }
                            else -> confirm("Executar comando",item.label.ifBlank { item.command }) { session.runOperation({ session.transport.sendCommand(item.command) }) }
                        }
                    }
                    IniModel.Item.Type.LABEL, IniModel.Item.Type.TEXT -> body.addView(text(item.label,14f,muted))
                    IniModel.Item.Type.DISPLAY_ONLY -> body.addView(text("${item.label}: ${session.ecu.display(item.constant)}",14f))
                    else -> body.addView(text("${item.label.ifBlank { item.type.name }} · ${item.constant}",13f,muted))
                }
            }
        }
        populate = { body.removeAllViews(); seen.clear(); addDialog(id,0) }
        populate()
        AlertDialog.Builder(this).setTitle(session.ini.dialogs[id]?.title ?: id)
            .setView(ScrollView(this).apply { addView(body) }).setPositiveButton("Fechar",null).show()
    }
    private fun edit(
        c: IniModel.Constant,
        index: Int,
        coordinates: String? = null,
        location: TuningJournal.Location? = null,
        after: () -> Unit
    ) {
        if(session.busy) { toast("Aguarde a operação atual"); return }
        if(c.name=="vssMode") { editVss(after);return }
        if(c.isBits && c.options.isNotEmpty()) {
            val options=session.ecu.visibleOptions(c)
            AlertDialog.Builder(this).setTitle(c.name).setSingleChoiceItems(options.toTypedArray(),session.ecu.visibleOptionIndex(c,session.ecu.get(c,index))) { dialog,selected ->
                if(!session.busy) {
                    session.editConstant(c, index, session.ecu.actualOptionIndex(c,selected).toDouble(), c.name, location)
                    after()
                }
                dialog.dismiss()
            }.setNegativeButton("Cancelar",null).show(); return
        }
        val input=EditText(this).apply {
            inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            setText(session.ecu.get(c,index).toString()); selectAll()
        }
        val low=session.ecu.num(c.loRaw,Double.NaN); val high=session.ecu.num(c.hiRaw,Double.NaN)
        val dialog=AlertDialog.Builder(this).setTitle("${c.name}${if(c.isArray) " [$index]" else ""}")
            .setMessage(listOfNotNull(coordinates, session.ecu.units(c).takeIf { it.isNotBlank() },
                if (low.isFinite() && high.isFinite() && high > low) "Faixa: ${session.ecu.format(c, low)} a ${session.ecu.format(c, high)}" else null)
                .joinToString("\n").ifBlank { "Informe o novo valor." }).setView(input)
            .setNegativeButton("Cancelar",null).setPositiveButton("Aplicar",null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value=input.text.toString().replace(',','.').toDoubleOrNull()
                if(value==null || !value.isFinite() || (high>low && value !in low..high)) input.error="Informe um valor dentro da faixa"
                else if(session.busy) input.error="Aguarde a operação atual"
                else {
                    session.editConstant(c, index, value, coordinates ?: c.name, location)
                    after()
                    dialog.dismiss()
                }
            }
        }; dialog.show()
    }
    private fun searchField(label: String, query: String): TextInputLayout =
        SpeedroidDesign.searchField(this, label, query, appPalette)

    private enum class MapGroup(val label: String) {
        FUEL("Combustível e mistura"), IGNITION("Ignição"), BOOST("Pressão de turbo"), OTHER("Outras tabelas")
    }

    private fun mapGroup(zBins: String): MapGroup {
        val key = zBins.lowercase(Locale.ROOT)
        return when {
            key.startsWith("vetable") || key.startsWith("fueltrim") ||
                key in setOf("afrtable", "lambdatable", "stagingtable") -> MapGroup.FUEL
            key.startsWith("advtable") -> MapGroup.IGNITION
            key.startsWith("boosttable") -> MapGroup.BOOST
            else -> MapGroup.OTHER
        }
    }

    private fun maps() {
        title("Mapas e curvas")
        addLiveStrip(content)
        val search = searchField("Buscar mapa ou curva", mapQuery)
        content.addView(search, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(0, dp(SpeedroidDesign.Space.MEDIUM), 0, dp(SpeedroidDesign.Space.MEDIUM))
        })
        val searchInput = search.editText!!
        val results = column().also { content.addView(it) }
        val tables = session.ini.tables.values.distinctBy { it.zBins }
        fun populate(query: String) {
            mapQuery = query
            val filter = query.trim()
            results.removeAllViews()
            val foundTables = tables.filter {
                it.title.contains(filter, true) || it.id.contains(filter, true) || it.zBins.contains(filter, true)
            }
            val foundCurves = session.ini.curves.values.filter {
                it.title.contains(filter, true) || it.id.contains(filter, true) || it.yBins.contains(filter, true)
            }
            if (foundTables.isEmpty() && foundCurves.isEmpty()) {
                results.addView(text("Nenhum mapa ou curva encontrado.", 14f, muted))
                return
            }
            val (tableList, curveList) = if (foundTables.isNotEmpty() && foundCurves.isNotEmpty()) panes(results) else results to results
            if (foundTables.isNotEmpty()) {
                foundTables.groupBy { mapGroup(it.zBins) }.toSortedMap().forEach { (group, entries) ->
                    section(group.label, tableList)
                    entries.forEach { table -> button(table.title.ifBlank { table.id }, tableList) { tableEditor(table) } }
                }
            }
            if (foundCurves.isNotEmpty()) {
                section("Curvas", curveList)
                foundCurves.forEach { curve -> button(curve.title.ifBlank { curve.id }, curveList) { curveEditor(curve) } }
            }
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = populate(s.toString())
            override fun afterTextChanged(s: Editable?) = Unit
        })
        populate(mapQuery)
    }

    private fun fittedMap(
        id: String,
        title: String,
        help: String,
        legend: View? = null,
        build: (MapViewport) -> Unit
    ) {
        val dialog = android.app.Dialog(this, colorScheme.style)
        val frame = column().apply { setBackgroundColor(bg) }
        val heading = row().apply { gravity = Gravity.CENTER_VERTICAL }
        heading.addView(text(title, 19f).apply {
            typeface = Typeface.DEFAULT_BOLD
            ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(Button(this).apply {
            text = "Fechar"
            isAllCaps = false
            setTextColor(bg)
            background = interactive(secondaryAccent)
            minHeight = dp(48)
            setOnClickListener { dialog.dismiss() }
        })
        frame.addView(heading)
        frame.addView(text(help, 13f, muted))
        val editorLiveStrip = addLiveStrip(frame)
        legend?.let { frame.addView(it) }
        val viewport = MapViewport(this)
        frame.keepScreenOn = root.keepScreenOn
        frame.addView(viewport, LinearLayout.LayoutParams(-1, 0, 1f))
        build(viewport)
        viewport.restore(mapPosition ?: MapViewport.Position(0, if (id.startsWith("table:")) Int.MAX_VALUE else 0))
        dialog.setContentView(frame)
        ViewCompat.setOnApplyWindowInsetsListener(frame) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left + dp(8), bars.top, bars.right + dp(8), bars.bottom + dp(8))
            insets
        }
        mapId = id
        mapDialog = dialog
        mapViewport = viewport
        dialog.setOnDismissListener {
            liveStrips.remove(editorLiveStrip)
            mapDialog = null
            mapId = null
            mapViewport = null
            mapPosition = null
        }
        dialog.show()
        dialog.window?.setLayout(-1, -1)
    }

    private fun mapCell(label: String, color: Int, description: String, fill: Int = panel,
                        action: (() -> Unit)? = null): TextView {
        val cell = if (action == null) TextView(this) else Button(this).apply {
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setOnClickListener {
                if (session.busy) toast("Aguarde a operação atual") else action()
            }
        }
        return cell.apply {
            text = label
            textSize = 14f
            setTextColor(color)
            gravity = Gravity.CENTER
            typeface = Typeface.MONOSPACE
            setPadding(dp(4), 0, dp(4), 0)
            contentDescription = description
            background = if (action == null) shape(fill, radius = 6) else interactive(fill, radius = 6)
        }
    }

    private fun mapScale(name: String) = column().apply {
        addView(View(this@MainActivity).apply {
            val mid = MapPalette.color(.5, 0.0, 1.0, name, appPalette)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    MapPalette.color(0.0, 0.0, 1.0, name, appPalette),
                    mid,
                    MapPalette.color(1.0, 0.0, 1.0, name, appPalette)
                )
            ).apply { cornerRadius = dp(4).toFloat() }
        }, LinearLayout.LayoutParams(-1, dp(10)))
        addView(text("", 12f, muted).apply {
            tag = "mapScaleLegend"
            gravity = Gravity.CENTER
        })
    }

    private fun tableEditor(table: IniModel.Table) {
        val c = session.ini.constant(table.zBins) ?: return
        val xAxis = session.ini.constant(table.xBins)
        val yAxis = session.ini.constant(table.yBins)
        val units = session.ecu.units(c)
        val help = "${table.yLabel} ↑  ·  ${table.xLabel} →" +
            (if (units.isBlank()) "" else "  ·  $units") + "\nDeslize pela grade. Toque em um valor para editar."
        val scale = mapScale(c.name)
        fittedMap("table:${table.id}", table.title.ifBlank { table.id }, help, scale) { viewport ->
            fun populate() {
                val position = viewport.position()
                val xs = session.ecu.array(table.xBins)
                val ys = session.ecu.array(table.yBins)
                fun axisLabel(axis: IniModel.Constant?, value: Double) = axis?.let { session.ecu.format(it, value) } ?: fmt(value)
                val cols = (0 until c.cols()).sortedBy { xs.getOrElse(it) { it.toDouble() } }
                val rows = (0 until c.rows()).sortedByDescending { ys.getOrElse(it) { it.toDouble() } }
                val values = rows.flatMap { y -> cols.map { x -> session.ecu.get(c, y * c.cols() + x) } }.filter { it.isFinite() }
                val lo = values.minOrNull() ?: 0.0
                val span = (values.maxOrNull() ?: lo) - lo
                scale.findViewWithTag<TextView>("mapScaleLegend")?.text =
                    MapPalette.legend(lo, values.maxOrNull() ?: lo, units)

                fun header(axis: IniModel.Constant?, name: String, index: Int, value: Double, color: Int): TextView {
                    val label = axisLabel(axis, value)
                    return mapCell(label, color, "$name [$index], $label", ColorUtils.blendARGB(panel, color, .12f), axis?.let {
                        { edit(it, index, "$name · $label") { populate() } }
                    })
                }

                var mapGridRef: MapGridView? = null
                val columnHeaders = cols.map { x ->
                    header(xAxis, table.xBins, x, xs.getOrElse(x) { x.toDouble() }, secondaryAccent).apply {
                        setOnLongClickListener {
                            mapGridRef?.selectColumn(x)
                            true
                        }
                    }
                }
                val rowHeaders = rows.map { y ->
                    header(yAxis, table.yBins, y, ys.getOrElse(y) { y.toDouble() }, accent).apply {
                        setOnLongClickListener {
                            mapGridRef?.selectRow(y)
                            true
                        }
                    }
                }
                val gridCells = rows.mapIndexed { displayRow, y ->
                    cols.mapIndexed { displayColumn, x ->
                            val index = y * c.cols() + x
                            val value = session.ecu.get(c, index)
                            val fill = MapPalette.color(value, lo, lo + span, c.name, appPalette)
                            val ink = if (ColorUtils.calculateContrast(primaryTextColor, fill) >= 4.5) {
                                primaryTextColor
                            } else if (ColorUtils.calculateContrast(Color.BLACK, fill) >
                                ColorUtils.calculateContrast(Color.WHITE, fill)
                            ) Color.BLACK else Color.WHITE
                            val xValue = xs.getOrElse(x) { x.toDouble() }
                            val yValue = ys.getOrElse(y) { y.toDouble() }
                            val label = session.ecu.format(c, value)
                            val coordinates = "${table.xLabel} ${axisLabel(xAxis, xValue)} · ${table.yLabel} ${axisLabel(yAxis, yValue)}"
                            val location = TuningJournal.Location(
                                table = table.title.ifBlank { table.id }, zBins = c.name,
                                row = y, column = x,
                                description = "linha ${y + 1}, coluna ${x + 1}"
                            )
                            MapGridView.Cell(
                                key = MapGridView.CellKey(c.name, y, x),
                                index = index,
                                label = label,
                                description = "${c.name}, ${table.xLabel} $xValue, ${table.yLabel} $yValue, valor $label${if (units.isBlank()) "" else " $units"}",
                                fillColor = fill,
                                textColor = ink,
                                path = coordinates,
                                location = location
                            )
                        }
                }
                val grid = MapGridView(
                    this,
                    c.name,
                    gridCells,
                    appPalette,
                    initialSelection = session.mapSelections[table.id].orEmpty(),
                    initialFocus = session.focusCell?.takeIf { it.zBins == c.name },
                    onSelectionChanged = { session.mapSelections[table.id] = it },
                    onFocusConsumed = { session.focusCell = null },
                    onCellTap = { cell ->
                        if (session.busy) toast("Aguarde a operação atual")
                        else {
                            val selected = session.mapSelections[table.id].orEmpty()
                                .filter { it.zBins == c.name }
                            val low = session.ecu.num(c.loRaw, Double.NaN).takeIf { it.isFinite() }
                            val high = session.ecu.num(c.hiRaw, Double.NaN).takeIf { it.isFinite() }
                            CellEditorSheet(
                                context = this,
                                palette = appPalette,
                                title = cell.path,
                                initialValue = session.ecu.get(c, cell.index),
                                units = session.ecu.units(c),
                                low = low,
                                high = high,
                                selectionSize = selected.size
                            ) { value, applySelection ->
                                val targets = if (applySelection && selected.size > 1) selected else listOf(cell.key)
                                val indices = targets.map { it.row * c.cols() + it.column }
                                val locations = targets.associate { key ->
                                    val index = key.row * c.cols() + key.column
                                    index to TuningJournal.Location(
                                        table = table.title.ifBlank { table.id }, zBins = c.name,
                                        row = key.row, column = key.column,
                                        description = "linha ${key.row + 1}, coluna ${key.column + 1}"
                                    )
                                }
                                session.editConstants(c, indices, value, cell.path, locations)
                                populate()
                            }.show()
                        }
                    }
                ).also { mapGridRef = it }
                val corner = mapCell("Y / X", muted, "Selecionar todas as células", raised).apply {
                    setOnClickListener { grid.selectAll() }
                }
                viewport.tableGrid(corner, columnHeaders, rowHeaders, grid)
                viewport.restore(position)
            }
            populate()
        }
    }

    private fun curveEditor(curve: IniModel.Curve) {
        val x = session.ini.constant(curve.xBins) ?: return
        val y = session.ini.constant(curve.yBins) ?: return
        fittedMap("curve:${curve.id}", curve.title.ifBlank { curve.id }, "Toque em um ponto para editar seu valor.") { viewport ->
            fun populate() {
                val position = viewport.position()
                val axes = listOf(x, y)
                val labels = axes.mapIndexed { index, axis ->
                    listOf(curve.columnLabels.getOrElse(index) { axis.name }, session.ecu.units(axis))
                        .filter { it.isNotBlank() }.joinToString(" · ")
                }
                val indices = (0 until min(x.length(), y.length())).sortedByDescending { session.ecu.get(x, it) }
                val axisColors = listOf(secondaryAccent, accent)
                viewport.curve(
                    labels.mapIndexed { index, label ->
                        val color = axisColors[index]
                        mapCell(label, color, label, ColorUtils.blendARGB(panel, color, .12f))
                    },
                    indices.map { index ->
                        axes.mapIndexed { axisIndex, c ->
                            val label = session.ecu.format(c, session.ecu.get(c, index))
                            val fill = ColorUtils.blendARGB(panel, axisColors[axisIndex], .08f)
                            mapCell(label, primaryTextColor, "${c.name} [$index], valor $label", fill) {
                                edit(c, index, labels[axisIndex]) { populate() }
                            }
                        }
                    }
                )
                viewport.restore(position)
            }
            populate()
        }
    }
    private fun requiredFuel() {
        val box=column().apply { setPadding(dp(20),dp(8),dp(20),dp(8)) }
        fun field(label:String,default:String):EditText {
            box.addView(text(label,13f,muted))
            return EditText(this).apply {
                contentDescription=label
                setText(default)
                inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                box.addView(this)
            }
        }
        fun unitSelector(label:String,options:List<String>) = Spinner(this).apply {
            contentDescription=label
            adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,options)
            box.addView(this)
        }
        val displacement=field("Cilindrada do motor","2000")
        val displacementUnit=unitSelector("Unidade da cilindrada",listOf("cc","L"))
        val cylinders=field("Cilindros","4")
        val injectorFlow=field("Vazão do injetor","250")
        val injectorFlowUnit=unitSelector("Unidade da vazão do injetor",listOf("cc/min","lb/h"))
        val afr=field("AFR estequiométrico","14.7")
        val output=text("",20f,secondaryAccent); box.addView(output)
        button("Calcular",box) {
            runCatching {
                val fields=listOf(displacement,cylinders,injectorFlow,afr)
                val values=fields.map { it.text.toString().replace(',','.').toDouble() }
                require(values[1] == values[1].roundToInt().toDouble()) { "Cilindros deve ser inteiro" }
                val displacementCc=if(displacementUnit.selectedItemPosition==1) values[0]*1000.0 else values[0]
                ReqFuelCalculator.calculate(displacementCc,true,values[1].toInt(),values[2],injectorFlowUnit.selectedItemPosition==0,values[3])
            }.onSuccess { output.text="${fmt(it)} ms" }.onFailure { output.text=it.message }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Combustível requerido")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Fechar", null)
            .create()
        dialog.setOnShowListener {
            dialog.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
            displacement.requestFocus()
            displacement.post {
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(displacement, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        dialog.show()
    }

    private fun toggleRecording() {
        if(!session.recording && session.log.size==0) session.logStart=SystemClock.elapsedRealtime()
        session.recording=!session.recording
    }

    private fun logging() {
        title("Registro de dados")
        val (recording, diagnostics) = panes()
        val recorder = card(recording)
        section("Telemetria", recorder)
        section("Diagnóstico", diagnostics)
        button("Tooth / Composite Logger", diagnostics) { showTriggerLogger() }
        val count=text("${session.log.size} amostras",22f,accent); readouts["logCount"]=count; recorder.addView(count)
        recorder.addView(text("Aquisição a 5 Hz enquanto o aplicativo está visível. CSV com RPM, MAP, TPS, temperatura em °C, AFR, alvo AFR, Gego, GPS e aceleração. Campos indisponíveis ficam vazios.", 14f, muted))
        button(if(session.recording) "Parar gravação" else "Iniciar gravação", recorder, emphasized = true) {
            toggleRecording(); render()
        }
        button("Exportar CSV", recorder) { session.recording=false; createDocument(EXPORT_CSV,"text/csv","speeduino-log.csv") }
        button("Limpar registro", recorder) { confirm("Limpar registro", "Descartar ${session.log.size} amostras da sessão?") { session.recording=false; session.log.clear(); render() } }
        button("Analisar combustível de um CSV", diagnostics) { openDocument(ADVISOR,"*/*") }
        diagnostics.addView(text("A análise usa o assessor do projeto original: motor aquecido, trechos estáveis e revisão por região. As sugestões não alteram o mapa automaticamente.", 14f, muted))
        button("Histórico da comunicação", diagnostics) {
            AlertDialog.Builder(this).setTitle("Comunicação").setMessage(session.history.joinToString("\n").ifBlank{"Sem eventos"}).setPositiveButton("Fechar",null).show()
        }
    }
    private fun showTriggerLogger() {
        if(triggerDialog?.isShowing==true) return
        val dialog=android.app.Dialog(this, colorScheme.style)
        val frame=column().apply { setBackgroundColor(bg);setPadding(dp(6),0,dp(6),0) }
        val heading=row()
        heading.addView(text("TOOTH / COMPOSITE LOGGER",16f),LinearLayout.LayoutParams(0,-2,1f))
        val close=Button(this).apply { text="Fechar";isAllCaps=false;setTextColor(accent);setOnClickListener { dialog.dismiss() } }
        heading.addView(close,LinearLayout.LayoutParams(dp(80),dp(48)));frame.addView(heading)
        val config=row()
        val selector=Spinner(this).apply {
            contentDescription="Modo do logger"
            adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Rotação + fase","Intervalos dos dentes"))
            setSelection(if(session.selectedTriggerMode==TriggerCapture.Mode.COMPOSITE)0 else 1)
            onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long) {
                    if(!session.transport.triggerLoggerActive()) {
                        session.selectedTriggerMode=if(position==0)TriggerCapture.Mode.COMPOSITE else TriggerCapture.Mode.TOOTH
                        triggerScope?.fit()
                        updateTriggerLogger()
                    }
                }
                override fun onNothingSelected(parent:AdapterView<*>?) { }
            }
        }
        triggerSelector=selector
        config.addView(selector,LinearLayout.LayoutParams(0,dp(42),1f))
        triggerStatus=text("",11f,accent).apply { maxLines=2 }
        config.addView(triggerStatus,LinearLayout.LayoutParams(0,-2,1f));frame.addView(config)
        val body=row()
        val graph=column()
        triggerSummary=text("",11f,muted).apply { maxLines=2 };graph.addView(triggerSummary)
        triggerInspector=text("Toque no gráfico para inspecionar um evento",11f,muted).apply { maxLines=2 }
        val scope=TriggerScopeView(this, appPalette).apply { onInspect={ triggerInspector?.text=it } }
        triggerScope=scope
        graph.addView(scope,LinearLayout.LayoutParams(-1,0,1f));graph.addView(triggerInspector)
        body.addView(graph,LinearLayout.LayoutParams(0,-1,1f))
        frame.addView(body,LinearLayout.LayoutParams(-1,0,1f))
        val controls=column()
        val landscape = wide
        if (landscape) {
            body.addView(ScrollView(this).apply { addView(controls) }, LinearLayout.LayoutParams(dp(160), -1))
        } else frame.addView(controls)
        fun control(label:String,parent:LinearLayout,emphasized:Boolean=false,action:()->Unit):Button = button(label,parent,emphasized,action).apply {
            minHeight = dp(48)
            layoutParams = if (parent.orientation == LinearLayout.HORIZONTAL)
                LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            else LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
        }
        val actions=if(landscape)controls else row().also { controls.addView(it) }
        triggerStart=control("Iniciar captura",actions,emphasized=true) { session.startTriggerLogger() }
        triggerStop=control("Congelar / parar",actions) { session.stopTriggerLogger() }
        triggerExport=control("Exportar CSV",actions) {
            session.transport.triggerCapture()?.let { capture ->
                session.triggerExport=capture.toCsv()
                createDocument(EXPORT_TRIGGER,"text/csv","speeduino-${capture.mode().name.lowercase(Locale.ROOT)}.csv")
            }
        }
        val zoom=row();controls.addView(zoom)
        control("Zoom −",zoom) { scope.zoomOut() }; control("Zoom +",zoom) { scope.zoomIn() }
        control("Ajustar",if(landscape)controls else zoom) { scope.fit() }
        frame.addView(text("Pulsos digitais reconhecidos pela ECU; não mede tensão. Pinça amplia; arraste para navegar. Intervalos longos podem ser a falha de dentes prevista na roda.",10f,muted).apply { maxLines=2 })
        dialog.setContentView(frame)
        ViewCompat.setOnApplyWindowInsetsListener(frame) { view,insets ->
            val bars=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left+dp(6),bars.top,bars.right+dp(6),bars.bottom);insets
        }
        dialog.setOnDismissListener {
            triggerDialog=null;triggerScope=null;triggerStatus=null;triggerSummary=null;triggerInspector=null
            triggerStart=null;triggerStop=null;triggerExport=null;triggerSelector=null
            session.stopTriggerLogger()
        }
        dialog.show();dialog.window?.setLayout(-1,-1)
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        triggerDialog=dialog
        updateTriggerLogger()
    }
    private fun updateTriggerLogger() {
        val scope=triggerScope ?: return
        val transport=session.transport
        val capture=transport.triggerCapture()?.takeIf { it.mode()==session.selectedTriggerMode }
        val active=transport.triggerLoggerActive()
        if(scope.capture !== capture) {
            scope.capture=capture
            triggerInspector?.text="Toque no gráfico para inspecionar um evento"
        }
        val source=if(capture?.simulated()==true || transport.isSimulator) "DEMONSTRAÇÃO" else "ECU"
        triggerStatus?.text=transport.triggerLoggerError() ?: when {
            active && capture==null -> "$source · aguardando 127 eventos"
            active -> "$source · capturando · ${transport.triggerLoggerBlocks()} blocos"
            capture!=null -> "$source · CONGELADO"
            !transport.isConnected -> "Conecte uma ECU ou inicie a demonstração"
            !transport.supportsTriggerLogger(session.selectedTriggerMode) -> "INI sem logger compatível"
            else -> "$source · pronto para capturar"
        }
        triggerStatus?.setTextColor(if(transport.triggerLoggerError()!=null) errorColor else accent)
        triggerSummary?.text=when {
            capture==null -> "Composite: rotação, fase e sincronismo. Tooth: intervalo entre dentes em µs."
            capture.samples().isEmpty() -> "Bloco sem eventos válidos; verifique sensor, ligação e configuração de entrada."
            capture.mode()==TriggerCapture.Mode.TOOTH -> "${capture.samples().size} dentes · mediana ${capture.medianIntervalUs()} µs · intervalos ≥1,8× mediana: ${capture.longIntervals()}"
            else -> "${capture.samples().size} eventos · rotação: ${capture.crankEdges()} transições · fase: ${capture.camEdges()} · perdas de sinc.: ${capture.syncLosses()}"
        }
        triggerStart?.isEnabled=!session.busy && !active && transport.isConnected && transport.supportsTriggerLogger(session.selectedTriggerMode)
        triggerStop?.isEnabled=!session.busy && active
        triggerExport?.isEnabled=!session.busy && capture!=null && capture.samples().isNotEmpty()
        triggerSelector?.isEnabled=!session.busy && !active
    }

    private fun connections() {
        title("Conexão com a ECU")
        note("${session.ini.signature}\n${session.ini.constants.size} parâmetros · ${session.ini.channels.size} canais")
        val (transports, setup) = panes()
        val physical = card(transports)
        section("ECU física", physical)
        button("Bluetooth serial (SPP)", physical) { bluetoothPermission() }
        button("Speeduino via cabo USB (OTG)", physical) { chooseUsb() }
        button("Desconectar", physical) {
            cancelUsbReconnect()
            session.disconnect()
        }
        val sim=card(setup)
        section("Modo de demonstração", sim)
        sim.addView(text("Telemetria simulada para explorar os instrumentos e editores sem uma ECU.",14f,muted))
        button("Iniciar demonstração",sim) {
            if (!session.busy) {
                cancelUsbReconnect()
                session.connect(SimLink(session.ini))
            }
        }
        physical.addView(text("Bluetooth: pareie o adaptador SPP nas configurações do Android antes de conectar. A velocidade serial do módulo deve coincidir com a ECU.\n\nUSB: ligue a porta USB da Speeduino ao celular com um cabo de dados e, se necessário, um adaptador OTG. O padrão é 115200 baud, 8N1. Para uma porta RS232, use um conversor USB–RS232.", 14f, muted))
    }

    private fun hexColor(color: Int) = String.format(Locale.ROOT, "#%06X", color and 0xffffff)

    private fun themeSwatches() = row().apply {
        setPadding(0, dp(4), 0, dp(8))
        listOf("Cor principal" to accent, "Cor de destaque" to secondaryAccent).forEachIndexed { index, (label, color) ->
            val swatch = column().apply {
                addView(View(this@MainActivity).apply {
                    background = shape(color, stroke = true, radius = 8)
                }, LinearLayout.LayoutParams(-1, dp(24)))
                addView(text(label, 13f).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
                contentDescription = "$label, ${hexColor(color)}"
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            }
            addView(swatch, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (index == 0) marginEnd = dp(12)
            })
        }
    }

    private fun chooseNeedleColor() {
        val controls = column().apply {
            setPadding(dp(24), dp(8), dp(24), dp(8))
            isFocusableInTouchMode = true
        }
        val preview = View(this)
        controls.addView(preview, LinearLayout.LayoutParams(-1, dp(28)))
        val hex = EditText(this).apply {
            hint = "#RRGGBB"
            contentDescription = "Cor em hexadecimal"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setSingleLine()
        }
        controls.addView(hex)
        val sliders = listOf("Vermelho", "Verde", "Azul").map { label ->
            val slider = SeekBar(this).apply {
                max = 255
                contentDescription = label
            }
            controls.addView(row().apply {
                addView(text(label), LinearLayout.LayoutParams(dp(80), -2))
                addView(slider, LinearLayout.LayoutParams(0, dp(48), 1f))
            })
            slider
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Cor dos ponteiros")
            .setView(ScrollView(this).apply { addView(controls) })
            .setNeutralButton("Usar tema") { _, _ ->
                appPreferences.edit().remove("needle_color").apply()
                render()
            }
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Aplicar", null)
            .show()
        val apply = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        fun enteredColor(): Int? {
            val digits = hex.text.toString().trim().removePrefix("#")
            if (digits.length != 6 || digits.any { it.digitToIntOrNull(16) == null }) return null
            return digits.toIntOrNull(16)?.or(0xff000000.toInt())
        }
        hex.doAfterTextChanged {
            val color = enteredColor()
            apply.isEnabled = color != null
            hex.error = if (color == null) "Use seis dígitos hexadecimais" else null
            if (color != null) {
                preview.background = shape(color, stroke = true)
                preview.contentDescription = "Prévia da cor ${hexColor(color)}"
                sliders[0].progress = Color.red(color)
                sliders[1].progress = Color.green(color)
                sliders[2].progress = Color.blue(color)
            }
        }
        sliders.forEach { slider ->
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val color = Color.rgb(sliders[0].progress, sliders[1].progress, sliders[2].progress)
                        hex.setText(hexColor(color))
                    }
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        hex.setText(hexColor(needleColor ?: secondaryAccent))
        controls.requestFocus()
        apply.setOnClickListener {
            val color = enteredColor() ?: return@setOnClickListener
            appPreferences.edit().putInt("needle_color", color).apply()
            dialog.dismiss()
            render()
        }
    }

    private fun loadDefinition(source: () -> File) {
        val old = session
        old.runOperation({
            val file = source()
            val parsed = IniModel.load(file.toPath(), null)
            require(parsed.signature.isNotBlank() && parsed.channels.isNotEmpty() && parsed.constants.isNotEmpty()) {
                "INI sem assinatura, parâmetros ou canais"
            }
            old.transport.disconnect()
            file.copyTo(File(filesDir, "speeduino.ini"), overwrite = true)
            File(filesDir, "session.msq").delete()
        }, {
            cancelUsbReconnect()
            old.close(false)
            model.session = StudioSession(applicationContext)
            extrema.clear()
            mapQuery = ""
            settingsQuery = ""
            pageOffsets.clear()
            renderedTab = null
            bindSession()
            render()
            toast("Definição INI carregada")
        })
    }

    private fun appSettings() {
        title("Configurações")
        val (preferences, projectTools) = panes()
        val display = card(preferences)
        section("Aparência", display)
        button("Tema · ${appearance.label}", display) {
            val options = Appearance.entries
            AlertDialog.Builder(this).setTitle("Tema")
                .setSingleChoiceItems(options.map { it.label }.toTypedArray(), appearance.ordinal) { dialog, index ->
                    val selected = options[index]
                    appPreferences.edit().putString("appearance", selected.name).apply()
                    dialog.dismiss()
                    delegate.localNightMode = selected.nightMode
                    if (!isDestroyed) render()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        button("Esquema de cores · ${colorScheme.label}", display) {
            val current = colorScheme
            val options = ColorScheme.entries
            AlertDialog.Builder(this).setTitle("Esquema de cores")
                .setSingleChoiceItems(options.map { it.label }.toTypedArray(), current.ordinal) { dialog, index ->
                    val selected = options[index]
                    dialog.dismiss()
                    if (selected != current) {
                        appPreferences.edit().putString("color_scheme", selected.name).apply()
                        recreate()
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        display.addView(themeSwatches())
        button("Cor dos ponteiros · ${needleColor?.let(::hexColor) ?: "Automática"}", display, emphasized = true) {
            chooseNeedleColor()
        }
        display.addView(androidx.appcompat.widget.SwitchCompat(this).apply {
            text = "Manter a tela ligada"
            setTextColor(primaryTextColor)
            minHeight = dp(48)
            isChecked = root.keepScreenOn
            setOnCheckedChangeListener { _, enabled ->
                appPreferences.edit().putBoolean("keep_screen_on", enabled).apply()
                root.keepScreenOn = enabled
            }
        })

        val project = card(projectTools)
        section("Projeto e arquivos", project)
        project.addView(text(session.ini.signature, 14f, muted))
        button("Salvar ajuste MSQ", project) { createDocument(EXPORT_MSQ, "application/xml", "speedroid.msq") }
        button("Abrir ajuste MSQ", project) {
            confirm("Abrir ajuste MSQ", "Os parâmetros do arquivo substituirão os valores correspondentes na cópia local. Salve um MSQ antes de continuar.") {
                openDocument(IMPORT_MSQ, "*/*")
            }
        }
        button("Carregar definição INI", project) {
            confirm("Trocar definição INI", "A conexão será encerrada e o ajuste local será reiniciado. Salve um MSQ antes de trocar a definição.") {
                openDocument(IMPORT_INI, "*/*")
            }
        }

        val builtInDefinition = session.ini.signature != VssOutputDefinition.signature
        val definitionLabel = if (builtInDefinition) "Speeduino 202501 com saída VSS" else "Speeduino 202501 padrão"
        button("Usar $definitionLabel", project) {
            confirm("Trocar definição INI", "A conexão será encerrada e o ajuste local será reiniciado. Salve um MSQ antes de trocar a definição.") {
                loadDefinition {
                    val stock = assets.open("speeduino.ini").bufferedReader().use { it.readText() }
                    File(cacheDir, "builtin-definition.ini").apply {
                        writeText(if (builtInDefinition) VssOutputDefinition.fromStock(stock) else stock)
                    }
                }
            }
        }

        val location = card(preferences)
        section("GPS do celular", location)
        val precise = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        location.addView(text(if (precise) "Localização precisa autorizada" else "Localização precisa pendente", 14f, muted))
        if (!precise) button("Autorizar localização precisa", location) { locationPermission() }
        button("Configurações de localização", location) {
            startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
    }

    private fun locationPermission() {
        if(ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED) { phone.stop(); phone.start(); return }
        requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION),GPS_PERMISSION)
    }
    private fun bluetoothPermission() {
        if(Build.VERSION.SDK_INT>=31 && ContextCompat.checkSelfPermission(this,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) {
            pendingBluetooth=true; requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT),BT_PERMISSION)
        } else chooseBluetooth()
    }
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        when(requestCode) {
            GPS_PERMISSION -> { phone.stop(); phone.start(); if(ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) toast("Velocidade GPS requer localização precisa. Você pode autorizar nas configurações do aplicativo.") }
            BT_PERMISSION -> { if(pendingBluetooth && grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED) chooseBluetooth() else toast("Permissão Bluetooth recusada"); pendingBluetooth=false }
        }
    }
    @SuppressLint("MissingPermission")
    private fun chooseBluetooth() {
        val adapter=getSystemService(BluetoothManager::class.java)?.adapter
        if(adapter==null) { toast("Este aparelho não possui Bluetooth"); return }
        if(!adapter.isEnabled) { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); return }
        val devices=adapter.bondedDevices.sortedBy { it.name ?: it.address }
        if(devices.isEmpty()) { toast("Pareie primeiro seu adaptador serial nas configurações Bluetooth"); startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); return }
        AlertDialog.Builder(this).setTitle("Adaptadores pareados · SPP").setItems(devices.map { "${it.name ?: "Bluetooth"}\n${it.address}" }.toTypedArray()) { _,which ->
            if (!session.busy) {
                cancelUsbReconnect()
                session.connect(StreamLink(session.ini,BluetoothSerial(devices[which])))
            }
        }.setNegativeButton("Cancelar",null).show()
    }
    private fun chooseUsb() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)) {
            toast("Este aparelho não informa suporte a USB host (OTG).")
            return
        }
        if (usb.deviceList.isEmpty()) {
            toast("Nenhum dispositivo USB detectado. Verifique o cabo de dados e o adaptador OTG.")
            return
        }
        val ports = UsbSerialProber.getDefaultProber().findAllDrivers(usb).flatMap { it.ports }
        if (ports.isEmpty()) {
            toast("O Android detectou USB, mas nenhuma porta serial compatível foi encontrada.")
            return
        }
        if (ports.size == 1) {
            requestUsbPermission(ports.single())
            return
        }
        val labels = ports.map { port ->
            val device = port.driver.device
            val name = device.productName ?: port.driver.javaClass.simpleName
            "$name · porta ${port.portNumber + 1}\n${device.deviceName}"
        }
        AlertDialog.Builder(this).setTitle("Portas USB disponíveis")
            .setItems(labels.toTypedArray()) { _, which -> requestUsbPermission(ports[which]) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun requestUsbPermission(port: UsbSerialPort, reconnect: Boolean = false) {
        val device = port.driver.device
        if (usb.deviceList[device.deviceName] == null) {
            toast("Dispositivo USB desconectado. Reconecte o cabo OTG.")
            return
        }
        pendingUsb = null
        usbPermissionDenied = false
        if (usb.hasPermission(device)) {
            if (reconnect) model.usbReconnect?.let { connectUsb(port, it) } else configureUsb(port)
            return
        }
        val token = UUID.randomUUID().toString()
        pendingUsb = Bundle().apply {
            putString("usbToken", token)
            putString("device", device.deviceName)
            putInt("port", port.portNumber)
            putBoolean("reconnect", reconnect)
        }
        val result = Intent(permissionAction).setPackage(packageName).putExtra("usbToken", token)
        val callback = PendingIntent.getBroadcast(
            this, token.hashCode(), result, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
        )
        try {
            usb.requestPermission(device, callback)
        } catch (_: SecurityException) {
            pendingUsb = null
            callback.cancel()
            if (reconnect) model.usbReconnect?.permissionDenied = true
            toast("O Android não permitiu solicitar acesso USB.")
        }
    }

    private fun finishUsbPermission() {
        if (!activityResumed) return
        val request = pendingUsb ?: return
        if (request.getBoolean("reconnect") && model.usbReconnect == null) {
            pendingUsb = null
            usbPermissionDenied = false
            return
        }
        val device = usb.deviceList[request.getString("device")]
        if (device != null && !usbPermissionDenied && !usb.hasPermission(device)) return
        pendingUsb = null
        val denied = usbPermissionDenied
        usbPermissionDenied = false
        if (request.getBoolean("reconnect")) {
            val target = model.usbReconnect ?: return
            if (device != null && target.attachment == device.deviceName && denied) {
                target.permissionDenied = true
                toast("Permissão USB recusada.")
            }
            // Recheck the device identity and session state before opening it.
            return
        }
        when {
            device == null -> toast("Dispositivo USB desconectado. Reconecte o cabo OTG.")
            denied -> toast("Permissão USB recusada.")
            else -> {
                val port = UsbSerialProber.getDefaultProber().probeDevice(device)?.ports
                    ?.firstOrNull { it.portNumber == request.getInt("port") }
                if (port == null) toast("Porta serial USB indisponível.") else configureUsb(port)
            }
        }
    }

    private fun configureUsb(port: UsbSerialPort) {
        val rates = listOf(115200, 57600, 38400, 19200, 9600)
        val options = column().apply { setPadding(dp(24), 0, dp(24), 0) }
        options.addView(text("Velocidade serial · 8N1", color = muted))
        val speed = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                rates.map { "$it baud" })
        }
        options.addView(speed)
        val dtr = CheckBox(this).apply { text = "Ativar DTR (pode reiniciar a placa)" }
        if (port.driver is CdcAcmSerialDriver) options.addView(dtr)
        usbOptionsDialog = AlertDialog.Builder(this).setTitle("Conectar via USB")
            .setView(options).setNegativeButton("Cancelar", null)
            .setPositiveButton("Conectar") { _, _ ->
                if (session.busy) toast("Aguarde a operação atual e tente novamente.")
                else {
                    val target = UsbReconnectTarget(port, rates[speed.selectedItemPosition], dtr.isChecked)
                    model.usbReconnect = target
                    connectUsb(port, target)
                }
            }.show()
    }

    private fun cancelUsbReconnect() {
        model.usbReconnect = null
        pendingUsb = null
        usbPermissionDenied = false
    }

    private fun checkUsbReconnect() {
        val target = model.usbReconnect ?: return
        if (!target.armed || session.busy) return
        if (usbOptionsDialog?.isShowing == true) return
        if (pendingUsb?.getBoolean("reconnect") == false) {
            finishUsbPermission()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (session.transport.isConnected) {
            if (session.fresh && now >= target.nextAttemptAt + USB_RECONNECT_INTERVAL_MS) target.attempts = 0
            return
        }
        val device = target.findDevice(usb)
        target.updateAttachment(device)
        val request = pendingUsb
        if (request != null) {
            if (device != null && request.getString("device") == device.deviceName && !usb.hasPermission(device)) return
            pendingUsb = null
            usbPermissionDenied = false
        }
        if (device == null || target.permissionDenied || target.attempts >= USB_RECONNECT_ATTEMPTS ||
            now < target.nextAttemptAt) return
        val port = UsbSerialProber.getDefaultProber().probeDevice(device)?.ports
            ?.firstOrNull { it.portNumber == target.portNumber } ?: return
        requestUsbPermission(port, reconnect = true)
    }

    private fun connectUsb(port: UsbSerialPort, target: UsbReconnectTarget) {
        target.attempts++
        target.nextAttemptAt = SystemClock.elapsedRealtime() + USB_RECONNECT_INTERVAL_MS
        val serial = UsbSerial(usb, port, target.baud, target.enableDtr)
        session.connect(StreamLink(session.ini, serial, true)) {
            if (!target.armed) target.attempts = 0
            target.armed = true
            target.nextAttemptAt = SystemClock.elapsedRealtime() + USB_RECONNECT_INTERVAL_MS
        }
    }

    private fun openDocument(code:Int,mime:String) {
        pendingDocument = code
        documents.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type=mime; addCategory(Intent.CATEGORY_OPENABLE) })
    }
    private fun createDocument(code:Int,mime:String,name:String) {
        pendingDocument = code
        documents.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply { type=mime; addCategory(Intent.CATEGORY_OPENABLE); putExtra(Intent.EXTRA_TITLE,name) })
    }
    private fun handleDocument(requestCode: Int, uri: Uri) {
        if(session.busy) { toast("Aguarde a operação atual e tente novamente"); return }
        when(requestCode) {
            EXPORT_TRIGGER -> {
                val csv=session.triggerExport ?: return
                session.runOperation({ contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use { it.write(csv) } }, { toast("Captura do logger exportada") })
            }
            EXPORT_CSV -> {
                val csv=CsvLog.HEADER+session.log.body()
                session.runOperation({ contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use { it.write(csv) } }, { toast("CSV exportado"); render() })
            }
            EXPORT_MSQ -> session.runOperation({
                val file=File(cacheDir,"export.msq"); MsqIO.save(file.toPath(),session.ecu)
                contentResolver.openOutputStream(uri,"wt")!!.use { output -> file.inputStream().use { it.copyTo(output) } }
            }, { toast("Ajuste MSQ salvo") })
            IMPORT_MSQ -> session.runOperation({
                val file=readDocument(uri,"import.msq",8*1024*1024)
                // Parse into a separate ECU first, so malformed files cannot partially replace a tune.
                val candidate=Ecu(session.ini)
                for(page in 1..session.ini.nPages) candidate.replacePage(page,session.ecu.page(page).clone())
                val pc = session.ini.pcScalars.values + session.ini.pcBits.values
                pc.forEach { candidate.set(it.name,session.ecu.get(it.name)) }
                MsqIO.load(file.toPath(),candidate)
                session.importTune(candidate)
            }, { toast("MSQ carregado localmente; gravação na ECU pendente"); render() })
            IMPORT_DASH -> {
                var added:DashboardStore.Entry?=null
                session.runOperation({
                    val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null } ?: "Painel"
                    added = session.dashboards.import(readDocument(uri, "dashboard-import.tmp", 16 * 1024 * 1024), name)
                }, { toast("Painel ${added!!.label} importado");tab="Painel";render() })
            }
            IMPORT_INI -> loadDefinition { readDocument(uri, "definition.ini", 8 * 1024 * 1024) }
            ADVISOR -> {
                var report:FuelTrimAdvisor.Report?=null
                session.runOperation({
                    val file=readDocument(uri,"analysis.csv",20*1024*1024)
                    report=file.bufferedReader().use { FuelTrimAdvisor.analyze(it,FuelTrimAdvisor.Settings(14.7,70.0,20,5.0)) }
                }, {
                    val result=report!!
                    val body="${result.accepted()} amostras aceitas · ${result.rejected()} rejeitadas\n\n"+result.cells().joinToString("\n") { "${it.rpm()} rpm / ${it.map()} kPa: ${fmt(it.suggestedPercent())}% · n=${it.samples()}${if(it.ready()) "" else " · revisar dispersão/amostras"}" }
                    AlertDialog.Builder(this).setTitle("Análise de combustível").setMessage(body.ifBlank { "Sem regiões estáveis" }).setPositiveButton("Fechar",null).show()
                })
            }
        }
    }
    private fun readDocument(uri:Uri,name:String,limit:Int):File {
        val file=File(cacheDir,name)
        contentResolver.openInputStream(uri)!!.use { input ->
            file.outputStream().use { output ->
                val buffer=ByteArray(8192); var total=0
                while(true) { val count=input.read(buffer); if(count<0) break; total+=count; require(total<=limit) { "Arquivo excede ${limit/(1024*1024)} MiB" }; output.write(buffer,0,count) }
            }
        }; return file
    }
    companion object {
        private const val GPS_PERMISSION=20
        private const val BT_PERMISSION=21
        private const val USB_RECONNECT_ATTEMPTS = 3
        private const val USB_RECONNECT_INTERVAL_MS = 5000L
        private const val EXPORT_MSQ=100
        private const val IMPORT_MSQ=101
        private const val EXPORT_CSV=102
        private const val IMPORT_INI=103
        private const val ADVISOR=104
        private const val IMPORT_DASH=105
        private const val EXPORT_TRIGGER=106
    }
}
