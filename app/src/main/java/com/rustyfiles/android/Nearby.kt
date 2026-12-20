package com.rustyfiles.android

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import uniffi.rf_android.Ferry
import uniffi.rf_android.FerryConfig
import uniffi.rf_android.FerryListener
import uniffi.rf_android.FerryOffer
import uniffi.rf_android.FerryPeer
import uniffi.rf_android.FerryResult
import uniffi.rf_android.FerrySpeed
import uniffi.rf_android.FerryStatus
import uniffi.rf_android.FerryVisibility
import java.io.File

/** One send or receive, as the Nearby screen lists it. */
data class NearbyJob(
    val id: ULong,
    val title: String,
    val incoming: Boolean,
    val done: Long = 0,
    val total: Long = 0,
    /** 0 running, 1 finished, 2 failed or cancelled */
    val state: Int = 0,
    val note: String? = null,
)

/**
 * Sending files to rustyfiles on other devices on the same network (the engine is rf-nearby, through
 * the Ferry bridge). Built to cost nothing when unused: the engine, the multicast lock and the mDNS
 * threads only exist while the app is in the foreground AND the Nearby screen is open or the user
 * turned "receive" on. Progress events are thinned to a few per second.
 */
object Nearby {
    private lateinit var app: Context
    private val sp get() = app.getSharedPreferences("rustyfiles", Context.MODE_PRIVATE)

    @Volatile private var ferry: Ferry? = null
    @Volatile private var starting = false
    private var lock: WifiManager.MulticastLock? = null
    private val lastTick = HashMap<ULong, Long>()

    private var foreground = false
    private var screenOpen = false

    // ---- state the UI reads (snapshot state is safe to write from the engine's threads)
    var screen by mutableStateOf<List<String>?>(null); private set       // non-null: the Nearby screen is showing; the files to send
    var peers by mutableStateOf<List<FerryPeer>>(emptyList()); private set
    var offers by mutableStateOf<List<FerryOffer>>(emptyList()); private set
    var jobs by mutableStateOf<List<NearbyJob>>(emptyList()); private set
    var visibility by mutableStateOf(FerryVisibility.OFF); private set
    var discoveryProblem by mutableStateOf<String?>(null); private set
    var pairing by mutableStateOf<Pair<String, String>?>(null); private set   // peer id to code
    var running by mutableStateOf(false); private set
    var toast by mutableStateOf<String?>(null)

    var receive by mutableStateOf(false); private set
    var deviceName by mutableStateOf(""); private set

    fun init(ctx: Context) {
        app = ctx.applicationContext
        receive = sp.getBoolean("nearby_receive", false)
        deviceName = sp.getString("nearby_name", null) ?: defaultName()
    }

    private fun defaultName(): String {
        val m = Build.MODEL?.trim().orEmpty()
        return if (m.isEmpty()) "Android" else m
    }

    // ---- lifecycle -------------------------------------------------------------------------

    fun open(paths: List<String>) { screen = paths; setScreen(true) }
    fun close() { screen = null; setScreen(false) }

    private fun setScreen(open: Boolean) { screenOpen = open; sync() }
    fun setForeground(on: Boolean) { foreground = on; sync() }

    fun enableReceive(on: Boolean) {
        receive = on
        sp.edit().putBoolean("nearby_receive", on).apply()
        sync()
    }

    fun rename(name: String) {
        val n = name.trim().take(40).ifEmpty { defaultName() }
        deviceName = n
        sp.edit().putString("nearby_name", n).apply()
        // the name is fixed while the engine runs; restart it so others see the new one
        if (ferry != null) { stop(); sync() }
    }

    private fun sync() {
        val want = foreground && (screenOpen || receive)
        if (want && ferry == null && !starting) start()
        if (!want && ferry != null) stop()
    }

    private fun start() {
        starting = true
        Thread({
            try {
                val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                lock = wifi?.createMulticastLock("rustyfiles-nearby")?.apply { setReferenceCounted(false); acquire() }
                val inbox = inbox().also { it.mkdirs() }
                val state = File(app.filesDir, "nearby").also { it.mkdirs() }
                val f = Ferry.start(
                    FerryConfig(
                        name = deviceName, os = "android", stateDir = state.path, inbox = inbox.path,
                        autoAcceptTrusted = true, port = 0u, discovery = true, everyoneMinutes = 10u, localOnly = false,
                    ),
                    Events,
                )
                val vis = runCatching { FerryVisibility.valueOf(sp.getString("nearby_vis", "EVERYONE")!!) }.getOrDefault(FerryVisibility.EVERYONE)
                f.setVisibility(vis)
                visibility = vis
                ferry = f
                running = true
                // the want may have gone while we were starting
                if (!(foreground && (screenOpen || receive))) stop()
            } catch (t: Throwable) {
                toast = "Nearby: ${t.message ?: "couldn’t start"}"
                releaseLock()
            } finally {
                starting = false
            }
        }, "nearby-start").start()
    }

    private fun stop() {
        val f = ferry ?: return
        ferry = null
        running = false
        peers = emptyList()
        offers = emptyList()
        pairing = null
        discoveryProblem = null
        Thread({ runCatching { f.stop() }; releaseLock() }, "nearby-stop").start()
    }

    private fun releaseLock() {
        runCatching { lock?.takeIf { it.isHeld }?.release() }
        lock = null
    }

    fun inbox(): File = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "rustyfiles")

    // ---- actions ---------------------------------------------------------------------------

    fun setVisibilityTo(v: FerryVisibility) {
        sp.edit().putString("nearby_vis", v.name).apply()
        visibility = v
        ferry?.setVisibility(v)
    }

    fun refresh() { ferry?.refresh() }

    fun send(peer: FerryPeer, paths: List<String>) {
        val f = ferry ?: return
        if (paths.isEmpty()) return
        Thread({
            try {
                val id = f.send(peer.id, paths)
                addJob(NearbyJob(id, "To ${peer.name}: ${describe(paths)}", incoming = false))
            } catch (t: Throwable) {
                toast = t.message ?: "Couldn’t send"
            }
        }, "nearby-send").start()
    }

    fun sendToAddress(address: String, paths: List<String>) {
        val f = ferry ?: return
        if (paths.isEmpty()) return
        Thread({
            try {
                val id = f.sendToAddress(address.trim(), paths)
                addJob(NearbyJob(id, "To $address: ${describe(paths)}", incoming = false))
            } catch (t: Throwable) {
                toast = t.message ?: "Couldn’t send"
            }
        }, "nearby-send").start()
    }

    fun pair(peer: FerryPeer) {
        val f = ferry ?: return
        Thread({ runCatching { f.pair(peer.id) }.onFailure { toast = it.message ?: "Couldn’t pair" } }, "nearby-pair").start()
    }

    fun forget(peer: FerryPeer) {
        val f = ferry ?: return
        Thread({ runCatching { f.forget(peer.id) } }, "nearby-forget").start()
    }

    fun confirmPairing(ok: Boolean) {
        val p = pairing ?: return
        pairing = null
        ferry?.confirmPairing(p.first, ok)
    }

    fun accept(o: FerryOffer) {
        offers = offers.filter { it.id != o.id }
        val dir = inbox().also { it.mkdirs() }
        ferry?.accept(o.id, dir.path)
    }

    fun reject(o: FerryOffer) {
        offers = offers.filter { it.id != o.id }
        ferry?.reject(o.id)
    }

    fun cancel(job: NearbyJob) { ferry?.cancel(job.id) }

    fun clearFinished() { jobs = jobs.filter { it.state == 0 } }

    // ---- jobs ------------------------------------------------------------------------------

    private fun describe(paths: List<String>): String =
        if (paths.size == 1) File(paths[0]).name else "${paths.size} items"

    private fun describe(o: FerryOffer): String =
        if (o.names.size == 1) o.names[0] else "${o.fileCount} files"

    private fun addJob(j: NearbyJob) {
        jobs = (listOf(j) + jobs.filter { it.id != j.id }).take(8)
    }

    private inline fun update(id: ULong, f: (NearbyJob) -> NearbyJob) {
        jobs = jobs.map { if (it.id == id) f(it) else it }
    }

    // ---- what the engine tells us (on its own threads) -------------------------------------

    private object Events : FerryListener {
        override fun peersChanged(peers: List<FerryPeer>) {
            Nearby.peers = peers.sortedWith(compareByDescending<FerryPeer> { it.trusted }.thenBy { it.name.lowercase() })
        }

        override fun offer(offer: FerryOffer) {
            if (Nearby.offers.none { it.id == offer.id }) Nearby.offers = Nearby.offers + offer
        }

        override fun receiving(offer: FerryOffer) {
            Nearby.addJob(NearbyJob(offer.transfer, "From ${offer.fromName}: ${Nearby.describe(offer)}", incoming = true, total = offer.totalBytes.toLong()))
        }

        override fun progress(transfer: ULong, done: ULong, total: ULong) {
            val now = System.nanoTime() / 1_000_000
            synchronized(Nearby.lastTick) {
                if (now - (Nearby.lastTick[transfer] ?: 0L) < 150) return
                Nearby.lastTick[transfer] = now
            }
            Nearby.update(transfer) { it.copy(done = done.toLong(), total = total.toLong()) }
        }

        override fun finished(transfer: ULong, result: FerryResult) {
            synchronized(Nearby.lastTick) { Nearby.lastTick.remove(transfer) }
            val job = Nearby.jobs.firstOrNull { it.id == transfer }
            Nearby.update(transfer) {
                it.copy(
                    state = if (result.ok) 1 else 2,
                    done = if (result.ok) it.total else it.done,
                    note = when {
                        result.ok -> null
                        result.cancelled -> "Cancelled"
                        else -> result.error ?: "Failed"
                    },
                )
            }
            if (job?.incoming == true && result.ok) Nearby.toast = "Received into Downloads/rustyfiles"
        }

        override fun pairingCode(peer: String, code: String) { Nearby.pairing = peer to code }

        override fun paired(peer: String, ok: Boolean) {
            Nearby.pairing = null
            Nearby.toast = if (ok) "Paired" else "Pairing didn’t go through"
        }

        override fun visibilityChanged(visibility: FerryVisibility) { Nearby.visibility = visibility }

        override fun status(status: FerryStatus) {
            Nearby.discoveryProblem = (status as? FerryStatus.DiscoveryUnavailable)?.reason
        }

        override fun speedMeasured(peer: String, result: FerrySpeed) {}
    }
}
