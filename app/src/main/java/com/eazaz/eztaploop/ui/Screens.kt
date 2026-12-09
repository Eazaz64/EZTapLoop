package com.eazaz.eztaploop.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eazaz.eztaploop.data.Click
import com.eazaz.eztaploop.data.ClickMode
import com.eazaz.eztaploop.data.Script
import com.eazaz.eztaploop.data.ScriptStore
import java.io.File

// ------------------------------------------------------------------ theme

val Bg = Color(0xFF0E1014)
val Card = Color(0xFF171A21)
val Border = Color(0xFF262A33)
val TextMain = Color(0xFFECEEF2)
val Muted = Color(0xFF9AA1AE)
val Accent = Color(0xFF5EEAD4)
val AccentDark = Color(0xFF12302B)
val Warn = Color(0xFFFDBA74)
val Danger = Color(0xFFFCA5A5)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Bg,
            background = Bg,
            surface = Card,
            onSurface = TextMain,
            onBackground = TextMain,
        ),
    ) {
        Box(Modifier.fillMaxSize().background(Bg)) { content() }
    }
}

enum class SetupItem { ACCESSIBILITY, OVERLAY, BATTERY, NOTIFICATIONS, APP_INFO }

data class SetupState(
    val accessibility: Boolean,
    val overlay: Boolean,
    val battery: Boolean,
    val notifications: Boolean,
)

private val cardShape = RoundedCornerShape(16.dp)

@Composable
private fun CardBox(
    modifier: Modifier = Modifier,
    border: Color = Border,
    fill: Color = Card,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(fill)
            .border(1.dp, border, cardShape)
            .padding(14.dp),
    ) { content() }
}

// ------------------------------------------------------------------ home

@Composable
fun HomeScreen(
    refreshKey: Int,
    store: ScriptStore,
    setup: SetupState,
    bubbleOn: Boolean,
    onStartBubble: () -> Unit,
    onStopBubble: () -> Unit,
    onFix: (SetupItem) -> Unit,
    onOpenScript: (String) -> Unit,
) {
    val scripts = remember(refreshKey) { store.list() }
    var showRestrictedHelp by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Accent),
                contentAlignment = Alignment.Center,
            ) { Text("⟲", color = Bg, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(10.dp))
            Text("EZ TapLoop", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
        }

        // Bubble card
        CardBox(border = Color(0xFF1F5249), fill = AccentDark) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (bubbleOn) "Bubble is on" else "Bubble is off",
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextMain,
                )
                Text(
                    if (bubbleOn) "Switch to your game and tap the bubble. Run scripts from the bubble."
                    else "Turn it on, choose \"Entire screen\" when Android asks, then switch to your game and tap the bubble.",
                    fontSize = 13.sp, color = Color(0xFFA7D9CF),
                )
                if (bubbleOn) {
                    OutlinedButton(
                        onClick = onStopBubble,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        border = BorderStroke(1.dp, Accent),
                    ) { Text("Turn off bubble", color = Accent, fontSize = 16.sp) }
                } else {
                    Button(
                        onClick = onStartBubble,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("Start click & capture mode", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }

        // Setup card
        val ready = listOf(setup.accessibility, setup.overlay, setup.battery, setup.notifications).count { it }
        CardBox {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row {
                    Text("SETUP", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Muted, modifier = Modifier.weight(1f))
                    Text("$ready of 4 ready", fontSize = 13.sp, color = if (ready == 4) Accent else Warn)
                }
                SetupRow("Accessibility (lets the app tap)", setup.accessibility) { onFix(SetupItem.ACCESSIBILITY) }
                SetupRow("Display over other apps (bubble)", setup.overlay) { onFix(SetupItem.OVERLAY) }
                SetupRow("Battery: no restrictions", setup.battery) { onFix(SetupItem.BATTERY) }
                SetupRow("Notifications (tells you when a script stops)", setup.notifications) { onFix(SetupItem.NOTIFICATIONS) }
                if (!setup.accessibility) {
                    Text(
                        "Accessibility greyed out? Tap here for help.",
                        fontSize = 13.sp, color = Accent, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { showRestrictedHelp = true },
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 8.dp)) {
            Text("Script menu", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextMain, modifier = Modifier.weight(1f))
            Text("${scripts.size} script${if (scripts.size == 1) "" else "s"}", fontSize = 13.sp, color = Muted)
        }
        if (scripts.isEmpty()) {
            Text(
                "No scripts yet. Start click & capture mode, open the bubble in your game and tap ＋ Add click.",
                fontSize = 14.sp, color = Muted,
            )
        }
        scripts.forEach { s ->
            CardBox(Modifier.clickable { onOpenScript(s.id) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row {
                        Text(s.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextMain, modifier = Modifier.weight(1f))
                        Text("${s.clicks.size} clicks · loop ${s.repeat}×", fontSize = 13.sp, color = Muted)
                    }
                    if (s.clicks.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            s.clicks.take(4).forEachIndexed { i, c ->
                                Thumb(store.templateFile(s.id, c.id), i + 1, Modifier.weight(1f).height(44.dp))
                            }
                            repeat(maxOf(0, 4 - s.clicks.size)) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showRestrictedHelp) {
        AlertDialog(
            onDismissRequest = { showRestrictedHelp = false },
            confirmButton = {
                TextButton(onClick = { showRestrictedHelp = false; onFix(SetupItem.APP_INFO) }) { Text("Open App info") }
            },
            dismissButton = { TextButton(onClick = { showRestrictedHelp = false }) { Text("Close") } },
            title = { Text("Allow restricted settings") },
            text = {
                Text(
                    "Android blocks Accessibility for apps installed from an APK file.\n\n" +
                        "1. Open App info for EZ TapLoop.\n" +
                        "2. Tap ⋮ (top right) → Allow restricted settings.\n" +
                        "3. Go back to Accessibility and turn on EZ TapLoop.",
                )
            },
        )
    }
}

@Composable
private fun SetupRow(label: String, ok: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(enabled = !ok, onClick = onClick).padding(vertical = 2.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (ok) Accent else Color(0xFFFB923C)))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 13.sp, color = TextMain, modifier = Modifier.weight(1f))
        if (!ok) Text("Fix", fontSize = 13.sp, color = Accent, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Thumb(file: File, number: Int, modifier: Modifier) {
    val bmp: ImageBitmap? = remember(file.absolutePath, file.lastModified()) {
        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() else null
    }
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF16263A))) {
        if (bmp != null) {
            Image(bmp, contentDescription = "Click $number picture", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier.padding(3.dp).size(18.dp).clip(CircleShape).background(Accent),
            contentAlignment = Alignment.Center,
        ) { Text("$number", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Bg) }
    }
}

// ------------------------------------------------------------------ editor

@Composable
fun EditorScreen(store: ScriptStore, scriptId: String, onBack: () -> Unit) {
    var script by remember(scriptId) { mutableStateOf(store.load(scriptId)) }
    var confirmDelete by remember { mutableStateOf(false) }
    val s = script
    if (s == null) {
        Column(Modifier.padding(24.dp)) {
            Text("This script no longer exists.", color = TextMain)
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }

    fun update(n: Script) {
        script = n
        store.save(n)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                @Suppress("DEPRECATION")
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = TextMain)
            }
            OutlinedTextField(
                value = s.name,
                onValueChange = { update(s.copy(name = it.take(40))) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = fieldColors(),
                textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
        }
        Text("Changes save automatically.", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 12.dp))

        CardBox {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Repeat whole script", fontSize = 12.sp, color = Muted)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { update(s.copy(repeat = maxOf(1, s.repeat - 1))) }, modifier = Modifier.size(44.dp),
                            contentPadding = ButtonDefaults.TextButtonContentPadding) { Text("−", color = TextMain, fontSize = 18.sp) }
                        Text("${s.repeat}×", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextMain,
                            modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        OutlinedButton(onClick = { update(s.copy(repeat = minOf(999, s.repeat + 1))) }, modifier = Modifier.size(44.dp),
                            contentPadding = ButtonDefaults.TextButtonContentPadding) { Text("+", color = TextMain, fontSize = 18.sp) }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Wait between loops", fontSize = 12.sp, color = Muted)
                    DurationField(key = "${s.id}-loop", ms = s.loopWaitMs) { update(s.copy(loopWaitMs = it)) }
                }
            }
        }

        Text("CLICKS · IN ORDER", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Muted, modifier = Modifier.padding(top = 6.dp))
        if (s.clicks.isEmpty()) {
            Text("No clicks yet. Add them from the bubble with ＋ Add click.", fontSize = 14.sp, color = Muted)
        }
        s.clicks.forEachIndexed { i, c ->
            ClickCard(
                store = store,
                scriptId = s.id,
                number = i + 1,
                click = c,
                canUp = i > 0,
                canDown = i < s.clicks.size - 1,
                onChange = { nc -> update(s.copy(clicks = s.clicks.toMutableList().also { it[i] = nc })) },
                onMove = { dir ->
                    val list = s.clicks.toMutableList()
                    val j = i + dir
                    val tmp = list[i]; list[i] = list[j]; list[j] = tmp
                    update(s.copy(clicks = list))
                },
                onDelete = {
                    store.deleteClickFiles(s.id, c.id)
                    update(s.copy(clicks = s.clicks.filterIndexed { k, _ -> k != i }))
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { confirmDelete = true },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            border = BorderStroke(1.dp, Color(0xFF4B1D1D)),
        ) { Text("Delete this script", color = Danger) }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; store.delete(s.id); onBack() }) { Text("Delete", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
            title = { Text("Delete ${s.name}?") },
            text = { Text("Its clicks and pictures are removed. This can't be undone.") },
        )
    }
}

@Composable
private fun ClickCard(
    store: ScriptStore,
    scriptId: String,
    number: Int,
    click: Click,
    canUp: Boolean,
    canDown: Boolean,
    onChange: (Click) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    CardBox {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(Border),
                    contentAlignment = Alignment.Center,
                ) { Text("$number", fontWeight = FontWeight.Bold, color = TextMain) }
                Spacer(Modifier.width(10.dp))
                Thumb(store.templateFile(scriptId, click.id), number, Modifier.width(120.dp).height(64.dp))
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { onMove(-1) }, enabled = canUp) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up", tint = if (canUp) TextMain else Border)
                }
                IconButton(onClick = { onMove(1) }, enabled = canDown) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down", tint = if (canDown) TextMain else Border)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete click $number", tint = Danger)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeButton("Find icon", click.mode == ClickMode.FIND_ICON, Modifier.weight(1f)) {
                    onChange(click.copy(mode = ClickMode.FIND_ICON))
                }
                ModeButton("Tap after time", click.mode == ClickMode.TAP_AFTER_TIME, Modifier.weight(1f)) {
                    onChange(click.copy(mode = ClickMode.TAP_AFTER_TIME))
                }
            }
            Text("Touch", fontSize = 12.sp, color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ModeButton("Tap", click.holdMs <= 0, Modifier.weight(1f)) {
                    onChange(click.copy(holdMs = 0))
                }
                ModeButton("Hold", click.holdMs > 0, Modifier.weight(1f)) {
                    if (click.holdMs <= 0) onChange(click.copy(holdMs = 1_000))
                }
            }
            if (click.holdMs > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Hold for", fontSize = 13.sp, color = TextMain, modifier = Modifier.weight(1f))
                    HoldField(key = "${click.id}-hold", ms = click.holdMs, modifier = Modifier.weight(1f)) {
                        onChange(click.copy(holdMs = it))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (click.mode == ClickMode.FIND_ICON) "Wait before looking" else "Wait, then tap", fontSize = 12.sp, color = Muted)
                    DurationField(key = "${click.id}-wait", ms = click.waitMs) { onChange(click.copy(waitMs = it)) }
                }
                if (click.mode == ClickMode.FIND_ICON) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Give up after", fontSize = 12.sp, color = Muted)
                        DurationField(key = "${click.id}-give", ms = click.giveUpMs, minMs = 1000) { onChange(click.copy(giveUpMs = it)) }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            if (click.mode == ClickMode.FIND_ICON) {
                Text(
                    "Not found in time → script stops and notifies you.",
                    fontSize = 12.sp, color = Warn,
                )
            }
        }
    }
}

@Composable
private fun ModeButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .height(40.dp)
            .clip(shape)
            .background(if (selected) AccentDark else Color.Transparent)
            .border(1.dp, if (selected) Accent else Border, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 13.sp, color = if (selected) Accent else TextMain, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** Hold time in seconds, decimals allowed (0.5, 1.5 …). Stores milliseconds, 0.1–59 s. */
@Composable
private fun HoldField(key: String, ms: Long, modifier: Modifier, onChange: (Long) -> Unit) {
    var text by remember(key) {
        mutableStateOf(if (ms % 1000 == 0L) (ms / 1000).toString() else (ms / 1000.0).toString())
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { v ->
                val clean = v.filter { it.isDigit() || it == '.' }.take(5)
                text = clean
                val sec = clean.toDoubleOrNull() ?: return@OutlinedTextField
                if (sec > 0) onChange((sec * 1000).toLong().coerceIn(100L, 59_000L))
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
            colors = fieldColors(),
        )
        Spacer(Modifier.width(6.dp))
        Text("s", color = Accent, fontWeight = FontWeight.SemiBold)
    }
}

/** A number box plus a s / min switch. Stores milliseconds. */
@Composable
private fun DurationField(key: String, ms: Long, minMs: Long = 0, onChange: (Long) -> Unit) {
    val startInMin = ms >= 60_000 && ms % 60_000 == 0L
    var inMin by remember(key) { mutableStateOf(startInMin) }
    var text by remember(key) {
        mutableStateOf(if (startInMin) (ms / 60_000).toString() else (ms / 1000).toString())
    }

    fun push(t: String, minutes: Boolean) {
        val n = t.toLongOrNull() ?: return
        val v = if (minutes) n * 60_000 else n * 1000
        onChange(maxOf(minMs, v))
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { v ->
                val clean = v.filter { it.isDigit() }.take(5)
                text = clean
                push(clean, inMin)
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
            colors = fieldColors(),
        )
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .height(48.dp)
                .width(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Card)
                .border(1.dp, Border, RoundedCornerShape(10.dp))
                .clickable {
                    inMin = !inMin
                    push(text, inMin)
                },
            contentAlignment = Alignment.Center,
        ) { Text(if (inMin) "min" else "s", color = Accent, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextMain,
    unfocusedTextColor = TextMain,
    focusedBorderColor = Accent,
    unfocusedBorderColor = Border,
    cursorColor = Accent,
)
