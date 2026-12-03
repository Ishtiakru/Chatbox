package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.ui.unit.dp
import com.example.agent.AgentTurn
import com.example.agent.CharacterCatalog
import com.example.agent.CharacterAvatar
import com.example.agent.CharacterPersona
import com.example.agent.CharacterStt
import com.example.agent.CharacterTts
import com.example.agent.CharacterVideoRenderer
import com.example.agent.SairaAgentAi
import com.example.ui.components.ChatVideoPlayerDialog
import com.example.util.GallerySaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class DirectorState { IDLE, LISTENING, THINKING, RENDERING }

/**
 * Admin → Character Director tab. The admin picks one of 12 characters, gives
 * a voice prompt (or types), the character answers in-character (AI), and the
 * answer is rendered as a lip-synced talking-avatar video with a PNG avatar
 * background. A download button saves the video to the gallery for editing.
 */
@Composable
fun CharacterDirectorScreen(
    onFeedback: (String, Boolean) -> Unit
) {
    val colors = com.example.ui.theme.LocalChatboxColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selected by remember { mutableStateOf<CharacterPersona?>(null) }
    var conversation by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) } // (role, text)
    var promptDraft by remember { mutableStateOf("") }
    var state by remember { mutableStateOf(DirectorState.IDLE) }
    var generatedFile by remember { mutableStateOf<File?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }

    val stt = remember { CharacterStt(context) }
    val tts = remember { CharacterTts(context) }
    val ai = remember { SairaAgentAi(context) }

    suspend fun respond(userText: String) {
        val persona = selected ?: return
        try {
            val history = conversation.map { (role, text) ->
                AgentTurn(role = if (role == "user") "user" else "model", text = text)
            }
            val answer = withContext(Dispatchers.IO) {
                ai.generate(
                    system = persona.systemPrompt,
                    history = history,
                    prompt = userText,
                    maxTokens = 1024
                )
            }
            conversation = conversation + ("user" to userText) + ("model" to answer)
            promptDraft = ""
            state = DirectorState.RENDERING
            progress = 0f

            // TTS the answer → audio file.
            val audioFile = File(context.cacheDir, "char_${persona.id}_${System.currentTimeMillis()}.wav")
            val audio = withContext(Dispatchers.IO) {
                val done = CompletableDeferred<File?>()
                tts.speakToFile(answer, audioFile) { done.complete(it) }
                try {
                    kotlinx.coroutines.withTimeout(30_000L) { done.await() }
                } catch (_: Exception) {
                    null
                }
            }

            // Render the lip-synced video.
            val mp4 = File(context.cacheDir, "char_${persona.id}_${System.currentTimeMillis()}.mp4")
            val result = CharacterVideoRenderer.render(context, persona, audio, mp4) { p -> progress = p }
            when (result) {
                is CharacterVideoRenderer.Result.Ok -> {
                    generatedFile = result.file
                    onFeedback("ভিডিও তৈরি হয়েছে ✓ — Download বাটনে গ্যালারিতে Save করতে পারবেন।", false)
                }
                is CharacterVideoRenderer.Result.Failed -> {
                    onFeedback("ভিডিও তৈরি হয়নি — $result.message", true)
                }
            }
        } catch (e: Exception) {
            onFeedback(e.message ?: "উত্তর তৈরি হয়নি।", true)
        } finally {
            state = DirectorState.IDLE
        }
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            stt.start(
                onResult = { text, _ ->
                    if (text.isNotBlank()) {
                        promptDraft = text
                        state = DirectorState.THINKING
                        scope.launch { respond(text) }
                    }
                },
                onError = { msg -> state = DirectorState.IDLE; onFeedback(msg, true) }
            )
        } else {
            onFeedback("মic পারমিশন দিন — কথা শুনতে হবে।", true)
        }
    }

    DisposableEffect(Unit) {
        tts.init { }
        onDispose { stt.destroy(); tts.shutdown() }
    }

    fun onSend() {
        val text = promptDraft.trim()
        if (text.isBlank() || selected == null) return
        if (state == DirectorState.THINKING || state == DirectorState.RENDERING) return
        state = DirectorState.THINKING
        scope.launch { respond(text) }
    }

    fun onDownload() {
        val file = generatedFile ?: return
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                GallerySaver.saveVideo(context, file, "Chatbox_${selected?.id ?: "char"}.mp4")
            }
            onFeedback(
                if (uri != null) "ভিডিও গ্যালারিতে Save হয়েছে ✓" else "গ্যালারিতে Save হয়নি — আবার চেষ্টা করুন।",
                uri == null
            )
        }
    }

    Column(
        modifier = Modifier
            .background(colors.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("ক্যারেক্টার ডায়রেক্টর", style = MaterialTheme.typography.titleLarge, color = colors.ink)
            Text(
                "১২ টি ক্যারেক্টার থেকে একটি বেছে নিন → কথা বলুন (বা লিখুন) → ক্যারেক্টার কথা উত্তর দেবে আপনার সাথে লিপসিং-এ → ভিডিও গ্যালারিতে Save করে ইডিট করুন।",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkMuted
            )
        }

        // Character selector grid.
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surface),
            border = BorderStroke(1.dp, colors.border)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("ক্যারেক্টার বেছে নিন", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CharacterCatalog.characters.forEach { persona ->
                        val sel = selected?.id == persona.id
                        Surface(
                            onClick = { selected = persona; generatedFile = null; conversation = emptyList() },
                            shape = RoundedCornerShape(12.dp),
                            color = if (sel) com.example.ui.theme.ChatboxSoftLavender else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (sel) com.example.ui.theme.ChatboxBorderLavender else colors.border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("character_row_${persona.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Avatar preview — renders the 2D cartoon character
                                // so the admin can see each character before selecting.
                                val avatarBitmap = remember(persona.id) {
                                    CharacterAvatar.bitmap(64, persona, 0.3f, 0)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(Color(persona.accent))
                                        .border(1.5.dp, if (sel) com.example.ui.theme.ChatboxBorderLavender else colors.border, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    androidx.compose.ui.viewinterop.AndroidView(
                                        modifier = Modifier.size(48.dp),
                                        factory = { ctx ->
                                            android.widget.ImageView(ctx).apply {
                                                setImageBitmap(avatarBitmap)
                                                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                                            }
                                        }
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(persona.name, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                                    Text(
                                        "${persona.emoji} · বাংলা ভাষী",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.inkSubtle
                                    )
                                }
                                if (sel) {
                                    Text("✓", style = MaterialTheme.typography.titleMedium, color = com.example.ui.theme.ChatboxPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Prompt input + voice.
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surface),
            border = BorderStroke(1.dp, colors.border)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("কথা বলুন বা লিখুন", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = { promptDraft = it },
                    singleLine = true,
                    label = { Text("ক্যারেক্টারকে কী বলবেন?") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (stt.isListening) {
                                stt.stop()
                                state = DirectorState.IDLE
                            } else {
                                state = DirectorState.LISTENING
                                micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        enabled = selected != null && state != DirectorState.THINKING && state != DirectorState.RENDERING
                    ) {
                        Icon(
                            if (state == DirectorState.LISTENING) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (state == DirectorState.LISTENING) "বন্ধ করুন" else "মic")
                    }
                    Button(
                        onClick = { onSend() },
                        enabled = selected != null && promptDraft.isNotBlank() && state != DirectorState.THINKING && state != DirectorState.RENDERING
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("উত্তর + ভিডিও")
                    }
                }
                if (state == DirectorState.LISTENING) {
                    Text("🎙 কথা শুনছে… বলুন", style = MaterialTheme.typography.bodySmall, color = com.example.ui.theme.ChatboxErrorInk)
                }
                if (state == DirectorState.THINKING) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = com.example.ui.theme.ChatboxPrimary)
                        Text("ক্যারেক্টার উত্তর দিচ্ছে…", style = MaterialTheme.typography.bodySmall, color = colors.inkMuted)
                    }
                }
                if (state == DirectorState.RENDERING) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.size(16.dp).weight(1f),
                            color = com.example.ui.theme.ChatboxPrimary
                        )
                        Text("${(progress * 100f).toInt()}% ভিডিও রেন্ডার হচ্ছে…", style = MaterialTheme.typography.bodySmall, color = colors.inkMuted)
                    }
                }
            }
        }

        // Conversation.
        if (conversation.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = BorderStroke(1.dp, colors.border)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("বার্তালিপি", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                    conversation.forEach { (role, text) ->
                        val isMe = role == "user"
                        Surface(
                            color = if (isMe) com.example.ui.theme.ChatboxOutgoingBubble else com.example.ui.theme.ChatboxIncomingBubble,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isMe) com.example.ui.theme.ChatboxOutgoingText else com.example.ui.theme.ChatboxIncomingText,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Generated video + download.
        if (generatedFile != null) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                border = BorderStroke(1.dp, colors.border)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ভিডিও", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                    Surface(
                        onClick = { showPlayer = true },
                        shape = RoundedCornerShape(12.dp),
                        color = com.example.ui.theme.ChatboxBgLavender,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .testTag("character_video_preview")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(40.dp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onDownload() }) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("গ্যালারিতে Save")
                        }
                        TextButton(onClick = { showPlayer = true }) { Text("প্রিভিউ খুলুন") }
                    }
                }
            }
        }
    }

    if (showPlayer) {
        val file = generatedFile
        if (file != null) {
            ChatVideoPlayerDialog(source = file.absolutePath, onDismiss = { showPlayer = false })
        }
    }
}
