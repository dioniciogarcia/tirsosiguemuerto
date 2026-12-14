package com.workspacehelper.app

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

// -------- language --------
object Lang {
    var code by mutableStateOf("en")
    fun load() { code = Repo.prefs.getString("lang", "en") ?: "en" }
    fun set(c: String) { code = c; Repo.prefs.edit().putString("lang", c).apply() }
    fun t(en: String, es: String) = if (code == "es") es else en
}

// -------- data access --------
object Repo {
    lateinit var prefs: SharedPreferences
    fun isReady() = ::prefs.isInitialized
    fun url() = prefs.getString("url", "") ?: ""
    fun secret() = prefs.getString("secret", "") ?: ""
    fun deviceId() = prefs.getString("deviceId", "") ?: ""
    private fun fb(path: String) = Net.fbUrl(url(), path, secret())

    suspend fun getStatus(): JSONObject? = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices/${deviceId()}/status")) ?: return@withContext null
        try { if (r == "null") null else JSONObject(r) } catch (e: Exception) { null }
    }

    suspend fun getScreenshot(): JSONObject? = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices/${deviceId()}/status/screenshot")) ?: return@withContext null
        try { if (r == "null") null else JSONObject(r) } catch (e: Exception) { null }
    }

    suspend fun listDevices(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices")) ?: return@withContext emptyList()
        try {
            val o = JSONObject(r)
            val out = mutableListOf<Pair<String, String>>()
            o.keys().forEach { id ->
                val name = o.optJSONObject(id)?.optJSONObject("status")?.optString("device_name", id) ?: id
                out.add(id to name)
            }
            out
        } catch (e: Exception) { emptyList() }
    }

    suspend fun send(type: String, args: String = "{}"): String? = withContext(Dispatchers.IO) {
        val body = """{"type":"$type","args":$args,"ts":${System.currentTimeMillis()}}"""
        val r = Net.post(fb("devices/${deviceId()}/commands"), body) ?: return@withContext null
        try { JSONObject(r).optString("name", null) } catch (e: Exception) { null }
    }

    suspend fun getAck(): JSONObject? = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices/${deviceId()}/last_ack")) ?: return@withContext null
        try { if (r == "null") null else JSONObject(r) } catch (e: Exception) { null }
    }

    suspend fun getHistory(date: String): JSONObject? = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices/${deviceId()}/history/$date")) ?: return@withContext null
        try { if (r == "null") null else JSONObject(r) } catch (e: Exception) { null }
    }

    suspend fun getRoutines(): JSONObject? = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices/${deviceId()}/routines")) ?: return@withContext null
        try { if (r == "null") null else JSONObject(r) } catch (e: Exception) { null }
    }
    suspend fun addRoutine(body: String) = withContext(Dispatchers.IO) {
        Net.post(fb("devices/${deviceId()}/routines"), body)
    }
    suspend fun deleteRoutine(key: String) = withContext(Dispatchers.IO) {
        Net.req("DELETE", fb("devices/${deviceId()}/routines/$key"), null)
    }
    suspend fun setRoutineEnabled(key: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        Net.req("PUT", fb("devices/${deviceId()}/routines/$key/enabled"), if (enabled) "true" else "false")
    }

    suspend fun getSchedule(): JSONObject? = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices/${deviceId()}/schedule")) ?: return@withContext null
        try { if (r == "null") null else JSONObject(r) } catch (e: Exception) { null }
    }
    suspend fun setSchedule(body: String) = withContext(Dispatchers.IO) {
        Net.req("PUT", fb("devices/${deviceId()}/schedule"), body)
    }
    suspend fun getLunchOnce(): JSONObject? = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices/${deviceId()}/lunch_once")) ?: return@withContext null
        try { if (r == "null") null else JSONObject(r) } catch (e: Exception) { null }
    }
    suspend fun setLunchOnce(body: String) = withContext(Dispatchers.IO) {
        Net.req("PUT", fb("devices/${deviceId()}/lunch_once"), body)  // "null" clears it
    }
    suspend fun getHolidaysOff(): org.json.JSONArray? = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices/${deviceId()}/holidays_off")) ?: return@withContext null
        try { if (r == "null") null else org.json.JSONArray(r) } catch (e: Exception) { null }
    }
    suspend fun setHolidaysOff(body: String) = withContext(Dispatchers.IO) {
        Net.req("PUT", fb("devices/${deviceId()}/holidays_off"), body)
    }
    // Shift end time lives in Firebase too, so it survives a lost/reset phone.
    suspend fun getShiftEnd(): String? = withContext(Dispatchers.IO) {
        val r = Net.get(fb("devices/${deviceId()}/shift_end")) ?: return@withContext null
        val v = r.trim().trim('"')
        if (v.matches(Regex("\\d{2}:\\d{2}"))) v else null
    }
    suspend fun setShiftEnd(hhmm: String) = withContext(Dispatchers.IO) {
        Net.req("PUT", fb("devices/${deviceId()}/shift_end"), "\"$hhmm\"")
    }
    suspend fun setCloseToday(body: String) = withContext(Dispatchers.IO) {
        Net.req("PUT", fb("devices/${deviceId()}/close_today"), body)  // "null" clears
    }
}

// Epoch millis of a "HH:MM" clock time today (local).
fun todayAtMillis(hhmm: String): Long {
    val p = hhmm.split(":")
    val h = p.getOrNull(0)?.toIntOrNull() ?: return 0
    val m = p.getOrNull(1)?.toIntOrNull() ?: 0
    val c = java.util.Calendar.getInstance()
    c.set(java.util.Calendar.HOUR_OF_DAY, h)
    c.set(java.util.Calendar.MINUTE, m)
    c.set(java.util.Calendar.SECOND, 0)
    c.set(java.util.Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

// "HH:MM" (24h) -> "h:MM AM/PM" for display
fun to12(hhmm: String): String {
    val p = hhmm.split(":")
    val h = p.getOrNull(0)?.toIntOrNull() ?: return hhmm
    val m = p.getOrNull(1)?.toIntOrNull() ?: 0
    val ampm = if (h >= 12) "PM" else "AM"
    val h12 = ((h + 11) % 12) + 1
    return "%d:%02d %s".format(h12, m, ampm)
}

fun dateStr(daysAgo: Int): String {
    val c = java.util.Calendar.getInstance()
    c.add(java.util.Calendar.DAY_OF_YEAR, -daysAgo)
    return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(c.time)
}

fun hms(sec: Long): String {
    val h = sec / 3600; val m = (sec % 3600) / 60
    return "${h}h ${m.toString().padStart(2, '0')}m"
}

fun showBiometric(activity: FragmentActivity, subtitle: String, onOk: () -> Unit) {
    val allowed = BiometricManager.Authenticators.BIOMETRIC_WEAK or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL
    if (BiometricManager.from(activity).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
        onOk(); return
    }
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onOk() }
        })
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("WorkspaceHelper").setSubtitle(subtitle)
        .setAllowedAuthenticators(allowed).build()
    prompt.authenticate(info)
}

// Re-plan the 5-minute heads-up notifications in the background.
fun replan(ctx: Context) {
    val app = ctx.applicationContext
    Thread { try { ReminderPlanner.plan(app) } catch (e: Exception) { } }.start()
}

// Background check every ~15 min: PC alerts + keeps reminders planned.
fun ensureWorker(ctx: Context) {
    try {
        val w = PeriodicWorkRequest.Builder(StatusWorker::class.java, 15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "status-check", ExistingPeriodicWorkPolicy.KEEP, w)
    } catch (e: Exception) { }
}

fun notificationsAllowed(ctx: Context): Boolean =
    androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled()

class MainActivity : FragmentActivity() {
    private val notifPermission =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }

    override fun onResume() {
        super.onResume()
        if (Repo.isReady()) replan(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.prefs = getSharedPreferences("wh", Context.MODE_PRIVATE)
        Lang.load()
        Notif.ensureChannel(this)
        if (android.os.Build.VERSION.SDK_INT >= 33 && !notificationsAllowed(this)) {
            try { notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) } catch (e: Exception) { }
        }
        ensureWorker(this)
        setContent {
            var dark by remember { mutableStateOf(Repo.prefs.getString("theme", "dark") != "light") }
            WhTheme(dark) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    AppRoot(dark) { v ->
                        dark = v
                        Repo.prefs.edit().putString("theme", if (v) "dark" else "light").apply()
                    }
                }
            }
        }
    }
}

@Composable
fun AppRoot(dark: Boolean, onTheme: (Boolean) -> Unit) {
    var configured by remember {
        mutableStateOf(Repo.url().isNotEmpty() && Repo.secret().isNotEmpty())
    }
    if (!configured) { SetupScreen { configured = true }; return }

    var tab by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<JSONObject?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    LaunchedEffect(Unit) {
        while (true) { status = Repo.getStatus(); delay(4000) }
    }
    fun toast(m: String) = android.widget.Toast.makeText(ctx, m, android.widget.Toast.LENGTH_SHORT).show()
    val cmd: (String, String) -> Unit = { type, args ->
        scope.launch {
            toast(Lang.t("Sent", "Enviado"))
            val key = Repo.send(type, args)
            if (key != null) {
                repeat(6) {
                    delay(1500)
                    if (Repo.getAck()?.optString("key") == key) { toast(Lang.t("✓ Done", "✓ Listo")); return@launch }
                }
            }
        }
    }
    val cmdAuth: (String, String, String) -> Unit = { type, args, subtitle ->
        val act = ctx as? FragmentActivity
        if (Repo.prefs.getBoolean("fp", true) && act != null) showBiometric(act, subtitle) { cmd(type, args) }
        else cmd(type, args)
    }
    // Fingerprint-gated arbitrary action (used by the lunch buttons).
    val authThen: (String, () -> Unit) -> Unit = { subtitle, onOk ->
        val act = ctx as? FragmentActivity
        if (Repo.prefs.getBoolean("fp", true) && act != null) showBiometric(act, subtitle, onOk)
        else onOk()
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Home, null) }, label = { Text(Lang.t("Home", "Inicio")) })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.BarChart, null) }, label = { Text(Lang.t("Hours", "Horas")) })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.Settings, null) }, label = { Text(Lang.t("Settings", "Ajustes")) })
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                0 -> HomeScreen(status, cmd, cmdAuth, authThen)
                1 -> HoursScreen(status, cmd)
                else -> SettingsScreen(dark, onTheme) { configured = false }
            }
        }
    }
}

// -------- Setup --------
@Composable
fun SetupScreen(onDone: () -> Unit) {
    var url by remember { mutableStateOf(Repo.url()) }
    var secret by remember { mutableStateOf(Repo.secret()) }
    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(40.dp))
        Text("WorkspaceHelper", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(Lang.t("Enter your Firebase connection to link to your PC.",
            "Ingresa tu conexión de Firebase para enlazar tu PC."),
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, fontSize = 13.sp)
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(url, { url = it }, label = { Text(Lang.t("Firebase URL", "URL de Firebase")) },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(secret, { secret = it }, label = { Text(Lang.t("Firebase secret", "Secreto de Firebase")) },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                if (url.isNotBlank() && secret.isNotBlank()) {
                    Repo.prefs.edit().putString("url", url.trim()).putString("secret", secret.trim()).apply()
                    onDone()
                }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) { Text(Lang.t("Connect", "Conectar")) }
    }
}

// -------- Home --------
@Composable
fun HomeScreen(status: JSONObject?, cmd: (String, String) -> Unit, cmdAuth: (String, String, String) -> Unit, authThen: (String, () -> Unit) -> Unit) {
    val ts = status?.optLong("ts") ?: 0L
    val online = status?.optBoolean("online") == true &&
        (System.currentTimeMillis() / 1000.0 - ts < 30)
    val running = status?.optBoolean("desktime_running") == true
    val hours = status?.optJSONObject("hours")
    val total = hours?.optLong("desktimeTime") ?: 0
    val prod = hours?.optDouble("productivity") ?: 0.0
    val activeTask = hours?.optJSONObject("activeProject")?.let {
        it.optString("name", "").ifEmpty { it.optString("title", "") }
    } ?: ""
    val battery = status?.optJSONObject("battery")
    val timerEndsAt = status?.optLong("timer_ends_at", 0L) ?: 0L
    val timerAction = status?.optString("timer_action", "") ?: ""
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF7C6CF6), Color(0xFF4F46E5)))),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.PowerSettingsNew, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(10.dp))
            Text("WorkspaceHelper", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            StatusChip(if (online) Lang.t("PC online", "PC en línea") else Lang.t("PC offline", "PC desconectada"), if (online) Green else Rose)
        }
        Spacer(Modifier.height(12.dp))

        // Current DeskTime task, front and center
        if (running && activeTask.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF241F3D), Color(0xFF1C1B2E))))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(99.dp)).background(Green))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(Lang.t("WORKING ON", "TRABAJANDO EN"), fontSize = 9.5.sp,
                        letterSpacing = 1.2.sp, color = muted, fontWeight = FontWeight.SemiBold)
                    Text(activeTask, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // hero status card (gradient)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(Brush.verticalGradient(listOf(
                    MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surface)))
                .padding(14.dp)
        ) {
            Text("DESKTIME", fontSize = 11.sp, letterSpacing = 1.5.sp, color = muted, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(if (running) Green else muted)
                Spacer(Modifier.width(8.dp))
                Text(if (running) Lang.t("Running", "Activo") else Lang.t("Stopped", "Detenido"), fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(hms(total), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(Lang.t("worked today", "trabajado hoy"), fontSize = 10.sp, color = muted)
                }
            }
            Spacer(Modifier.height(11.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(Lang.t("Productivity", "Productividad"), fontSize = 12.sp, color = muted, modifier = Modifier.weight(1f))
                Text("${prod.toInt()}%", fontSize = 12.sp, color = GreenText, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (prod / 100.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(99.dp)),
                color = Green, trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }

        if (timerEndsAt > System.currentTimeMillis() / 1000) {
            Spacer(Modifier.height(12.dp))
            TimerBanner(timerEndsAt, timerAction)
            if (timerAction == "open") {
                val ctx = LocalContext.current
                OutlinedButton(onClick = {
                    cmd("desktime_start", "{}")
                    AlarmScheduler.cancel(ctx, AlarmScheduler.LUNCH_SOON)
                    AlarmScheduler.cancel(ctx, AlarmScheduler.LUNCH_OPEN)
                }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(Lang.t("Back to work now", "Volver al trabajo ya"))
                }
            }
        }

        if (battery != null) {
            Spacer(Modifier.height(12.dp))
            BatteryCard(battery)
        }

        Spacer(Modifier.height(12.dp))
        Text(Lang.t("CONTROLS", "CONTROLES"), fontSize = 11.sp, letterSpacing = 1.5.sp, color = muted, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))

        ControlCard(
            title = Lang.t("DeskTime process", "Proceso DeskTime"), subtitle = Lang.t("Tap to turn on or off", "Toca para encender o apagar"),
            icon = Icons.Filled.PowerSettingsNew, iconBg = Color(0xFF201C33), iconTint = Violet2,
            running = running,
            onToggle = { wantOn ->
                if (wantOn) cmdAuth("desktime_start", "{}", Lang.t("Confirm opening DeskTime", "Confirma abrir DeskTime"))
                else cmdAuth("desktime_stop", "{}", Lang.t("Confirm closing DeskTime", "Confirma cerrar DeskTime"))
            }
        )
        Spacer(Modifier.height(11.dp))

        ShiftCloseCard()
        Spacer(Modifier.height(11.dp))

        LunchTodayCard(cmd, authThen)
        Spacer(Modifier.height(11.dp))

        ScreenshotButton()
        Spacer(Modifier.height(9.dp))
        Button(
            onClick = { cmd("panic", "{}") },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A1619), contentColor = Rose),
            modifier = Modifier.fillMaxWidth().height(46.dp)
        ) { Text(Lang.t("Panic · stop everything", "Pánico · detener todo"), fontWeight = FontWeight.SemiBold) }

        if (ts > 0) {
            val age = (System.currentTimeMillis() / 1000 - ts).coerceAtLeast(0)
            val ageTxt = if (age < 60) "${age}s" else "${age / 60}m"
            Spacer(Modifier.height(10.dp))
            Text(
                Lang.t("Updated $ageTxt ago", "Actualizado hace $ageTxt"),
                fontSize = 11.sp, color = muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun ControlCard(
    title: String, subtitle: String, icon: ImageVector, iconBg: Color, iconTint: Color,
    running: Boolean, onToggle: (Boolean) -> Unit
) {
    Card(shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(iconBg),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = iconTint, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                if (running) "On" else "Off", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = if (running) Green else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(8.dp))
            Switch(checked = running, onCheckedChange = { onToggle(it) })
        }
    }
}

@Composable
private fun NotifCheckRow(ok: Boolean, label: String, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error, null,
            tint = if (ok) Green else Rose, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        if (!ok) TextButton(onClick = onFix) { Text(Lang.t("Fix", "Arreglar")) }
    }
}

@Composable
fun NotificationsCard() {
    val ctx = LocalContext.current
    val pkg = ctx.packageName
    fun exactOk(): Boolean =
        if (android.os.Build.VERSION.SDK_INT >= 31)
            (ctx.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager).canScheduleExactAlarms()
        else true
    fun batteryOk(): Boolean =
        (ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(pkg)

    var notifOk by remember { mutableStateOf(notificationsAllowed(ctx)) }
    var alarmOk by remember { mutableStateOf(exactOk()) }
    var battOk by remember { mutableStateOf(batteryOk()) }
    var reminders by remember { mutableStateOf(Repo.prefs.getBoolean("reminders_enabled", true)) }
    // Re-check while visible, so it updates after coming back from system settings.
    LaunchedEffect(Unit) {
        while (true) {
            notifOk = notificationsAllowed(ctx); alarmOk = exactOk(); battOk = batteryOk()
            delay(1500)
        }
    }
    fun open(i: android.content.Intent) {
        try { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {
            try {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:$pkg")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) { }
        }
    }
    val allGood = notifOk && alarmOk && battOk

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = if (allGood) CardDefaults.cardColors()
                 else CardDefaults.cardColors(containerColor = Color(0xFF2A1619))
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Notifications, null, modifier = Modifier.size(18.dp),
                    tint = if (allGood) Green else Rose)
                Spacer(Modifier.width(8.dp))
                Text(Lang.t("Notifications", "Notificaciones"), fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(if (allGood) Lang.t("Working", "Funcionando") else Lang.t("Needs attention", "Requiere atención"),
                    fontSize = 11.sp, color = if (allGood) Green else Rose, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))

            NotifCheckRow(notifOk, Lang.t("Notifications allowed", "Notificaciones permitidas")) {
                open(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg))
            }
            NotifCheckRow(alarmOk, Lang.t("On-time alarms allowed", "Alarmas puntuales permitidas")) {
                if (android.os.Build.VERSION.SDK_INT >= 31)
                    open(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        android.net.Uri.parse("package:$pkg")))
            }
            NotifCheckRow(battOk, Lang.t("Not limited by battery saver", "Sin límite del ahorro de batería")) {
                open(android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:$pkg")))
            }

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(Lang.t("5-minute heads-ups", "Avisos 5 minutos antes"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(Lang.t("Before every open, close, lunch and routine",
                        "Antes de cada apertura, cierre, almuerzo y rutina"),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = reminders, onCheckedChange = {
                    reminders = it; Repo.prefs.edit().putBoolean("reminders_enabled", it).apply(); replan(ctx)
                })
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                Notif.battery(ctx, Lang.t("Test notification - WorkspaceHelper alerts are working",
                    "Notificación de prueba - las alertas de WorkspaceHelper funcionan"))
                if (!notificationsAllowed(ctx))
                    android.widget.Toast.makeText(ctx, Lang.t("Notifications are blocked - tap Fix",
                        "Las notificaciones están bloqueadas - toca Arreglar"), android.widget.Toast.LENGTH_LONG).show()
            }, modifier = Modifier.fillMaxWidth()) {
                Text(Lang.t("Send test notification", "Enviar notificación de prueba"))
            }
        }
    }
}

@Composable
fun ShiftEndSettingCard() {
    val scope = rememberCoroutineScope()
    var shiftEnd by remember { mutableStateOf(Repo.prefs.getString("shift_end", "21:00") ?: "21:00") }
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        Repo.getShiftEnd()?.let { shiftEnd = it; Repo.prefs.edit().putString("shift_end", it).apply() }
    }
    if (picking) {
        TimePicker12Dialog(shiftEnd, onDismiss = { picking = false }, onConfirm = { v ->
            shiftEnd = v; Repo.prefs.edit().putString("shift_end", v).apply(); picking = false
            scope.launch { Repo.setShiftEnd(v) }
        })
    }
    Card(shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Lang.t("Shift end time", "Hora de fin de turno"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(Lang.t("Used by \"Close at end of shift\"", "La usa \"Cerrar al fin del turno\""),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = { picking = true }) {
                Icon(Icons.Filled.Schedule, null, Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(to12(shiftEnd))
            }
        }
    }
}

@Composable
fun ShiftCloseCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var shiftEnd by remember { mutableStateOf(Repo.prefs.getString("shift_end", "21:00") ?: "21:00") }
    LaunchedEffect(Unit) {
        Repo.getShiftEnd()?.let { shiftEnd = it; Repo.prefs.edit().putString("shift_end", it).apply() }
    }
    var armed by remember { mutableStateOf(false) }
    val today = dateStr(0)
    val soon = Lang.t("DeskTime closes in 5 minutes (end of shift)", "DeskTime cierra en 5 minutos (fin de turno)")
    val closed = Lang.t("DeskTime closed - end of shift", "DeskTime cerrado - fin de turno")

    Card(shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C2433)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Bedtime, null, tint = Color(0xFF6EA8FE), modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(Lang.t("Close at end of shift", "Cerrar al fin del turno"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (armed) Lang.t("Will close at ${to12(shiftEnd)}", "Cerrará a las ${to12(shiftEnd)}")
                    else Lang.t("Closes DeskTime today at ${to12(shiftEnd)}", "Cierra DeskTime hoy a las ${to12(shiftEnd)}"),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (armed) {
                TextButton(onClick = {
                    scope.launch { Repo.setCloseToday("null"); replan(ctx) }
                    AlarmScheduler.cancel(ctx, AlarmScheduler.SHIFT_SOON)
                    AlarmScheduler.cancel(ctx, AlarmScheduler.SHIFT_CLOSED)
                    armed = false
                }) { Text(Lang.t("Cancel", "Cancelar")) }
            } else {
                Button(onClick = {
                    val ms = todayAtMillis(shiftEnd)
                    if (ms <= System.currentTimeMillis()) {
                        android.widget.Toast.makeText(ctx,
                            Lang.t("Shift end already passed today", "La hora de fin ya pasó hoy"),
                            android.widget.Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    scope.launch { Repo.setCloseToday("""{"date":"$today","time":"$shiftEnd"}"""); replan(ctx) }
                    AlarmScheduler.schedule(ctx, AlarmScheduler.SHIFT_SOON, ms - 5 * 60 * 1000L, soon)
                    AlarmScheduler.schedule(ctx, AlarmScheduler.SHIFT_CLOSED, ms, closed)
                    armed = true
                }) { Text(Lang.t("Schedule", "Programar")) }
            }
        }
    }
}

@Composable
fun TimerBanner(endsAt: Long, action: String) {
    var now by remember { mutableStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(endsAt) {
        while (true) { now = System.currentTimeMillis() / 1000; delay(1000) }
    }
    val remaining = (endsAt - now).coerceAtLeast(0)
    if (remaining <= 0) return
    val txt = if (remaining >= 3600)
        "%d:%02d:%02d".format(remaining / 3600, (remaining % 3600) / 60, remaining % 60)
    else "%d:%02d".format(remaining / 60, remaining % 60)
    val label = if (action == "open")
        Lang.t("DeskTime reopens in", "DeskTime reabre en")
    else Lang.t("DeskTime closes in", "DeskTime se cierra en")
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF201C33))
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Timer, null, tint = Violet2, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(11.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(txt, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Violet2)
        }
    }
}

@Composable
fun LunchTodayCard(cmd: (String, String) -> Unit, authThen: (String, () -> Unit) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var range by remember { mutableStateOf<String?>(null) }  // "2:00 PM–3:00 PM" when set for today
    var picking by remember { mutableStateOf(false) }
    val today = dateStr(0)
    val confirmSubtitle = Lang.t("Confirm lunch", "Confirma el almuerzo")
    val soonMsg = Lang.t("DeskTime reopens in 5 minutes", "DeskTime reabre en 5 minutos")
    val openMsg = Lang.t("DeskTime reopened", "DeskTime reabierto")

    suspend fun reload() {
        range = Repo.getLunchOnce()?.let {
            if (it.optString("date") == today)
                to12(it.optString("close")) + "–" + to12(it.optString("open")) else null
        }
    }
    LaunchedEffect(Unit) { reload() }

    if (picking) {
        TimePicker12Dialog("13:00", onDismiss = { picking = false }, onConfirm = { v ->
            picking = false
            authThen(confirmSubtitle) {
                val h = v.split(":")[0].toInt(); val mm = v.split(":")[1]
                val open = "%02d:%s".format((h + 1) % 24, mm)
                scope.launch { Repo.setLunchOnce("""{"date":"$today","close":"$v","open":"$open"}"""); reload(); replan(ctx) }
                AlarmScheduler.schedule(ctx, AlarmScheduler.LUNCH_OPEN, todayAtMillis(open), openMsg)
            }
        })
    }

    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2A2418)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.LunchDining, null, tint = Amber, modifier = Modifier.size(19.dp)) }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(Lang.t("Lunch today", "Almuerzo hoy"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (range != null) Lang.t("Scheduled $range", "Programado $range")
                        else Lang.t("Close now or at a set time, reopen 1 h later", "Cierra ya o a una hora, reabre 1 h después"),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (range != null) {
                    TextButton(onClick = {
                        scope.launch { Repo.setLunchOnce("null"); reload(); replan(ctx) }
                        AlarmScheduler.cancel(ctx, AlarmScheduler.LUNCH_OPEN)
                    }) { Text(Lang.t("Clear", "Quitar")) }
                }
                OutlinedButton(onClick = { picking = true }) { Text(Lang.t("Set", "Poner")) }
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                authThen(confirmSubtitle) {
                    cmd("desktime_timer", """{"minutes":60,"direction":"close_then_reopen"}""")
                    val now = System.currentTimeMillis()
                    AlarmScheduler.schedule(ctx, AlarmScheduler.LUNCH_SOON, now + 55 * 60 * 1000L, soonMsg)
                    AlarmScheduler.schedule(ctx, AlarmScheduler.LUNCH_OPEN, now + 60 * 60 * 1000L, openMsg)
                }
            }, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Color(0xFF1A1200))) {
                Icon(Icons.Filled.LunchDining, null, Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(Lang.t("Take lunch now (1 h)", "Almorzar ahora (1 h)"), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun BatteryCard(b: JSONObject) {
    val pct = b.optInt("percent", -1)
    val charging = b.optBoolean("charging", false)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val color = when {
        pct in 0..19 -> Rose
        charging -> Green
        else -> MaterialTheme.colorScheme.onSurface
    }
    Card(shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (charging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                null, tint = color, modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(Lang.t("PC battery", "Batería de la PC"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (charging) Lang.t("Charging", "Cargando") else Lang.t("Not charging", "Sin cargar"),
                    fontSize = 11.sp, color = muted
                )
            }
            if (pct >= 0) Text("$pct%", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

@Composable
fun ScreenshotButton() {
    var loading by remember { mutableStateOf(false) }
    var b64 by remember { mutableStateOf<String?>(null) }
    var show by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    OutlinedButton(
        onClick = {
            loading = true
            scope.launch {
                // Remember the current screenshot's timestamp, then wait for a
                // NEWER one so we never show the previous capture.
                val oldTs = Repo.getScreenshot()?.optLong("ts", 0L) ?: 0L
                Repo.send("screenshot")
                var tries = 0
                while (tries < 12) {
                    delay(1500); tries++
                    val s = Repo.getScreenshot()
                    val newTs = s?.optLong("ts", 0L) ?: 0L
                    val jpg = s?.optString("jpg_b64", "") ?: ""
                    if (newTs != 0L && newTs != oldTs && jpg.isNotEmpty()) {
                        b64 = jpg; show = true; break
                    }
                }
                loading = false
            }
        },
        modifier = Modifier.fillMaxWidth().height(46.dp)
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Text(Lang.t("Capture screen", "Capturar pantalla"))
    }
    if (show && b64 != null) ScreenshotViewer(b64!!) { show = false }
}

private fun shotFileName(): String =
    "WorkspaceHelper_" + java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", java.util.Locale.US)
        .format(java.util.Date()) + ".jpg"

// Share the screenshot (original JPEG bytes) to any app via the Android share sheet.
fun shareScreenshot(ctx: Context, bytes: ByteArray) {
    try {
        val dir = java.io.File(ctx.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }            // keep the cache small
        val f = java.io.File(dir, shotFileName())
        f.writeBytes(bytes)
        val uri = androidx.core.content.FileProvider.getUriForFile(
            ctx, BuildConfig.APPLICATION_ID + ".fileprovider", f)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri("screenshot", uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(android.content.Intent.createChooser(send, Lang.t("Share screenshot", "Compartir captura"))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        android.widget.Toast.makeText(ctx, Lang.t("Could not share", "No se pudo compartir"),
            android.widget.Toast.LENGTH_SHORT).show()
    }
}

// Save the screenshot to the phone's Gallery (Pictures/WorkspaceHelper).
fun saveScreenshot(ctx: Context, bytes: ByteArray): Boolean {
    val name = shotFileName()
    return try {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_PICTURES + "/WorkspaceHelper")
                put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return false
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
            values.clear()
            values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            // Older Android: app's own Pictures folder (no storage permission needed).
            val dir = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES) ?: return false
            val f = java.io.File(dir, name); f.writeBytes(bytes)
            android.media.MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf("image/jpeg"), null)
        }
        true
    } catch (e: Exception) { false }
}

@Composable
fun ScreenshotViewer(b64: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val bytes = remember(b64) { try { Base64.decode(b64, Base64.DEFAULT) } catch (e: Exception) { null } }
    val bmp = remember(bytes) {
        try { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } } catch (e: Exception) { null }
    }
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().background(Color.Black, RoundedCornerShape(16.dp)).padding(8.dp)) {
            if (bmp != null) {
                var scale by remember { mutableStateOf(1f) }
                var ox by remember { mutableStateOf(0f) }
                var oy by remember { mutableStateOf(0f) }
                Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(10.dp))) {
                    Image(
                        bitmap = bmp.asImageBitmap(), contentDescription = "screenshot",
                        modifier = Modifier.fillMaxSize()
                            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = ox, translationY = oy)
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 5f)
                                    ox += pan.x; oy += pan.y
                                }
                            }
                    )
                }
            } else {
                Text(Lang.t("Could not load image", "No se pudo cargar la imagen"), color = Color.White, modifier = Modifier.padding(24.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(
                    onClick = { bytes?.let { shareScreenshot(ctx, it) } },
                    enabled = bmp != null, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Filled.Share, null, Modifier.size(16.dp)); Spacer(Modifier.width(5.dp))
                    Text(Lang.t("Share", "Compartir"), maxLines = 1)
                }
                FilledTonalButton(
                    onClick = {
                        val ok = bytes != null && saveScreenshot(ctx, bytes)
                        android.widget.Toast.makeText(ctx,
                            if (ok) Lang.t("Saved to Gallery (Pictures/WorkspaceHelper)", "Guardada en la Galería (Pictures/WorkspaceHelper)")
                            else Lang.t("Could not save", "No se pudo guardar"),
                            android.widget.Toast.LENGTH_SHORT).show()
                    },
                    enabled = bmp != null, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Filled.Download, null, Modifier.size(16.dp)); Spacer(Modifier.width(5.dp))
                    Text(Lang.t("Save", "Guardar"), maxLines = 1)
                }
                FilledTonalButton(onClick = onClose, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(Lang.t("Close", "Cerrar"), maxLines = 1)
                }
            }
        }
    }
}

// -------- Hours --------
@Composable
fun HoursScreen(status: JSONObject?, cmd: (String, String) -> Unit) {
    val today = remember { dateStr(0) }
    var selDate by remember { mutableStateOf(today) }
    var histHours by remember { mutableStateOf<JSONObject?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val h = if (selDate == today) status?.optJSONObject("hours") else histHours
    val dates = remember { (0..6).map { dateStr(it) } }
    fun label(d: String) = when (d) { today -> Lang.t("Today", "Hoy"); dateStr(1) -> Lang.t("Yesterday", "Ayer"); else -> d }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(Lang.t("DeskTime hours", "Horas de DeskTime"), fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box {
                FilledTonalButton(onClick = { expanded = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(label(selDate), fontSize = 13.sp); Icon(Icons.Filled.ArrowDropDown, null)
                }
                DropdownMenu(expanded, { expanded = false }) {
                    dates.forEach { d ->
                        DropdownMenuItem(text = { Text(label(d)) }, onClick = {
                            expanded = false; selDate = d
                            if (d == today) histHours = null
                            else {
                                histHours = null
                                cmd("fetch_history", """{"date":"$d"}""")
                                scope.launch {
                                    repeat(8) { delay(1500); val x = Repo.getHistory(d); if (x != null) { histHours = x; return@launch } }
                                }
                            }
                        })
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.verticalGradient(listOf(
                    MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.surface)))
                .padding(18.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(Modifier.weight(1f)) {
                Text(Lang.t("TIME WORKED", "TIEMPO TRABAJADO"), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(hms(h?.optLong("desktimeTime") ?: 0), fontSize = 36.sp, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Lang.t("Effectiveness", "Efectividad"), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${(h?.optDouble("efficiency") ?: 0.0).toInt()}%", fontSize = 20.sp, color = GreenText, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(14.dp))
        SectionList(Lang.t("Projects", "Proyectos"), h?.optJSONArray("projects"), project = true, date = selDate)
        Spacer(Modifier.height(14.dp))
        SectionList(Lang.t("Top apps", "Apps principales"), h?.optJSONArray("apps"), project = false, date = selDate)
    }
}

@Composable
fun SectionList(title: String, arr: org.json.JSONArray?, project: Boolean, date: String) {
    val ctx = LocalContext.current
    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            if (arr == null || arr.length() == 0) {
                Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            } else {
                for (i in 0 until minOf(arr.length(), 8)) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = if (project) (o.optString("task_title").ifEmpty { o.optString("project_title") }) else o.optString("name")
                    val dur = o.optLong("duration")
                    val col = when (o.optString("productivity")) { "productive" -> Green; "unproductive" -> Rose; else -> MaterialTheme.colorScheme.onSurfaceVariant }
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(if (project) MaterialTheme.colorScheme.primary else col)
                        Spacer(Modifier.width(10.dp))
                        Text(name, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(hms(dur), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (project) {
                            IconButton(onClick = {
                                val text = "$name - ${hms(dur)} - $date"
                                val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                                send.type = "text/plain"; send.putExtra(android.content.Intent.EXTRA_TEXT, text)
                                ctx.startActivity(android.content.Intent.createChooser(send, Lang.t("Share", "Compartir")))
                            }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.Share, Lang.t("Share", "Compartir"), modifier = Modifier.size(17.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

// -------- Settings --------
@Composable
fun SettingsScreen(dark: Boolean, onTheme: (Boolean) -> Unit, onEditConnection: () -> Unit) {
    var devices by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var expanded by remember { mutableStateOf(false) }
    var deviceId by remember { mutableStateOf(Repo.deviceId()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        val d = Repo.listDevices(); devices = d
        if (deviceId.isEmpty() && d.isNotEmpty()) { deviceId = d[0].first; Repo.prefs.edit().putString("deviceId", deviceId).apply() }
    }
    val deviceName = devices.firstOrNull { it.first == deviceId }?.second ?: deviceId.ifEmpty { "—" }
    val ctx = LocalContext.current
    var fp by remember { mutableStateOf(Repo.prefs.getBoolean("fp", true)) }
    var notif by remember { mutableStateOf(Repo.prefs.getBoolean("notif_enabled", false)) }
    var dstAlerts by remember { mutableStateOf(Repo.prefs.getBoolean("dst_alerts", false)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text(Lang.t("Settings", "Ajustes"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))

        NotificationsCard()
        Spacer(Modifier.height(12.dp))

        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(Lang.t("Language", "Idioma"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row {
                    SegButton("English", Lang.code == "en", Modifier.weight(1f)) { Lang.set("en") }
                    Spacer(Modifier.width(8.dp))
                    SegButton("Español", Lang.code == "es", Modifier.weight(1f)) { Lang.set("es") }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(Lang.t("Appearance", "Apariencia"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row {
                    SegButton(Lang.t("Dark", "Oscuro"), dark, Modifier.weight(1f)) { onTheme(true) }
                    Spacer(Modifier.width(8.dp))
                    SegButton(Lang.t("Light", "Claro"), !dark, Modifier.weight(1f)) { onTheme(false) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(Lang.t("Device", "Dispositivo"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(deviceName, modifier = Modifier.weight(1f)); Icon(Icons.Filled.ArrowDropDown, null)
                    }
                    DropdownMenu(expanded, { expanded = false }) {
                        devices.forEach { (id, name) ->
                            DropdownMenuItem(text = { Text(name) }, onClick = {
                                deviceId = id; Repo.prefs.edit().putString("deviceId", id).apply(); expanded = false
                            })
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        ToggleCard(Lang.t("Fingerprint for DeskTime", "Huella para DeskTime"), Lang.t("Confirm before start/stop", "Confirmar antes de iniciar/detener"), fp) {
            fp = it; Repo.prefs.edit().putBoolean("fp", it).apply()
        }
        Spacer(Modifier.height(12.dp))
        ToggleCard(Lang.t("PC alerts", "Alertas de la PC"), Lang.t("Offline, battery and charging alerts", "Desconexión, batería y carga"), notif) {
            notif = it; Repo.prefs.edit().putBoolean("notif_enabled", it).apply()
            try {
                if (it && android.os.Build.VERSION.SDK_INT >= 33 && !notificationsAllowed(ctx))
                    permLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                ensureWorker(ctx)
            } catch (e: Exception) { /* never crash the toggle */ }
        }
        Spacer(Modifier.height(12.dp))
        ToggleCard(Lang.t("US daylight-saving alerts", "Alerta de cambio de hora (EE.UU.)"),
            Lang.t("Remind me when US clocks change", "Avísame cuando EE.UU. cambie la hora"), dstAlerts) {
            dstAlerts = it; Repo.prefs.edit().putBoolean("dst_alerts", it).apply()
        }
        Spacer(Modifier.height(12.dp))

        ShiftEndSettingCard()
        Spacer(Modifier.height(12.dp))

        WorkScheduleCard()
        Spacer(Modifier.height(12.dp))

        HolidaysCard()
        Spacer(Modifier.height(12.dp))

        RoutinesCard()
        Spacer(Modifier.height(12.dp))

        UpdateCard()
    }
}

@Composable
fun SegButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick, modifier = modifier.height(44.dp)) { Text(text) }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier.height(44.dp)) { Text(text) }
    }
}

// Simple, clear AM/PM time picker (no clock dial). Takes/returns "HH:MM" (24h).
@Composable
fun TimePicker12Dialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val p = initial.split(":")
    val h24 = p.getOrNull(0)?.toIntOrNull() ?: 9
    val m0 = p.getOrNull(1)?.toIntOrNull() ?: 0
    var isPm by remember { mutableStateOf(h24 >= 12) }
    var hour12 by remember { mutableStateOf(((h24 + 11) % 12) + 1) }
    var minute by remember { mutableStateOf(m0) }
    fun to24(): String { var h = hour12 % 12; if (isPm) h += 12; return "%02d:%02d".format(h, minute) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(to24()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Lang.t("Cancel", "Cancelar")) } },
        title = { Text(Lang.t("Pick a time", "Elige la hora")) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%d:%02d %s".format(hour12, minute, if (isPm) "PM" else "AM"),
                    fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Violet2)
                Spacer(Modifier.height(16.dp))
                StepRow(Lang.t("Hour", "Hora"), "%d".format(hour12),
                    onMinus = { hour12 = if (hour12 == 1) 12 else hour12 - 1 },
                    onPlus = { hour12 = if (hour12 == 12) 1 else hour12 + 1 },
                    range = 1..12, onTyped = { hour12 = it })
                Spacer(Modifier.height(10.dp))
                StepRow(Lang.t("Minute", "Minuto"), "%02d".format(minute),
                    onMinus = { minute = (minute + 59) % 60 },
                    onPlus = { minute = (minute + 1) % 60 },
                    range = 0..59, onTyped = { minute = it })
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    listOf(0, 15, 30, 45).forEachIndexed { i, m ->
                        FilterChip(selected = minute == m, onClick = { minute = m },
                            label = { Text(":%02d".format(m)) },
                            modifier = Modifier.weight(1f).padding(end = if (i < 3) 6.dp else 0.dp))
                    }
                }
                Text(Lang.t("Hold +/– to go fast · tap a number to type it",
                    "Mantén +/– para ir rápido · toca el número para escribirlo"),
                    fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    SegButton("AM", !isPm, Modifier.weight(1f)) { isPm = false }
                    Spacer(Modifier.width(8.dp))
                    SegButton("PM", isPm, Modifier.weight(1f)) { isPm = true }
                }
            }
        }
    )
}

@Composable
private fun StepRow(
    label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit,
    range: IntRange, onTyped: (Int) -> Unit
) {
    var typing by remember { mutableStateOf(false) }
    if (typing) {
        var text by remember { mutableStateOf("") }
        val num = text.toIntOrNull()
        val valid = num != null && num in range
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text(label) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() }.take(2) },
                    singleLine = true,
                    placeholder = { Text("${range.first}–${range.last}") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = text.isNotEmpty() && !valid
                )
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = { onTyped(num!!); typing = false }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { typing = false }) { Text(Lang.t("Cancel", "Cancelar")) } }
        )
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f))
        RepeatIconButton(Icons.Filled.Remove, "-", onMinus)
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Violet2,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(60.dp).clip(RoundedCornerShape(8.dp))
                .clickable { typing = true }.padding(vertical = 4.dp))
        RepeatIconButton(Icons.Filled.Add, "+", onPlus)
    }
}

// A +/- button that steps once on tap and keeps stepping quickly while held.
@Composable
private fun RepeatIconButton(icon: ImageVector, desc: String, onStep: () -> Unit) {
    val scope = rememberCoroutineScope()
    val step by rememberUpdatedState(onStep)
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(99.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        step()
                        delay(400)
                        while (true) { step(); delay(70) }
                    }
                    tryAwaitRelease()
                    job.cancel()
                })
            },
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
}

@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf("idle") } // idle | checking | available | uptodate | downloading | error
    var latestName by remember { mutableStateOf("") }
    fun toast(m: String) = android.widget.Toast.makeText(ctx, m, android.widget.Toast.LENGTH_LONG).show()

    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Lang.t("Updates", "Actualizaciones"), fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("v" + BuildConfig.VERSION_NAME, fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            when (state) {
                "available" -> {
                    Text(Lang.t("New version available: ", "Nueva versión disponible: ") + latestName,
                        fontSize = 12.sp, color = GreenText)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        if (android.os.Build.VERSION.SDK_INT >= 26 &&
                            !ctx.packageManager.canRequestPackageInstalls()) {
                            toast(Lang.t("Allow installing apps for WorkspaceHelper, then tap Install again",
                                "Permite instalar apps a WorkspaceHelper y toca Instalar de nuevo"))
                            try {
                                ctx.startActivity(android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    android.net.Uri.parse("package:" + ctx.packageName))
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (e: Exception) {}
                            return@Button
                        }
                        state = "downloading"
                        scope.launch {
                            val f = Updater.download(ctx)
                            if (f != null) { Updater.install(ctx, f); state = "available" }
                            else { state = "error"; toast(Lang.t("Download failed", "Falló la descarga")) }
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(Lang.t("Download & install", "Descargar e instalar"))
                    }
                }
                "downloading" -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(Lang.t("Downloading…", "Descargando…"), fontSize = 12.sp)
                    }
                }
                else -> {
                    if (state == "uptodate") {
                        Text(Lang.t("You're on the latest version.", "Tienes la última versión."),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (state == "error") {
                        Text(Lang.t("Couldn't check. Check your connection and try again.",
                            "No se pudo verificar. Revisa tu conexión e intenta de nuevo."),
                            fontSize = 12.sp, color = Rose)
                        Spacer(Modifier.height(8.dp))
                    }
                    OutlinedButton(onClick = {
                        state = "checking"
                        scope.launch {
                            val l = Updater.latest()
                            state = when {
                                l == null -> "error"
                                l.first > BuildConfig.VERSION_CODE -> { latestName = l.second; "available" }
                                else -> "uptodate"
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        if (state == "checking") CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text(Lang.t("Check for updates", "Buscar actualizaciones"))
                    }
                }
            }
        }
    }
}

// Compute US federal holidays for a year as (date "yyyy-MM-dd", name).
fun usHolidays(year: Int): List<Pair<String, String>> {
    val cal = java.util.Calendar.getInstance()
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    fun fixed(month: Int, day: Int): String {
        cal.clear(); cal.set(year, month, day); return fmt.format(cal.time)
    }
    fun nth(month: Int, dow: Int, n: Int): String {
        cal.clear(); cal.set(year, month, 1)
        while (cal.get(java.util.Calendar.DAY_OF_WEEK) != dow) cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
        cal.add(java.util.Calendar.DAY_OF_MONTH, (n - 1) * 7)
        return fmt.format(cal.time)
    }
    fun last(month: Int, dow: Int): String {
        cal.clear(); cal.set(year, month + 1, 1); cal.add(java.util.Calendar.DAY_OF_MONTH, -1)
        while (cal.get(java.util.Calendar.DAY_OF_WEEK) != dow) cal.add(java.util.Calendar.DAY_OF_MONTH, -1)
        return fmt.format(cal.time)
    }
    val MON = java.util.Calendar.MONDAY; val THU = java.util.Calendar.THURSDAY
    return listOf(
        fixed(0, 1) to "New Year's Day",
        nth(0, MON, 3) to "MLK Day",
        nth(1, MON, 3) to "Presidents' Day",
        last(4, MON) to "Memorial Day",
        fixed(5, 19) to "Juneteenth",
        fixed(6, 4) to "Independence Day",
        nth(8, MON, 1) to "Labor Day",
        nth(9, MON, 2) to "Columbus Day",
        fixed(10, 11) to "Veterans Day",
        nth(10, THU, 4) to "Thanksgiving",
        fixed(11, 25) to "Christmas"
    )
}

@Composable
fun HolidaysCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var off by remember { mutableStateOf(setOf<String>()) }
    val today = dateStr(0)
    val year = today.substring(0, 4).toInt()
    // this year's remaining holidays + next year's
    val list = (usHolidays(year) + usHolidays(year + 1)).filter { it.first >= today }.take(13)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(Unit) {
        Repo.getHolidaysOff()?.let { arr ->
            val s = mutableSetOf<String>()
            for (i in 0 until arr.length()) s.add(arr.optString(i))
            off = s
        }
    }
    fun persist(newSet: Set<String>) {
        off = newSet
        val body = "[" + newSet.sorted().joinToString(",") { "\"$it\"" } + "]"
        scope.launch { Repo.setHolidaysOff(body); replan(ctx) }
    }

    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.EventAvailable, null, modifier = Modifier.size(18.dp), tint = Green)
                Spacer(Modifier.width(8.dp))
                Text(Lang.t("Days off (US holidays)", "Días libres (feriados EE.UU.)"),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(Lang.t("Check a day you're taking off — DeskTime won't open and you'll get a reminder.",
                "Marca un día que tomarás libre — DeskTime no abrirá y te recordaré."),
                fontSize = 11.sp, color = muted, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            list.forEach { (date, name) ->
                val checked = off.contains(date)
                Row(
                    Modifier.fillMaxWidth().clickable {
                        persist(if (checked) off - date else off + date)
                    }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = checked, onCheckedChange = { persist(if (checked) off - date else off + date) })
                    Spacer(Modifier.width(4.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, fontSize = 13.sp,
                            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal)
                        Text(date, fontSize = 10.5.sp, color = muted)
                    }
                }
            }
        }
    }
}

@Composable
fun WorkScheduleCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(false) }
    var openT by remember { mutableStateOf("09:00") }
    var closeT by remember { mutableStateOf("17:00") }
    var days by remember { mutableStateOf(setOf(0, 1, 2, 3, 4)) }
    var lunchEnabled by remember { mutableStateOf(false) }
    var lunchStart by remember { mutableStateOf("12:00") }
    var lunchEnd by remember { mutableStateOf("13:00") }
    var justSaved by remember { mutableStateOf(false) }
    val dayLetters = listOf("M", "T", "W", "T", "F", "S", "S")
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(Unit) {
        Repo.getSchedule()?.let { s ->
            enabled = s.optBoolean("enabled", false)
            openT = s.optString("open", "09:00")
            closeT = s.optString("close", "17:00")
            lunchEnabled = s.optBoolean("lunch_enabled", false)
            lunchStart = s.optString("lunch_start", "12:00")
            lunchEnd = s.optString("lunch_end", "13:00")
            s.optJSONArray("days")?.let { arr ->
                val set = mutableSetOf<Int>()
                for (i in 0 until arr.length()) set.add(arr.optInt(i))
                days = set
            }
        }
        loaded = true
    }

    var pickField by remember { mutableStateOf("") }
    if (pickField.isNotEmpty()) {
        val cur = when (pickField) { "open" -> openT; "close" -> closeT; "ls" -> lunchStart; else -> lunchEnd }
        TimePicker12Dialog(cur, onDismiss = { pickField = "" }, onConfirm = { v ->
            when (pickField) { "open" -> openT = v; "close" -> closeT = v; "ls" -> lunchStart = v; "le" -> lunchEnd = v }
            justSaved = false; pickField = ""
        })
    }

    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Schedule, null, modifier = Modifier.size(18.dp), tint = Violet2)
                Spacer(Modifier.width(8.dp))
                Text(Lang.t("Work schedule", "Horario de trabajo"), fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = { enabled = it; justSaved = false })
            }
            Text(Lang.t("Opens and closes DeskTime automatically on the days you pick.",
                "Abre y cierra DeskTime automáticamente los días que elijas."),
                fontSize = 11.sp, color = muted, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                Text(Lang.t("Open at", "Abrir a las"), fontSize = 13.sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { pickField = "open" }) {
                    Icon(Icons.Filled.Schedule, null, Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(to12(openT))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Lang.t("Close at", "Cerrar a las"), fontSize = 13.sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { pickField = "close" }) {
                    Icon(Icons.Filled.Schedule, null, Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(to12(closeT))
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LunchDining, null, modifier = Modifier.size(16.dp), tint = Amber)
                Spacer(Modifier.width(6.dp))
                Text(Lang.t("Lunch break", "Pausa de almuerzo"), fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(checked = lunchEnabled, onCheckedChange = { lunchEnabled = it; justSaved = false })
            }
            if (lunchEnabled) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Text(Lang.t("From", "Desde"), fontSize = 12.sp, color = muted, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { pickField = "ls" }) { Text(to12(lunchStart)) }
                    Spacer(Modifier.width(8.dp))
                    Text(Lang.t("to", "a"), fontSize = 12.sp, color = muted)
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { pickField = "le" }) { Text(to12(lunchEnd)) }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(Lang.t("Days", "Días"), fontSize = 11.sp, color = muted, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row {
                dayLetters.forEachIndexed { i, d ->
                    FilterChip(selected = days.contains(i),
                        onClick = { days = if (days.contains(i)) days - i else days + i; justSaved = false },
                        label = { Text(d, fontSize = 11.sp) },
                        modifier = Modifier.weight(1f).padding(end = if (i < 6) 3.dp else 0.dp))
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                val body = """{"enabled":$enabled,"open":"$openT","close":"$closeT","lunch_enabled":$lunchEnabled,"lunch_start":"$lunchStart","lunch_end":"$lunchEnd","days":[${days.sorted().joinToString(",")}]}"""
                scope.launch { Repo.setSchedule(body); justSaved = true; replan(ctx) }
            }, modifier = Modifier.fillMaxWidth()) {
                Text(if (justSaved) Lang.t("Saved ✓", "Guardado ✓") else Lang.t("Save schedule", "Guardar horario"))
            }
        }
    }
}

@Composable
fun RoutinesCard() {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var routines by remember { mutableStateOf<JSONObject?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf("18:30") }
    var action by remember { mutableStateOf("desktime_close") }
    var days by remember { mutableStateOf(setOf<Int>()) }
    var actionExpanded by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    if (pickingTime) {
        TimePicker12Dialog(time, onDismiss = { pickingTime = false }, onConfirm = { v -> time = v; pickingTime = false })
    }
    val actions = listOf(
        "desktime_open" to Lang.t("Open DeskTime", "Abrir DeskTime"),
        "desktime_close" to Lang.t("Close DeskTime", "Cerrar DeskTime"),
        "shutdown" to Lang.t("Shut down PC", "Apagar PC"))
    val dayLetters = listOf("M", "T", "W", "T", "F", "S", "S")
    fun actionLabel(a: String) = actions.firstOrNull { it.first == a }?.second ?: a
    fun reload() { scope.launch { routines = Repo.getRoutines(); replan(ctx) } }
    LaunchedEffect(Unit) { reload() }

    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Lang.t("Scheduled routines", "Rutinas programadas"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = { showAdd = !showAdd }) {
                    Icon(if (showAdd) Icons.Filled.Close else Icons.Filled.Add,
                        contentDescription = Lang.t("Add routine", "Agregar rutina"))
                }
            }
            val r = routines
            if (r == null || r.length() == 0) {
                Text(Lang.t("No routines yet. The PC runs these automatically.",
                    "Sin rutinas aún. La PC las ejecuta automáticamente."),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                r.keys().asSequence().toList().forEach { k ->
                    val o = r.optJSONObject(k) ?: return@forEach
                    val enabled = o.optBoolean("enabled", true)
                    val daysArr = o.optJSONArray("days")
                    val daysTxt = if (daysArr != null && daysArr.length() > 0)
                        " · " + (0 until daysArr.length()).joinToString("") {
                            dayLetters.getOrElse(daysArr.optInt(it)) { "?" } } else " · " + Lang.t("daily", "diario")
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(to12(o.optString("time")) + "  " + actionLabel(o.optString("type")) + daysTxt,
                            fontSize = 12.5.sp, modifier = Modifier.weight(1f),
                            color = if (enabled) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant)
                        Switch(checked = enabled,
                            onCheckedChange = { v -> scope.launch { Repo.setRoutineEnabled(k, v); reload() } },
                            modifier = Modifier.scale(0.8f))
                        IconButton(onClick = { scope.launch { Repo.deleteRoutine(k); reload() } },
                            modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Filled.Delete, Lang.t("Delete", "Eliminar"),
                                modifier = Modifier.size(18.dp), tint = Rose)
                        }
                    }
                }
            }
            if (showAdd) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pickingTime = true }) {
                        Icon(Icons.Filled.Schedule, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp)); Text(to12(time))
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        OutlinedButton(onClick = { actionExpanded = true },
                            modifier = Modifier.fillMaxWidth()) {
                            Text(actionLabel(action), fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                            Icon(Icons.Filled.ArrowDropDown, null)
                        }
                        DropdownMenu(actionExpanded, { actionExpanded = false }) {
                            actions.forEach { (v, lbl) ->
                                DropdownMenuItem(text = { Text(lbl) },
                                    onClick = { action = v; actionExpanded = false })
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    dayLetters.forEachIndexed { i, d ->
                        FilterChip(selected = days.contains(i),
                            onClick = { days = if (days.contains(i)) days - i else days + i },
                            label = { Text(d, fontSize = 11.sp) },
                            modifier = Modifier.weight(1f).padding(end = if (i < 6) 3.dp else 0.dp))
                    }
                }
                Text(if (days.isEmpty()) Lang.t("No days selected = every day", "Sin días = todos los días")
                    else Lang.t("Repeats on selected days", "Se repite los días elegidos"),
                    fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    val daysJson = if (days.isNotEmpty())
                        ""","days":[${days.sorted().joinToString(",")}]""" else ""
                    val body = """{"type":"$action","time":"$time","enabled":true$daysJson}"""
                    scope.launch { Repo.addRoutine(body); days = emptySet(); showAdd = false; reload() }
                }, modifier = Modifier.fillMaxWidth()) { Text(Lang.t("Add routine", "Agregar rutina")) }
            }
        }
    }
}

@Composable
fun ToggleCard(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Card(shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

// -------- small bits --------
@Composable
fun Dot(color: Color) {
    Box(Modifier.size(9.dp).clip(CircleShape).background(color))
}

@Composable
fun StatusChip(text: String, color: Color) {
    Row(
        Modifier.clip(RoundedCornerShape(99.dp)).background(color.copy(alpha = 0.14f))
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Dot(color); Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, color = color, fontWeight = FontWeight.SemiBold)
    }
}
