package com.aeth.gamebooster

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Background = Color(0xFF090B10)
private val Panel = Color(0xFF141923)
private val Accent = Color(0xFFB7F34A)
private val Muted = Color(0xFF8993A4)

private data class GameApp(val label: String, val packageName: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                XshiftHome(
                    loadApps = { withContext(Dispatchers.IO) { loadLaunchableApps() } },
                    launchGame = { packageName -> launchGame(packageName) },
                    loadSavedGames = {
                        getSharedPreferences("xshift", MODE_PRIVATE)
                            .getStringSet("games", emptySet()).orEmpty().toSet()
                    },
                    saveGames = { packages ->
                        getSharedPreferences("xshift", MODE_PRIVATE).edit()
                            .putStringSet("games", packages.toSet()).apply()
                    },
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun loadLaunchableApps(): List<GameApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNull { info ->
                val packageName = info.activityInfo?.packageName ?: return@mapNotNull null
                if (packageName == packageNameOfThisApp()) return@mapNotNull null
                GameApp(
                    label = info.loadLabel(packageManager).toString(),
                    packageName = packageName,
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    private fun packageNameOfThisApp() = applicationContext.packageName

    private fun launchGame(packageName: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return true
    }
}

@Composable
private fun XshiftHome(
    loadApps: suspend () -> List<GameApp>,
    launchGame: (String) -> Boolean,
    loadSavedGames: () -> Set<String>,
    saveGames: (Set<String>) -> Unit,
) {
    val apps = remember { mutableStateListOf<GameApp>() }
    val saved = remember { mutableStateListOf<String>() }
    var activeGame by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf("Choose the games you want quick access to.") }

    LaunchedEffect(Unit) {
        apps.clear()
        apps.addAll(loadApps())
        saved.addAll(loadSavedGames().filter { pkg -> apps.any { it.packageName == pkg } })
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("XSHIFT", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                    Text("BOOST YOUR GAMES", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("0.2.0", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            Column(
                modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(22.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("GAME SESSION", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
                Text(
                    text = activeGame ?: "No active session",
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (activeGame == null) notice else "Game launch requested. Xshift does not change system settings in this build.",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
                if (activeGame != null) {
                    OutlinedButton(
                        onClick = { activeGame = null; notice = "Session ended." },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent),
                    ) { Text("End session") }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("MY GAMES", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text("${saved.size} added", color = Muted, fontSize = 11.sp)
            }

            if (saved.isEmpty()) {
                Text("Add a game from the installed apps list below.", color = Muted, fontSize = 12.sp)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(saved.toList(), key = { it }) { pkg ->
                        val app = apps.firstOrNull { it.packageName == pkg }
                        if (app != null) {
                            GameRow(
                                title = app.label,
                                subtitle = app.packageName,
                                action = "PLAY",
                                onAction = {
                                    if (launchGame(pkg)) {
                                        activeGame = app.label
                                        notice = "Session started."
                                    } else notice = "This app does not expose a launch activity."
                                },
                                onRemove = {
                                    saved.remove(pkg)
                                    saveGames(saved.toSet())
                                },
                            )
                        }
                    }
                }
            }

            Text("INSTALLED APPS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(apps.filter { it.packageName !in saved }, key = { it.packageName }) { app ->
                    GameRow(
                        title = app.label,
                        subtitle = app.packageName,
                        action = "ADD",
                        onAction = {
                            saved.add(app.packageName)
                            saveGames(saved.toSet())
                            notice = "${app.label} added to My Games."
                        },
                    )
                }
            }

            Text(
                "Game launcher foundation • No root required • No hidden system changes",
                modifier = Modifier.align(Alignment.CenterHorizontally),
                color = Muted,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun GameRow(
    title: String,
    subtitle: String,
    action: String,
    onAction: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, color = Muted, fontSize = 9.sp, maxLines = 1)
        }
        if (onRemove != null) {
            OutlinedButton(
                onClick = onRemove,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Muted),
            ) { Text("REMOVE", fontSize = 9.sp) }
        }
        Button(
            onClick = onAction,
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Background),
        ) { Text(action, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
    }
}
