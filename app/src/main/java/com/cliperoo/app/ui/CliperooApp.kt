package com.cliperoo.app.ui
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cliperoo.app.R
import com.cliperoo.app.core.*
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private val ink=Color(0xFF293C34)
private val cream=Color(0xFFF9F4E8)
private val green=Color(0xFF416B57)
@Composable
fun CliperooApp(controller: AppController) {
    val s by controller.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf("Home") }
    var message by remember { mutableStateOf("") }
    val scope=rememberCoroutineScope()
    MaterialTheme(colorScheme=lightColorScheme(primary=green, background=cream, surface=Color(0xFFFFFBF2), onSurface=ink)) {
        Scaffold(containerColor=cream, bottomBar={ NavigationBar { listOf("Home","Paper","CLIP","Archive","Apps").forEach { label -> NavigationBarItem(selected=tab==label,onClick={tab=label;message=""},icon={Text(when(label){"Home"->"⌂";"Paper"->"✎";"CLIP"->"∞";"Archive"->"▤";else->"⚙"})},label={Text(label,fontSize=10.sp)}) } } }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("cliperoo.",style=MaterialTheme.typography.headlineLarge,color=ink)
                Text("Collect memories, not screen time.",color=green)
                if(controller.wellbeing.mode==Mode.DEMO || controller.social.mode==Mode.DEMO) Text("DEMO • ${if(controller.wellbeing.mode==Mode.DEMO) "simulated usage" else "live usage"} / ${if(controller.social.mode==Mode.DEMO) "local exchange" else "live exchange"}",color=Color(0xFF8A502E),style=MaterialTheme.typography.labelMedium)
                when(tab) {
                    "Home" -> {
                        Text(if(s.profile.name.isBlank()) "Meet your Clipper" else "Hey, ${s.profile.name}.",style=MaterialTheme.typography.titleLarge)
                        PaperView(s.profile.paper,s.wellbeing)
                        Text(when(s.wellbeing.mood){ClipperMood.HAPPY->"We've got room to breathe today.";ClipperMood.RESTLESS->"Another little scroll? Don't get lost.";ClipperMood.FRUSTRATED->"Remember what we picked up the phone for?";ClipperMood.EXHAUSTED->"Quite the rabbit hole. We can still turn it around."},color=ink)
                        if(controller.wellbeing.mode==Mode.DEMO) {
                            OutlinedButton(onClick={controller.simulate(30)},modifier=Modifier.fillMaxWidth()){Text("Simulate unwanted usage")}
                            Button(onClick={controller.simulate(-25)},modifier=Modifier.fillMaxWidth()){Text("Simulate time away")}
                        } else Button(onClick={controller.refresh()}) { Text("Refresh habits") }
                    }
                    "Paper" -> {
                        OutlinedTextField(value=s.profile.name,onValueChange=controller::name,label={Text("Your name")},singleLine=true,modifier=Modifier.fillMaxWidth())
                        PaperView(s.profile.paper,s.wellbeing)
                        Text("Paper texture")
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("cream","sage","rose").forEach { style->FilterChip(selected=s.profile.paper.style==style,onClick={controller.style(style)},label={Text(style)}) }}
                        Text("Decorate your paper")
                        stickerCatalog.entries.chunked(4).forEach { row -> Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){row.forEach { (id,emoji)->FilterChip(selected=s.profile.paper.stickers.any{it.id==id},onClick={controller.toggleSticker(id)},label={Text(emoji,fontSize=18.sp)}) }} }
                        Text("Your signature sticker")
                        stickerCatalog.entries.chunked(4).forEach { row -> Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){row.forEach { (id,emoji)->FilterChip(selected=s.profile.signature==id,onClick={controller.signature(id)},label={Text(emoji,fontSize=18.sp)}) }} }
                    }
                    "Apps" -> {
                        Text("Which apps do you get lost in?",style=MaterialTheme.typography.titleLarge)
                        Text("No timers. No daily limits.")
                        appOptions.forEach { app -> Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(app.name,Modifier.weight(1f));Checkbox(checked=app.id in s.selectedApps,onCheckedChange={controller.toggleApp(app.id)})} }
                    }
                    "CLIP" -> {
                        Text("Two people. One memory.",style=MaterialTheme.typography.titleLarge)
                        Text("Exchange your signature stickers and preserve both papers.")
                        PaperView(s.profile.paper,WellbeingState())
                        if(controller.social.mode==Mode.DEMO) Button(onClick={scope.launch{try{controller.demoClip();message="Demo memory saved to your Archive."}catch(e:Exception){message=e.message?:"Exchange failed"}}},modifier=Modifier.fillMaxWidth()){Text("CLIP with a demo friend")}
                        else Text("Live invite controls must be connected by integration lead.")
                        if(message.isNotEmpty()) Text(message,color=green)
                    }
                    "Archive" -> {
                        Text("Your memories",style=MaterialTheme.typography.titleLarge)
                        if(s.archive.isEmpty()) Text("Your first CLIP will leave a memory here.")
                        s.archive.forEach { event -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Text("With ${event.other.name.ifBlank { "Friend" }} • ${stickerCatalog[event.other.signature].orEmpty()}",style=MaterialTheme.typography.titleMedium)
                            Text(DateFormat.getDateTimeInstance().format(Date(event.createdAt)),style=MaterialTheme.typography.labelSmall)
                            Text("Your paper at that moment");PaperView(event.own.paper,WellbeingState(),180)
                            Text("Their paper at that moment");PaperView(event.other.paper,WellbeingState(),180)
                        } } }
                    }
                }
            }
        }
    }
}
@Composable
fun PaperView(paper: Paper, wellbeing: WellbeingState, height: Int = 300) {
    val bg=when(paper.style){"sage"->Color(0xFFE0EBDD);"rose"->Color(0xFFF3DED8);else->Color(0xFFFFFBEC)}
    val resource=when(wellbeing.mood){ClipperMood.HAPPY->R.drawable.clipper_happy;ClipperMood.RESTLESS->R.drawable.clipper_restless;ClipperMood.FRUSTRATED->R.drawable.clipper_frustrated;ClipperMood.EXHAUSTED->R.drawable.clipper_exhausted}
    Card(Modifier.fillMaxWidth().height(height.dp),shape=RoundedCornerShape(8.dp),colors=CardDefaults.cardColors(containerColor=bg)) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
            val w=maxWidth;val h=maxHeight
            Canvas(Modifier.fillMaxSize()) {
                val a=wellbeing.strain.coerceIn(0,100)/100f
                if(a>0f) {
                    drawLine(Color(0xFF82765E).copy(alpha=a*.65f),Offset(0f,size.height*.28f),Offset(size.width*.55f,size.height*.53f),2.dp.toPx(),StrokeCap.Round)
                    drawLine(Color(0xFF82765E).copy(alpha=a*.6f),Offset(size.width*.55f,size.height*.53f),Offset(size.width,size.height*.2f),2.dp.toPx())
                    drawLine(Color(0xFF82765E).copy(alpha=a*.6f),Offset(size.width*.55f,size.height*.53f),Offset(size.width*.42f,size.height),2.dp.toPx())
                }
            }
            paper.stickers.forEach { sticker -> Text(stickerCatalog[sticker.id].orEmpty(),fontSize=28.sp,modifier=Modifier.offset(w*sticker.x.coerceIn(0f,.8f),h*sticker.y.coerceIn(0f,.8f)).rotate(sticker.rotation)) }
            Image(painterResource(resource),contentDescription="Clipper ${wellbeing.mood.name.lowercase()}",modifier=Modifier.align(Alignment.TopEnd).size((height*.48f).dp))
        }
    }
}
