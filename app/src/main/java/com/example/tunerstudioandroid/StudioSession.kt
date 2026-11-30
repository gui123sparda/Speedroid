package com.example.tunerstudioandroid

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.clonetuner.comm.*
import org.clonetuner.ini.IniModel
import org.clonetuner.model.Ecu
import org.clonetuner.model.TriggerCapture
import org.clonetuner.model.MsqIO
import java.io.File
import com.example.tunerstudioandroid.dashboard.DashboardStore
import com.example.tunerstudioandroid.dashboard.DashHistory
import com.example.tunerstudioandroid.ui.TuningJournal
import com.example.tunerstudioandroid.ui.MapGridView
import com.example.tunerstudioandroid.vss.*
import java.util.concurrent.Executors

/** Retained across Activity recreation. Serial work never runs on the UI thread. */
class StudioSession(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    val ini: IniModel
    val ecu: Ecu
    val transport: Transport
    val log = CsvLog()
    val dashHistories=hashMapOf<String,DashHistory>()
    val dashboards by lazy { DashboardStore(app) }
    @Volatile var gpsFix: GpsFix? = null
    @Volatile private var gpsBridge = GpsVssBridge()
    @Volatile var gpsVssEnabled = app.getSharedPreferences("vss", Context.MODE_PRIVATE).getBoolean("gps", false)
        private set
    @Volatile var connectionProgress: Double? = null
        private set
    @Volatile var attemptedConnection: Boolean = false
        private set
    val gpsVssStatus get() = gpsBridge.status
    fun selectGpsVss(enabled: Boolean) {
        gpsVssEnabled = enabled
        app.getSharedPreferences("vss", Context.MODE_PRIVATE).edit().putBoolean("gps", enabled).apply()
        val mode = ini.constant("vssMode")
        if (enabled && mode != null && ecu.get("vssMode") != 1.0) {
            editConstant(mode, 0, 1.0, "VSS Mode")
        }
    }
    val history = ArrayDeque<String>()
    var recording = false
    var logStart = 0L
    var busy = false
        private set
    private var pendingTasks = 0
    var listener: (() -> Unit)? = null
    @Volatile private var lastTelemetry = 0L
    @Volatile private var candidate: Link? = null
    var error: String? = null
        private set
    lateinit var tuningJournal: TuningJournal
        private set
    val mapSelections = mutableMapOf<String, Set<MapGridView.CellKey>>()
    @Volatile var focusCell: MapGridView.CellKey? = null

    init {
        val file = File(app.filesDir, "speeduino.ini")
        if (!file.exists()) app.assets.open("speeduino.ini").use { input -> file.outputStream().use { input.copyTo(it) } }
        ini = IniModel.load(file.toPath(), null)
        ecu = Ecu(ini)
        transport = Transport(ecu)
        transport.logger { entry -> main.post { message(entry); listener?.invoke() } }
        val saved = File(app.filesDir, "session.msq")
        if (saved.exists()) runCatching {
            MsqIO.load(saved.toPath(), ecu)
            val flags = File(app.filesDir, "session.flags")
            if (flags.exists()) {
                val lines = flags.readLines()
                if (lines.firstOrNull() == checksum(saved)) {
                    ecu.markClean()
                    lines.drop(1).mapNotNull { it.toIntOrNull() }.filter { it in 0 until ini.nPages }.forEach { ecu.markDirty(it) }
                }
            }
        }.onFailure { message("Sessão anterior: ${it.message}") }
        tuningJournal = TuningJournal(ecu.dirtyPages().toSet())
    }

    fun editConstant(
        constant: IniModel.Constant,
        index: Int,
        value: Double,
        path: String,
        location: TuningJournal.Location? = null
    ) {
        editConstants(constant, listOf(index), value, path, location?.let { mapOf(index to it) }.orEmpty())
    }

    fun editConstants(
        constant: IniModel.Constant,
        indices: List<Int>,
        value: Double,
        path: String,
        locations: Map<Int, TuningJournal.Location> = emptyMap()
    ) {
        val drafts = indices.distinct().mapNotNull { index ->
            if (index !in 0 until constant.length()) return@mapNotNull null
            val previous = ecu.get(constant, index)
            ecu.set(constant.name, index, value)
            val current = ecu.get(constant, index)
            if (constant.page <= 0) null else TuningJournal.ChangeDraft(
                pageIndex = constant.page - 1,
                constant = constant.name,
                index = index,
                oldValue = previous,
                newValue = current,
                path = path,
                location = locations[index]
            )
        }
        tuningJournal.record(if (indices.size > 1) "Edição de seleção" else "Edição", drafts)
    }

    fun importTune(candidate: Ecu) {
        val drafts = ini.constants.values.flatMap { constant ->
            if (constant.page <= 0) return@flatMap emptyList()
            val table = ini.tables.values.firstOrNull { it.zBins == constant.name && constant.isArray }
            (0 until constant.length()).mapNotNull { index ->
                val oldValue = ecu.get(constant, index)
                val newValue = candidate.get(constant, index)
                if (oldValue == newValue) return@mapNotNull null
                val row = if (table != null && constant.cols() > 0) index / constant.cols() else null
                val column = if (table != null && constant.cols() > 0) index % constant.cols() else null
                val title = table?.title?.ifBlank { table.id }
                val location = table?.let {
                    TuningJournal.Location(
                        table = title,
                        zBins = constant.name,
                        row = row,
                        column = column,
                        description = if (row != null && column != null) "linha ${row + 1}, coluna ${column + 1}" else null
                    )
                }
                TuningJournal.ChangeDraft(
                    pageIndex = constant.page - 1,
                    constant = constant.name,
                    index = index,
                    oldValue = oldValue,
                    newValue = newValue,
                    path = if (title != null && row != null && column != null) "$title · linha ${row + 1}, coluna ${column + 1}" else constant.name,
                    location = location
                )
            }
        }
        for (page in 1..ini.nPages) {
            ecu.replacePage(page, candidate.page(page))
            ecu.markDirty(page - 1)
        }
        tuningJournal.protectPages((0 until ini.nPages).toSet())
        (ini.pcScalars.values + ini.pcBits.values).forEach { constant ->
            ecu.set(constant.name, candidate.get(constant, 0))
        }
        tuningJournal.record("Importação MSQ", drafts)
        saveSession()
    }

    fun undoTuning(): Set<Int> = reconcileJournalPages(
        tuningJournal.undo { change, value -> ecu.set(change.constant, change.index, value) }
    )

    fun redoTuning(): Set<Int> = reconcileJournalPages(
        tuningJournal.redo { change, value -> ecu.set(change.constant, change.index, value) }
    )

    fun revertTuningEntry(id: Long): Boolean {
        val page = tuningJournal.revert(id) { change, value -> ecu.set(change.constant, change.index, value) }
            ?: return false
        reconcileJournalPages(setOf(page))
        return true
    }

    fun revertSessionTuning(): Set<Int> = reconcileJournalPages(
        tuningJournal.revertAll { change, value -> ecu.set(change.constant, change.index, value) }
    )

    fun clearTuningJournal() = tuningJournal.clearAndProtect(ecu.dirtyPages().toSet())

    fun discardVerifiedTuningPages() {
        val cleanPages = tuningJournal.entries().map { it.pageIndex }.toSet() - ecu.dirtyPages()
        tuningJournal.discardPages(cleanPages)
    }

    private fun reconcileJournalPages(pages: Set<Int>): Set<Int> {
        pages.forEach { page ->
            if (!tuningJournal.mustRemainDirty(page) && !tuningJournal.hasCurrentSessionChanges(page)) {
                ecu.markPageClean(page)
            }
        }
        return pages
    }
    fun message(text: String) {
        if (history.size >= 120) history.removeFirst()
        history.addLast(text)
    }
    val fresh get() = transport.isConnected && lastTelemetry != 0L && SystemClock.elapsedRealtime() - lastTelemetry < 2000
    fun channel(name: String): Double? {
        if ((name == "vss" || name == "vehicleSpeed") && gpsVssEnabled)
            return gpsFix?.takeIf { it.valid(SystemClock.elapsedRealtime()) }?.kmh
        if (!fresh || !ini.channels.containsKey(name)) return null
        val c = ini.channels[name]!!
        if (!c.isExpr && !ecu.channels().containsKey(name)) return null
        return ecu.num(name, Double.NaN).takeIf { it.isFinite() }
    }
    fun runOperation(
        action: () -> Unit,
        success: (() -> Unit)? = null,
        failure: ((Throwable) -> Unit)? = null
    ) {
        if (busy) return
        enqueue(action, success, failure)
    }
    private fun enqueue(
        action: () -> Unit,
        success: (() -> Unit)? = null,
        failure: ((Throwable) -> Unit)? = null
    ) {
        pendingTasks++; busy = true; error = null; listener?.invoke()
        worker.execute {
            val result = runCatching(action)
            main.post {
                pendingTasks--; busy = pendingTasks > 0
                result.onSuccess { success?.invoke() }.onFailure {
                    error = it.message ?: it.javaClass.simpleName
                    if (candidate != null) {
                        candidate = null
                        connectionProgress = null
                    }
                    message(error!!)
                    failure?.invoke(it)
                }
                listener?.invoke()
            }
        }
    }
    fun connect(link: Link, onConnected: (() -> Unit)? = null) {
        if (busy) return
        attemptedConnection = true
        candidate = link
        lastTelemetry = 0
        connectionProgress = 0.0
        val bridge = GpsVssBridge()
        gpsBridge = bridge
        if (link is SimLink) link.loadPages(ecu.allPages())
        val measured = object : Link by link {
            override fun supportsTriggerLogger(mode: TriggerCapture.Mode) = link.supportsTriggerLogger(mode)
            override fun startTriggerLogger(mode: TriggerCapture.Mode) = link.startTriggerLogger(mode)
            override fun stopTriggerLogger(mode: TriggerCapture.Mode) = link.stopTriggerLogger(mode)
            override fun readTriggerLogger(mode: TriggerCapture.Mode) = link.readTriggerLogger(mode)
            override fun disconnect() { bridge.close(link,SystemClock.elapsedRealtime()); link.disconnect() }
            override fun readChannels(): Map<String, Double> {
                return try {
                    bridge.tick(link,gpsVssEnabled,gpsFix,SystemClock.elapsedRealtime())
                    link.readChannels().also { lastTelemetry = SystemClock.elapsedRealtime() } }
                catch (e: RuntimeException) { lastTelemetry = 0; throw e }
            }
        }
        runOperation({ transport.connect(measured) }, {
            candidate = null
            connectionProgress = 100.0
            onConnected?.invoke()
        })
    }
    var selectedTriggerMode = TriggerCapture.Mode.COMPOSITE
    var triggerExport: String? = null
    fun startTriggerLogger() { runOperation({ transport.startTriggerLogger(selectedTriggerMode) }) }
    fun stopTriggerLogger() { enqueue({ transport.stopTriggerLogger() }) }
    fun disconnect() {
        recording = false
        lastTelemetry = 0
        connectionProgress = null
        enqueue({
            try { transport.disconnect() }
            finally {
                candidate = null
                connectionProgress = null
            }
        })
    }
    fun saveSession() {
        val file = File(app.filesDir, "session.msq")
        val temporary = File(app.filesDir, "session.tmp")
        MsqIO.save(temporary.toPath(), ecu)
        check(temporary.renameTo(file)) { "Falha ao salvar sessão local" }
        val flags = File(app.filesDir, "session.flags.tmp")
        flags.writeText(checksum(file) + "\n" + ecu.dirtyPages().sorted().joinToString("\n"))
        check(flags.renameTo(File(app.filesDir, "session.flags"))) { "Falha ao salvar estado da sessão" }
    }
    private fun checksum(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) { val size = input.read(buffer); if (size < 0) break; digest.update(buffer, 0, size) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    fun background() {
        recording = false
        gpsFix = null
        candidate?.disconnect()
        enqueue({ transport.disconnect(); saveSession() })
    }
    fun close(save: Boolean = true) {
        listener = null
        candidate?.disconnect()
        worker.execute { transport.disconnect(); if (save) runCatching { saveSession() }; worker.shutdown() }
    }
}
