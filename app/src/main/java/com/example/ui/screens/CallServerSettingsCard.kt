package com.example.ui.screens

import com.example.call.TurnTester
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Row
import android.net.Uri
import android.content.Intent
import android.content.Context
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.call.CallIceConfig
import com.example.call.TurnServer
import com.example.data.repository.CallConfigRepository
import com.example.ui.theme.LocalChatboxColors
import kotlinx.coroutines.launch

/**
 * Admin: the TURN relay every phone uses for calls. Without one, calls connect over
 * Wi-Fi / friendly networks but often fail between two phones on mobile data.
 */
@Composable
fun CallServerSettingsCard(currentUserId: String) {
    val colors = LocalChatboxColors.current
    val context = LocalContext.current
    val repo = remember { CallConfigRepository(context) }
    val scope = rememberCoroutineScope()
    val saved by remember { repo.observe() }.collectAsState(initial = CallIceConfig.turn)

    var paste by remember { mutableStateOf("") }
    var urls by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var apiUrl by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var showManual by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    LaunchedEffect(saved) {
        val s: TurnServer? = saved
        if (!loaded && s != null) {
            urls = s.urls.joinToString("\n")
            user = s.username
            pass = s.password
            apiUrl = s.apiUrl
            loaded = true
        }
    }

    fun applyPaste(text: String) {
        paste = text.take(6000)
        val found = CallIceConfig.parsePasted(text)
        if (found == null) {
            if (text.isNotBlank()) feedback = "এখানে কোনো turn: URL বা API লিংক পাইনি — metered.ca থেকে পুরো কোডটা কপি করুন" to false
            return
        }
        if (found.urls.isNotEmpty()) urls = found.urls.joinToString("\n")
        if (found.username.isNotBlank()) user = found.username
        if (found.password.isNotBlank()) pass = found.password
        if (found.apiUrl.isNotBlank()) apiUrl = found.apiUrl
        feedback = buildString {
            append("পাওয়া গেছে: ")
            if (found.urls.isNotEmpty()) append("${found.urls.size}টি URL")
            if (found.apiUrl.isNotBlank()) append(if (found.urls.isNotEmpty()) " + API লিংক" else "API লিংক")
            if (found.username.isNotBlank()) append(" · username ✓")
            if (found.password.isNotBlank()) append(" · password ✓")
            append(" — এবার “টেস্ট ও সেভ” চাপুন")
        } to true
    }

    fun current() = TurnServer(CallIceConfig.parseUrls(urls), user.trim(), pass.trim(), apiUrl.trim())

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier.testTag("admin_call_server_card")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("📞 কল সার্ভার (TURN)", style = MaterialTheme.typography.titleMedium, color = colors.ink)
            val s = saved
            Text(
                if (s != null) "✅ চালু — সব ইউজারের কল এটা দিয়ে কানেক্ট হবে (Wi-Fi ও মোবাইল ডাটা দুটোতেই)।"
                else "⚠️ কল সার্ভার সেট করা নেই। Wi-Fi-তে কল চলবে, কিন্তু দুজনই মোবাইল ডাটায় থাকলে কল কানেক্ট নাও হতে পারে। নিচের ৩টা ধাপে ২ মিনিটে ফ্রি-তে চালু করুন 👇",
                fontSize = 13.sp,
                color = if (s != null) Color(0xFF2E7D32) else Color(0xFFE65100)
            )
            if (s == null || showManual) {
                Text(
                    "১. নিচের বাটনে চাপ দিয়ে metered.ca-তে ফ্রি অ্যাকাউন্ট খুলুন (Google দিয়েও খোলা যায়)।\n" +
                        "২. Dashboard → “TURN Server” → “Show ICE Servers Array” / credential-এর কোডটা পুরোটা কপি করুন।\n" +
                        "৩. “📋 পেস্ট” চাপুন, তারপর “টেস্ট ও সেভ”। Username/Password অ্যাপ নিজেই বের করে নেবে।",
                    fontSize = 12.sp,
                    color = colors.inkMuted,
                    lineHeight = 18.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://dashboard.metered.ca/signup?tool=turnserver"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        modifier = Modifier.weight(1.4f).testTag("admin_turn_signup")
                    ) { Text("🌐 ফ্রি অ্যাকাউন্ট খুলুন", fontSize = 12.sp, maxLines = 1) }
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (clip.isBlank()) feedback = "ক্লিপবোর্ড খালি — আগে কোডটা কপি করুন" to false else applyPaste(clip)
                        },
                        modifier = Modifier.weight(1f).testTag("admin_turn_paste")
                    ) { Text("📋 পেস্ট", fontSize = 12.sp, maxLines = 1) }
                }
                OutlinedTextField(
                    value = paste,
                    onValueChange = { applyPaste(it) },
                    label = { Text("এখানে metered.ca-র কোড / API লিংক পেস্ট করুন") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("admin_turn_paste_box")
                )
            }
            TextButton(onClick = { showManual = !showManual }) {
                Text(if (showManual) "▲ বিস্তারিত লুকান" else "▼ নিজে হাতে URL / Username / Password দিন", fontSize = 12.sp)
            }
            if (showManual) {
                OutlinedTextField(
                    value = urls,
                    onValueChange = { urls = it.take(1200) },
                    label = { Text("TURN URL (প্রতি লাইনে একটা)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("admin_turn_urls")
                )
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it.take(200) },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_turn_user")
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it.take(200) },
                    label = { Text("Password / Credential") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().testTag("admin_turn_pass")
                )
                OutlinedTextField(
                    value = apiUrl,
                    onValueChange = { apiUrl = it.take(300) },
                    label = { Text("API লিংক (ঐচ্ছিক, …metered.live/api/v1/turn/credentials?apiKey=…)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_turn_api")
                )
            }
            feedback?.let { (msg, ok) ->
                Text(msg, fontSize = 12.sp, color = if (ok) Color(0xFF2E7D32) else Color(0xFFC62828))
            }
            Button(
                enabled = !busy,
                onClick = {
                    val server = current()
                    if (!server.usable) {
                        feedback = "আগে metered.ca-র কোড পেস্ট করুন (বা URL দিন)" to false
                        return@Button
                    }
                    if (apiUrl.isNotBlank() && !apiUrl.trim().startsWith("https://")) {
                        feedback = "API লিংক https:// দিয়ে শুরু হতে হবে" to false
                        return@Button
                    }
                    busy = true
                    feedback = "টেস্ট করছি… (১০ সেকেন্ড পর্যন্ত)" to true
                    scope.launch {
                        val test = TurnTester.test(context, server)
                        if (!test.ok) {
                            busy = false
                            feedback = test.message + "\nসেভ করিনি। ঠিক থাকলে আবার চেষ্টা করুন।" to false
                            return@launch
                        }
                        val r = repo.save(currentUserId, urls, user, pass, apiUrl)
                        busy = false
                        feedback = r.fold(
                            onSuccess = { test.message + "\nসেভ হয়েছে — সব ফোনে এখনই চালু।" to true },
                            onFailure = { "টেস্ট পাস, কিন্তু সেভ হয়নি: ${it.message}" to false }
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("admin_turn_save")
            ) { Text(if (busy) "অপেক্ষা করুন…" else "টেস্ট ও সেভ করুন") }
            if (s != null) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val r = repo.save(currentUserId, "", "", "", "")
                            busy = false
                            feedback = r.fold({ "কল সার্ভার বন্ধ করা হয়েছে" to true }, { "বন্ধ করা যায়নি: ${it.message}" to false })
                            urls = ""; user = ""; pass = ""; apiUrl = ""; paste = ""
                        }
                    }
                ) { Text("কল সার্ভার বন্ধ করুন", fontSize = 12.sp, color = Color(0xFFC62828)) }
            }
        }
    }
}
