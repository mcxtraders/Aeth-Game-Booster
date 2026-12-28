package com.aeth.gamebooster

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF080A0E)
private val CardBg = Color(0xFF151A22)
private val Red = Color(0xFFE13B42)
private val Muted = Color(0xFF8993A2)
private data class GameApp(val label: String, val packageName: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Red, background = Bg, surface = CardBg)) {
                XshiftHome(
                    loadApps = { withContext(Dispatchers.IO) { loadApps() } },
                    launchGame = { pkg ->
                        val launch = packageManager.getLaunchIntentForPackage(pkg)
                        if (launch == null) false else { launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(launch); true }
                    },
                    savedGames = {
                        getSharedPreferences("xshift", MODE_PRIVATE).getStringSet("games", emptySet()).orEmpty().toSet()
                    },
                    saveGames = { set -> getSharedPreferences("xshift", MODE_PRIVATE).edit().putStringSet("games", set.toSet()).apply() },
                    overlayAllowed = { Settings.canDrawOverlays(this) },
                    openOverlaySettings = {
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    },
                    startOverlay = {
                        if (Settings.canDrawOverlays(this)) startForegroundService(Intent(this, OverlayService::class.java))
                    },
                    stopOverlay = { stopService(Intent(this, OverlayService::class.java)) }
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun loadApps(): List<GameApp> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(query, PackageManager.MATCH_ALL)
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == packageName) null else GameApp(info.loadLabel(packageManager).toString(), pkg)
            }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }
}

@Composable
private fun XshiftHome(
    loadApps: suspend () -> List<GameApp>,
    launchGame: (String) -> Boolean,
    savedGames: () -> Set<String>,
    saveGames: (Set<String>) -> Unit,
    overlayAllowed: () -> Boolean,
    openOverlaySettings: () -> Unit,
    startOverlay: () -> Unit,
    stopOverlay: () -> Unit
) {
    val apps = remember { mutableStateListOf<GameApp>() }
    val saved = remember { mutableStateListOf<String>() }
    var tab by remember { mutableStateOf("EXPLORE") }
    var overlayReady by remember { mutableStateOf(overlayAllowed()) }
    var overlayActive by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Xshift is ready. Add a game to your library.") }

    LaunchedEffect(Unit) {
        val installed = loadApps()
        apps.addAll(installed)
        saved.addAll(savedGames().filter { pkg -> installed.any { it.packageName == pkg } })
        overlayReady = overlayAllowed()
    }

    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("XSHIFT", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                    Text("BOOST YOUR GAMES", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("GAME SPACE", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("0.3.0  /  ANDROID", color = Muted, fontSize = 9.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("EXPLORE", "HANDHELD", "GAMEPAD").forEach { item ->
                    Surface(
                        color = if (tab == item) Red.copy(alpha = .2f) else CardBg,
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.clickable { tab = item }
                    ) {
                        Text(item, Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            color = if (tab == item) Color.White else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("MY GAMES", saved.size.toString(), Modifier.weight(1f), saved.isNotEmpty())
                StatCard("OVERLAY", if (overlayReady) "READY" else "NEED SETUP", Modifier.weight(1f), overlayReady)
                StatCard("BACKEND", "NEED SETUP", Modifier.weight(1f), false)
            }
            Surface(Modifier.fillMaxWidth(), color = CardBg, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("FLOATING GAME PANEL", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                            Text(if (overlayReady) "Floating controls" else "Permission required", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(if (overlayActive) "Panel session is enabled." else "Enable the in-game quick panel.", color = Muted, fontSize = 11.sp)
                        }
                        Switch(checked = overlayActive, onCheckedChange = { enabled ->
                            if (enabled) {
                                if (overlayAllowed()) { overlayReady = true; startOverlay(); overlayActive = true }
                                else { openOverlaySettings(); status = "Allow display over other apps, then return and enable the panel." }
                            } else { stopOverlay(); overlayActive = false }
                        })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            overlayReady = overlayAllowed()
                            if (overlayReady) { startOverlay(); overlayActive = true } else openOverlaySettings()
                        }) { Text(if (overlayReady) "START PANEL" else "GRANT PERMISSION") }
                        OutlinedButton(onClick = { status = "Shizuku is not connected yet. Backend integration remains in progress." }) { Text("BACKEND DETAILS") }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("MY GAME LIBRARY", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("${saved.size} ADDED", color = Muted, fontSize = 10.sp)
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("MY GAME LIBRARY", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("${saved.size} ADDED", color = Muted, fontSize = 10.sp)
                if (saved.isEmpty()) {
                    Text("No games added yet. Choose a game below and tap ADD.", color = Muted, fontSize = 11.sp,
                        modifier = Modifier.padding(vertical = 8.dp))
                }
                saved.toList().forEach { pkg ->
                    val app = apps.firstOrNull { it.packageName == pkg }
                    if (app != null) GameRow(app.label, app.packageName, "PLAY", {
                        if (!launchGame(pkg)) status = "Could not launch ${app.label}."
                    }, {
                        saved.remove(pkg); saveGames(saved.toSet())
                    })
                }
                Spacer(Modifier.height(5.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("INSTALLED APPS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("${apps.size} FOUND", color = Muted, fontSize = 9.sp)
                }
                if (apps.isEmpty()) {
                    Text("No launchable apps found. Check app visibility and reload Xshift.", color = Muted, fontSize = 11.sp,
                        modifier = Modifier.padding(vertical = 8.dp))
                } else {
                    apps.filter { it.packageName !in saved }.forEach { app ->
                        GameRow(app.label, app.packageName, "ADD", {
                            saved.add(app.packageName); saveGames(saved.toSet()); status = "${app.label} added."
                        })
                    }
                }
            }
            Text(when (tab) { "HANDHELD" -> "HANDHELD MODE  •  Landscape game launcher"; "GAMEPAD" -> "GAMEPAD MODE  •  Controller-ready library"; else -> "EXPLORE  •  Installed games and library" }, color = Muted, fontSize = 10.sp)
            Text(status, Modifier.align(Alignment.CenterHorizontally), color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier, ready: Boolean = false) {
    Surface(modifier, color = CardBg, shape = RoundedCornerShape(11.dp)) {
        Column(Modifier.padding(11.dp)) {
            Text(label, color = Muted, fontSize = 9.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(6.dp).background(if (ready) Color(0xFF45C486) else Color(0xFFE3A64B), RoundedCornerShape(50)))
                Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun GameRow(title: String, subtitle: String, action: String, onAction: () -> Unit, onRemove: (() -> Unit)? = null) {
    Surface(Modifier.fillMaxWidth(), color = CardBg, shape = RoundedCornerShape(11.dp)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(subtitle, color = Muted, fontSize = 9.sp, maxLines = 1)
            }
            if (onRemove != null) TextButton(onClick = onRemove) { Text("REMOVE", color = Muted, fontSize = 9.sp) }
            Button(onClick = onAction, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 3.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text(action, fontSize = 9.sp) }
        }
    }
}
