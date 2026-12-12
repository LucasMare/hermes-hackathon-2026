package com.cliperoo.app.ui.screens

import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cliperoo.app.core.*
import com.cliperoo.app.nfc.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val COLLECT_PEERS_MS = 3_000L
private const val DISCOVERY_TIMEOUT_MS = 48_000L
private const val CLIENT_TIMEOUT_MS = 9_000L

@Composable
internal fun AutomaticClip(controller: AppController, allowed: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val session = controller.session
    val scope = rememberCoroutineScope()
    val resetEpoch by ProximityDiagnostics.resetEpoch.collectAsState()
    var retry by remember { mutableIntStateOf(0) }
    var resumed by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(true) }
    val id = remember(retry) { NearbyBeacon.sessionId() }
    var picker by remember(retry) { mutableStateOf<List<NearbyBeacon>>(emptyList()) }
    var selection by remember(retry) { mutableStateOf<Long?>(null) }
    var stage by remember(retry) { mutableStateOf("Looking for a Clipper…") }
    var hint by remember(retry) { mutableStateOf<String?>(null) }
    var nfcHost by remember { mutableStateOf<ClipInvitation?>(null) }
    var nfcRead by remember { mutableStateOf(false) }
    var pendingToken by remember(retry) { mutableStateOf<String?>(null) }
    val nfc = remember(context) { NfcAdapter.getDefaultAdapter(context.applicationContext) }
    val hce = remember(context) { context.applicationContext.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION) }
    val permissions = remember { (blePermissions(true).asList() + blePermissions(false)).distinct().toTypedArray() }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        running = true
        retry++
    }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    rememberNfcNotice(nfcHost.takeIf { allowed && running && resumed }, nfcRead && allowed && running && resumed) {
        if (pendingToken == null) pendingToken = it
    }
    LaunchedEffect(allowed, running, resumed, retry, resetEpoch, controller) {
        if (!allowed || !running || !resumed) return@LaunchedEffect
        val radio = NearbyDiscovery(context, id)
        val start = SystemClock.elapsedRealtime()
        val random = Random(id)
        var nextNfcSlot = start
        var reading = random.nextBoolean()
        var reversed = false
        var selected: Long? = null
        var transport: BleInvitation? = null
        var hostBeacon: NearbyBeacon? = null
        var clientDeadline: Long? = null
        var failure: BleFailure? = null
        val clientRetry = BleRecoveryBudget()
        val hostRetry = BleRecoveryBudget()
        var hostStartedAt: Long? = null
        var hostReady = false
        var hostFailed = false
        var attemptedCreate = false
        var creationFinished = false
        var attemptedJoin = false
        fun stopLink() {
            transport?.close()
            transport = null
            hostBeacon = null
            clientDeadline = null
            hostStartedAt = null
        }
        try {
            radio.start()
            ProximityDiagnostics.record("Nearby session started | NFC=${nfc?.isEnabled == true} HCE=$hce")
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val status = session.state.value
                if (status.preview?.other != null || status.completed || now - start >= DISCOVERY_TIMEOUT_MS) {
                    if (status.preview?.other == null && !status.completed) {
                        stage = "Couldn’t connect"
                        hint = "Bring the phones together again and try again."
                        running = false
                        if (status.code != null && !status.loading && !attemptedJoin) session.cancel(notify = false, onlyOpen = true)
                    }
                    break
                }
                val bluetoothOn = context.isBleRadioOn()
                val nfcOn = nfc?.isEnabled == true
                val bluetoothAllowed = context.hasBlePermissions(false)
                hint = when {
                    !bluetoothAllowed -> if (nfcOn) "Allow Nearby devices to also use Bluetooth." else "Allow Nearby devices or turn on NFC."
                    !bluetoothOn -> if (nfcOn) "Bluetooth is off. Hold the backs of the phones together." else "Turn on Bluetooth or NFC."
                    radio.scanFailed -> "Nearby discovery is unavailable. Try again shortly or bring the phones together for NFC."
                    !nfcOn -> "NFC is unavailable. Looking nearby over Bluetooth."
                    else -> null
                }
                if (!bluetoothOn) stopLink()
                val canHost = radio.canAdvertise && !hostFailed && bluetoothOn
                val peers = if (bluetoothOn) radio.peers(now) else emptyList()
                val target = nearbySelection(peers.map { it.beacon }, selection)
                val peer = peers.firstOrNull { it.beacon.id == target?.id }
                val collecting = now - start < COLLECT_PEERS_MS
                val choosing = !collecting && peers.size > 1 && selection == null && clientDeadline == null
                if (choosing) selected = null
                picker = if (choosing) peers.map { it.beacon } else emptyList()
                if (!collecting && !choosing && selected == null) selected = target?.id
                val partner = peers.firstOrNull { it.beacon.id == selected }
                if (partner == null && selected != null && selection == null && clientDeadline == null && hostBeacon == null) {
                    selected = null
                    selection = null
                }
                val local = NearbyBeacon(id, selected ?: 0, canHost, reversed = reversed && canHost, canEmulateNfc = nfcOn && hce)
                val electedHost = partner?.let { localHosts(local, it.beacon) } ?: true
                val invite = status.preview?.invitation
                val stayHost = !collecting && !choosing && canHost && electedHost && clientDeadline == null
                val connect = !choosing && !collecting && partner?.beacon?.ready == true && !electedHost
                stage = when {
                    attemptedJoin || clientDeadline != null -> "Connecting…"
                    choosing || partner != null || peer != null -> "Clipper found"
                    else -> "Looking for a Clipper…"
                }
                val wentPastDeadline = clientDeadline?.let { now >= it } == true ||
                    (!hostReady && hostStartedAt?.let { now - it >= CLIENT_TIMEOUT_MS } == true)
                if (failure != null || wentPastDeadline) {
                    val failedAsClient = clientDeadline != null
                    val retryable = failure?.retryable ?: true
                    stopLink()
                    failure = null
                    if (failedAsClient) {
                        radio.start()
                        when {
                            retryable && canHost && !reversed && selected != null -> {
                                reversed = true
                                ProximityDiagnostics.record("Nearby trying complementary BLE role")
                            }
                            clientRetry.mayRetry(retryable) -> ProximityDiagnostics.record("Nearby retrying selected link")
                            else -> {
                                hint = "Bring the phones together again or try again."
                                break
                            }
                        }
                    } else if (!hostRetry.mayRetry(retryable)) hostFailed = true
                    delay(700)
                    continue
                }
                if (pendingToken != null && !status.loading) {
                    val token = checkNotNull(pendingToken)
                    pendingToken = null
                    if (token == status.code) continue
                    stopLink()
                    radio.close()
                    nfcRead = false
                    nfcHost = null
                    if (status.code != null) session.cancel(notify = false, onlyOpen = true)
                    if (session.state.value.code == null) {
                        attemptedJoin = true
                        stage = "Connecting…"
                        session.join(token, ClipStickerOffer())
                        if (session.state.value.code == null) break
                    }
                    // If the server already sees a guest, keep that one exchange.
                    while (session.state.value.code != null && session.state.value.preview?.other == null &&
                        SystemClock.elapsedRealtime() - start < DISCOVERY_TIMEOUT_MS) delay(150)
                    break
                }
                val desiredHost = local.copy(ready = true)
                if (hostBeacon != null && (!stayHost || desiredHost != hostBeacon)) stopLink()
                radio.beacon(if (stayHost && invite != null || clientDeadline != null || attemptedJoin) null else local)
                if (stayHost && invite != null && hostBeacon == null) {
                    hostReady = false
                    hostBeacon = desiredHost
                    hostStartedAt = now
                    transport = BleInvitation(context, {}, { failure = it }).also { link ->
                        link.host(invite, desiredHost) { hostReady = true }
                    }
                }
                if (connect && clientDeadline == null) {
                    selection = partner.beacon.id
                    stopLink()
                    radio.stopScan()
                    clientDeadline = now + CLIENT_TIMEOUT_MS
                    transport = BleInvitation(context, {}, { failure = it }).also { link ->
                        link.join(partner.device) { if (pendingToken == null) pendingToken = it }
                    }
                }

                // When BLE has found a partner, use complementary NFC roles as well. With
                // NFC alone, independently stagger read/card slots, never enabling both.
                if (partner == null && now >= nextNfcSlot) {
                    reading = !reading
                    nextNfcSlot = now + random.nextLong(1_750, 3_100)
                }
                val nfcEmulate = nfcOn && hce && (partner?.let { localEmulatesNfc(local, it.beacon) } ?: !reading)
                val nfcEligible = nfcOn && !collecting && !choosing && clientDeadline == null
                // Follow an active BLE direction when both paths are available for this pair.
                val nfcCompatible = partner == null || nfcEmulate == electedHost || !canHost && !partner.beacon.canHost
                nfcRead = nfcEligible && nfcCompatible && !nfcEmulate
                nfcHost = invite.takeIf { nfcEligible && nfcCompatible && nfcEmulate }
                val needsInvite = stayHost || (nfcEligible && nfcCompatible && nfcEmulate)
                if (needsInvite && status.code == null && !status.loading && !attemptedCreate) {
                    attemptedCreate = true
                    launch {
                        ProximityDiagnostics.record("Nearby creating standby invitation")
                        withContext(NonCancellable) { session.create(ClipStickerOffer()) }
                        creationFinished = true
                    }
                }
                if (creationFinished && status.error != null && status.code == null) break
                if (!bluetoothOn && !nfcOn || !radio.canScan && !canHost && !nfcOn) break
                delay(240)
            }
        } finally {
            stopLink()
            radio.close()
            nfcHost = null
            nfcRead = false
        }
        if (session.state.value.preview?.other == null && !session.state.value.completed) {
            stage = "Couldn’t connect"
            running = false
        }
    }

    Text(stage, style = MaterialTheme.typography.headlineSmall)
    Text("Bring your phones together.")
    Text("Your nearby label · ${NearbyBeacon(id, canHost = false).label}", style = MaterialTheme.typography.labelLarge)
    if (picker.isNotEmpty()) {
        Text("Choose the label on your friend’s phone.")
        picker.forEach { peer -> OutlinedButton({ selection = peer.id }) { Text(peer.label) } }
    }
    hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (!context.hasBlePermissions(false) || !context.hasBlePermissions(true))
        TextButton({ request.launch(permissions) }) { Text("Allow Nearby devices") }
    if (!running) Button({
        scope.launch {
            if (session.state.value.code != null && session.state.value.preview?.other == null)
                session.cancel(notify = false, onlyOpen = true)
            retry++
            running = true
        }
    }) { Text("Try again") }
    TextButton({
        running = false
        close()
    }) { Text("Cancel") }
}
