package com.cliperoo.app.ui.screens

import android.bluetooth.BluetoothDevice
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

private data class NearbyToken(val code: String, val participant: Long)

@Composable
internal fun BluetoothClip(controller: AppController, owner: String, displayName: String, allowed: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val session = controller.session
    val scope = rememberCoroutineScope()
    val resetEpoch by ProximityDiagnostics.resetEpoch.collectAsState()
    var retry by remember { mutableIntStateOf(0) }
    var resumed by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(true) }
    val id = remember(owner, resetEpoch) { BluetoothVisitIdentity.acquire(owner, resetEpoch, SystemClock.elapsedRealtime()) }
    DisposableEffect(owner, id) {
        onDispose { BluetoothVisitIdentity.depart(owner, id, SystemClock.elapsedRealtime()) }
    }
    val name = remember(displayName) { nearbyNameBytes(displayName) }
    val participants = remember(id) { NearbyParticipants<BluetoothDevice>(id) }
    val choice = remember(id) { NearbyChoice() }
    var picker by remember(id) { mutableStateOf<List<NearbyRow>>(emptyList()) }
    var selectedForUi by remember(id) { mutableStateOf<Long?>(null) }
    var choosing by remember(id) { mutableStateOf(false) }
    var connectingForUi by remember(id) { mutableStateOf(false) }
    var allowedScan by remember { mutableStateOf(context.hasBlePermissions(false)) }
    var allowedAdvertise by remember { mutableStateOf(context.hasBlePermissions(true)) }
    var stage by remember(retry) { mutableStateOf("Looking for a Clipper…") }
    var hint by remember(retry) { mutableStateOf<String?>(null) }
    var pendingToken by remember(retry) { mutableStateOf<NearbyToken?>(null) }
    val permissions = remember { (blePermissions(true).asList() + blePermissions(false)).distinct().toTypedArray() }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        running = true
        retry++
    }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    LaunchedEffect(allowed, running, resumed, retry, resetEpoch, controller) {
        if (!allowed || !running || !resumed) return@LaunchedEffect
        val radio = NearbyDiscovery(context, name, participants)
        val start = SystemClock.elapsedRealtime()
        var reversed = false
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
        var servedTarget: Long? = null
        fun stopLink() {
            transport?.close()
            transport = null
            hostBeacon = null
            clientDeadline = null
            hostStartedAt = null
        }
        try {
            radio.start()
            ProximityDiagnostics.record("Nearby Bluetooth session started")
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val status = session.state.value
                if (status.preview?.other != null || status.completed || now - start >= NearbyTiming.DISCOVERY_MS) {
                    if (status.preview?.other == null && !status.completed) {
                        stage = "Couldn’t connect"
                        hint = "Bring the phones together again and try again."
                        participants.clear()
                        choice.clear()
                        picker = emptyList()
                        selectedForUi = null
                        choosing = false
                        running = false
                        if (status.code != null && !status.loading && !attemptedJoin) session.cancel(notify = false, onlyOpen = true)
                    }
                    break
                }
                val bluetoothOn = context.isBleRadioOn()
                val bluetoothAllowed = context.hasBlePermissions(false)
                val advertiserAllowed = context.hasBlePermissions(true)
                val revoked = (allowedScan && !bluetoothAllowed) || (allowedAdvertise && !advertiserAllowed)
                allowedScan = bluetoothAllowed
                allowedAdvertise = advertiserAllowed
                if (revoked) {
                    participants.clear()
                    choice.clear()
                    picker = emptyList()
                    selectedForUi = null
                    choosing = false
                    hint = "Nearby devices permission changed. Allow access and try again."
                    if (status.code != null && !status.loading) session.cancel(notify = false, onlyOpen = true)
                    break
                }
                hint = when {
                    !bluetoothAllowed -> "Allow Nearby devices to use Bluetooth."
                    !bluetoothOn -> "Turn on Bluetooth to find nearby Clippers."
                    radio.scanFailed -> "Bluetooth discovery is unavailable. Try again shortly or use NFC."
                    else -> null
                }
                if (!bluetoothOn) stopLink()
                val canHost = radio.canAdvertise && !hostFailed && bluetoothOn
                val peers = participants.snapshot(now)
                val collecting = now - start < NearbyTiming.COLLECT_MS
                choice.update(peers, collecting, connecting = clientDeadline != null)
                val selected = choice.selected
                val partner = choice.partner(peers)?.takeIf { bluetoothOn }
                val matching = partner?.let { choice.allowsLink(it, id, canHost) } == true
                val untouched = selected == null && !choice.multiple && (peers.isEmpty() || !bluetoothOn)
                val local = NearbyBeacon(id, selected ?: 0, canHost, reversed = reversed && canHost)
                val electedHost = partner?.let { localHosts(local, it.beacon) } ?: true
                val invite = status.preview?.invitation
                val ongoingHost = !matching && hostBeacon?.target == selected && selected != null &&
                    peers.any { it.id == selected && it.beacon.target == id && now - it.lastSeen <= NearbyTiming.CONNECT_MS }
                val stayHost = !collecting && canHost && clientDeadline == null &&
                    (untouched || matching && electedHost || ongoingHost)
                val connect = !collecting && matching && partner?.beacon?.ready == true && !electedHost
                choosing = choice.multiple || choice.explicit
                selectedForUi = selected
                connectingForUi = attemptedJoin || clientDeadline != null || matching
                picker = peers.filter { it.availability != NearbyAvailability.UNAVAILABLE || it.id == selected }.map { peer ->
                    NearbyRow(peer.id, peer.beacon.label, peer.displayName, peer.availability, bluetoothOn && peer.eligible)
                }
                stage = when {
                    connectingForUi -> "Connecting…"
                    partner != null -> "Clipper found"
                    else -> "Looking for a Clipper…"
                }
                // Retire an exposed invitation before reusing this host for a different choice.
                // A concurrent claim goes to the existing mutual-consent screen.
                if (invite != null && pendingToken == null && !status.loading &&
                    servedTarget?.let { it != local.target } == true && (selected != null || choice.multiple)) {
                    stopLink()
                    radio.beacon(local)
                    session.cancel(notify = false, onlyOpen = true)
                    if (session.state.value.code != null) {
                        while (session.state.value.preview?.other == null &&
                            session.state.value.code != null &&
                            SystemClock.elapsedRealtime() - start < NearbyTiming.DISCOVERY_MS) delay(150)
                        break
                    }
                    attemptedCreate = false
                    creationFinished = false
                    servedTarget = null
                    continue
                }
                val wentPastDeadline = clientDeadline?.let { now >= it } == true ||
                    (!hostReady && hostStartedAt?.let { now - it >= NearbyTiming.CONNECT_MS } == true)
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
                    if (token.code == status.code || token.participant != selected) continue
                    stopLink()
                    radio.close()
                    attemptedJoin = true
                    stage = "Connecting…"
                    if (!joinNearbyInvitation(session, token.code)) break
                    // If the server already sees a guest, keep that one exchange.
                    while (session.state.value.code != null && session.state.value.preview?.other == null &&
                        SystemClock.elapsedRealtime() - start < NearbyTiming.DISCOVERY_MS) delay(150)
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
                        link.host(invite, desiredHost, name) {
                            servedTarget = desiredHost.target
                            hostReady = true
                        }
                    }
                }
                if (connect && clientDeadline == null) {
                    val target = checkNotNull(partner)
                    stopLink()
                    radio.stopScan()
                    clientDeadline = now + NearbyTiming.CONNECT_MS
                    transport = BleInvitation(context, {}, { failure = it }).also { link ->
                        link.join(target.endpoint) {
                            if (pendingToken == null) pendingToken = NearbyToken(it, target.id)
                        }
                    }
                }

                if (stayHost && status.code == null && !status.loading && !attemptedCreate) {
                    attemptedCreate = true
                    launch {
                        ProximityDiagnostics.record("Nearby creating standby invitation")
                        withContext(NonCancellable) { session.create(ClipStickerOffer()) }
                        creationFinished = true
                    }
                }
                if (creationFinished && status.error != null && status.code == null) break
                if (!bluetoothOn || !radio.canScan && !canHost) break
                delay(240)
            }
        } finally {
            stopLink()
            radio.close()
            pendingToken = null
        }
        if (session.state.value.preview?.other == null && !session.state.value.completed) {
            stage = "Couldn’t connect"
            connectingForUi = false
            running = false
        }
    }

    fun restart(release: Boolean) {
        scope.launch {
            running = false
            val previous = session.state.first { !it.loading }
            if (previous.code != null && previous.preview?.other == null)
                session.cancel(notify = false, onlyOpen = true)
            if (!allowed) return@launch
            if (release) choice.release()
            retry++
            running = true
        }
    }

    NearbyClippers(id, stage, running, picker, selectedForUi, connectingForUi, choosing) { picked ->
        if (running) choice.choose(picked, participants.snapshot(SystemClock.elapsedRealtime()))
    }
    hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (!context.hasBlePermissions(false) || !context.hasBlePermissions(true))
        TextButton({ request.launch(permissions) }) { Text("Allow Nearby devices") }
    if (!running) Button({ restart(release = false) }) { Text("Try again") }
    if (choosing && selectedForUi != null && !connectingForUi)
        TextButton({ restart(release = true) }) { Text("Choose another Clipper") }
    TextButton({
        running = false
        participants.clear()
        choice.clear()
        close()
    }) { Text("Cancel") }
}
