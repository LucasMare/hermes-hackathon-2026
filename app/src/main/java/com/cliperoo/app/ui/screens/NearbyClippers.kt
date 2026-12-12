package com.cliperoo.app.ui.screens

import android.animation.ValueAnimator
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cliperoo.app.R
import com.cliperoo.app.nfc.NearbyAvailability
import com.cliperoo.app.nfc.NearbyBeacon
import com.cliperoo.app.ui.theme.DeskInk
import com.cliperoo.app.ui.theme.DeskIvory

internal data class NearbyRow(
    val id: Long, val label: String, val name: String?, val availability: NearbyAvailability, val eligible: Boolean
)

@Composable
internal fun NearbyClippers(
    localId: Long, stage: String, running: Boolean, peers: List<NearbyRow>, selected: Long?,
    connecting: Boolean, manual: Boolean, choose: (Long) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Nearby Clippers", style = MaterialTheme.typography.headlineSmall)
        if (running && ValueAnimator.areAnimatorsEnabled()) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
    }
    Text(if (peers.isEmpty()) "Bring your phones together." else "Choose who you want to CLIP with.")
    Text(stage, style = MaterialTheme.typography.bodyMedium)
    Text("Your nearby label · ${NearbyBeacon(localId, canHost = false).label}", style = MaterialTheme.typography.labelLarge)
    if (peers.isNotEmpty()) LazyColumn(
        Modifier.fillMaxWidth().heightIn(max = 300.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(peers, key = { it.id }) { peer ->
            val selectedPeer = peer.id == selected
            val status = when {
                selectedPeer && connecting -> "Connecting"
                selectedPeer && manual && running && peer.eligible -> "Connecting"
                !running -> "Unavailable"
                peer.availability == NearbyAvailability.RECONNECTING -> "Reconnecting"
                !peer.eligible -> "Unavailable"
                else -> "Ready to CLIP"
            }
            val shape = RoundedCornerShape(6.dp)
            Row(
                Modifier.fillMaxWidth().background(DeskIvory, shape)
                    .border(1.dp, DeskInk.copy(alpha = if (selectedPeer) .66f else .16f), shape)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(painterResource(R.drawable.clipper_wooden_happy), null, Modifier.size(33.dp))
                Column(Modifier.weight(1f)) {
                    Text(peer.name ?: peer.label, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (peer.name == null) "" else peer.label, style = MaterialTheme.typography.labelSmall,
                        minLines = 1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val dot = when (status) {
                            "Ready to CLIP" -> Color(0xFF45654A)
                            "Unavailable" -> Color(0xFF786E65)
                            else -> Color(0xFF945E23)
                        }
                        Box(Modifier.size(6.dp).background(dot, CircleShape))
                        Text(status, style = MaterialTheme.typography.labelMedium, color = DeskInk)
                    }
                }
                if (running && peer.eligible && (!manual || selected == null) && !connecting) {
                    OutlinedButton(onClick = { choose(peer.id) },
                        modifier = Modifier.semantics { contentDescription = "Clip with ${peer.name ?: peer.label}" },
                        contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Text("Clip-it")
                    }
                }
            }
        }
    }
}
