package com.example.ui.screens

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

    var urls by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    LaunchedEffect(saved) {
        val s: TurnServer? = saved
        if (!loaded && s != null) {
            urls = s.urls.joinToString("\n")
            user = s.username
            pass = s.password
            loaded = true
        }
    }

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
                if (s != null) "✅ চালু — ${s.urls.size}টি TURN সার্ভার। সব ইউজারের কল এটা দিয়ে কানেক্ট হবে।"
                else "⚠️ কোনো TURN সার্ভার নেই — Wi-Fi-তে কল চলবে, কিন্তু দুজনই মোবাইল ডাটায় থাকলে অনেক সময় কল কানেক্ট হবে না।",
                fontSize = 13.sp,
                color = if (s != null) Color(0xFF2E7D32) else Color(0xFFE65100)
            )
            Text(
                "metered.ca বা অন্য কোনো TURN সেবায় ফ্রি অ্যাকাউন্ট খুলে TURN URL, Username আর Password এখানে দিন। " +
                    "প্রতি লাইনে একটা URL (যেমন turn:global.relay.metered.ca:80)।",
                fontSize = 12.sp,
                color = colors.inkMuted
            )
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
            feedback?.let { (msg, ok) ->
                Text(msg, fontSize = 12.sp, color = if (ok) Color(0xFF2E7D32) else Color(0xFFC62828))
            }
            Button(
                enabled = !busy,
                onClick = {
                    val parsed = CallIceConfig.parseUrls(urls)
                    if (urls.isNotBlank() && parsed.isEmpty()) {
                        feedback = "URL turn: বা turns: দিয়ে শুরু হতে হবে" to false
                        return@Button
                    }
                    busy = true
                    scope.launch {
                        val r = repo.save(currentUserId, urls, user, pass)
                        busy = false
                        feedback = r.fold(
                            onSuccess = { n -> (if (n == 0) "TURN বন্ধ করা হয়েছে" else "সেভ হয়েছে — ${n}টি সার্ভার, সব ফোনে এখনই চালু") to true },
                            onFailure = { "সেভ হয়নি: ${it.message}" to false }
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("admin_turn_save")
            ) { Text(if (busy) "সেভ হচ্ছে…" else "সেভ করুন") }
        }
    }
}
