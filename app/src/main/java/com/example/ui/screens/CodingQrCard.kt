package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.agent.AppSelfUpdater
import com.example.agent.GitHubClient
import com.example.util.CodeQr
import com.example.util.ImageSaver
import com.example.util.QrCodes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The code of the build that is running — a new APK = a new QR, the admin does nothing. */
fun currentCodeQr(): CodeQr = CodeQr(
    repo = GitHubClient.DEFAULT_REPO,
    version = BuildConfig.VERSION_NAME,
    build = AppSelfUpdater.installedBuildNumber(),
    sha = BuildConfig.GIT_SHA
)

private val CardDark = Color(0xFF1A1F24)
private val PageDark = Color(0xFF0E1215)
private val Muted = Color(0xFF9AA4AD)

/**
 * Admin panel: "Chatbox coding zip file" QR, laid out like WhatsApp's "My code" card.
 * Saving / sharing gives a picture the admin can upload to Saira agent, who decodes it
 * and then works inside exactly that code.
 */
@Composable
fun CodingQrCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val code = remember { currentCodeQr() }
    val qr = remember(code) { runCatching { QrCodes.bitmap(code.encode(), 640) }.getOrNull() }
    var busy by remember { mutableStateOf(false) }

    fun saveThen(share: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            val picture = withContext(Dispatchers.Default) { runCatching { renderCodingQrPicture(context, code) }.getOrNull() }
            val uri = picture?.let { ImageSaver.saveToGallery(context, it, "chatbox_coding_qr", png = true) }
            busy = false
            when {
                uri == null -> Toast.makeText(context, "ছবিটা সেভ করা যায়নি", Toast.LENGTH_SHORT).show()
                share -> ImageSaver.share(context, uri, "${CodeQr.TITLE} · v${code.version}\n${code.zipUrl}", "QR শেয়ার করুন")
                else -> Toast.makeText(context, "গ্যালারিতে সেভ হয়েছে (Pictures/Chatbox)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(PageDark)
            .padding(horizontal = 16.dp, vertical = 18.dp)
            .testTag("admin_coding_qr_card")
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("QR code · MY CODE", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(30.dp))
            Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.fillMaxWidth()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(top = 30.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardDark)
                        .padding(top = 40.dp, bottom = 20.dp, start = 16.dp, end = 16.dp)
                ) {
                    Text(CodeQr.TITLE, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text(
                        "Chatbox app code · v${code.version}" + (if (code.sha.isNotBlank()) " · ${code.shortSha}" else ""),
                        color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(220.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .padding(12.dp)
                    ) {
                        if (qr != null) {
                            Image(
                                bitmap = qr.asImageBitmap(),
                                contentDescription = CodeQr.TITLE,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.fillMaxSize().testTag("admin_coding_qr_image")
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.White).padding(3.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.saira_asset_5733705484_1),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        }
                    }
                }
                // round avatar overlapping the top edge, like WhatsApp
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(PageDark)
                        .padding(3.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.saira_asset_5733705484_1),
                        contentDescription = "Chatbox",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "এই QR-এ অ্যাপের কোডের ঠিকানা আছে (version + commit → কোডের ZIP)। ছবিটা Saira agent-এ পাঠালে সে QR পড়ে ঠিক এই কোডের ভেতরে কাজ করবে। প্রতিটা নতুন আপডেটে QR নিজে থেকেই বদলে যায়।",
                color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 17.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { saveThen(share = false) },
                    enabled = !busy,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF25D366)),
                    modifier = Modifier.testTag("admin_coding_qr_save")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("সেভ")
                }
                OutlinedButton(
                    onClick = { saveThen(share = true) },
                    enabled = !busy,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF25D366)),
                    modifier = Modifier.testTag("admin_coding_qr_share")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("শেয়ার")
                }
            }
        }
    }
}

/** The same card as a picture (for the gallery / sharing / uploading to Saira). */
fun renderCodingQrPicture(context: Context, code: CodeQr): Bitmap {
    val w = 1080
    val h = 1500
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawColor(0xFF0E1215.toInt())
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val logo = BitmapFactory.decodeResource(context.resources, R.drawable.saira_asset_5733705484_1)

    // card
    p.color = 0xFF1A1F24.toInt()
    c.drawRoundRect(RectF(140f, 330f, w - 140f, 1260f), 28f, 28f, p)
    // avatar
    fun circleImage(cx: Float, cy: Float, r: Float, ring: Int) {
        p.color = ring
        c.drawCircle(cx, cy, r + 8f, p)
        if (logo != null) {
            c.save()
            c.clipPath(Path().apply { addCircle(cx, cy, r, Path.Direction.CW) })
            c.drawBitmap(logo, null, RectF(cx - r, cy - r, cx + r, cy + r), Paint(Paint.FILTER_BITMAP_FLAG))
            c.restore()
        }
    }
    circleImage(w / 2f, 330f, 78f, 0xFF0E1215.toInt())
    // texts
    p.textAlign = Paint.Align.CENTER
    p.color = 0xFFFFFFFF.toInt()
    p.textSize = 52f
    p.typeface = Typeface.DEFAULT_BOLD
    c.drawText(CodeQr.TITLE, w / 2f, 480f, p)
    p.typeface = Typeface.DEFAULT
    p.textSize = 32f
    p.color = 0xFF9AA4AD.toInt()
    c.drawText("Chatbox app code · v${code.version}" + (if (code.sha.isNotBlank()) " · ${code.shortSha}" else ""), w / 2f, 530f, p)
    // QR in a white rounded box with the logo in the middle
    val box = RectF(w / 2f - 300f, 580f, w / 2f + 300f, 1180f)
    p.color = 0xFFFFFFFF.toInt()
    c.drawRoundRect(box, 36f, 36f, p)
    val qr = QrCodes.bitmap(code.encode(), 560)
    c.drawBitmap(qr, null, RectF(box.left + 20f, box.top + 20f, box.right - 20f, box.bottom - 20f), Paint())
    circleImage(box.centerX(), box.centerY(), 54f, 0xFFFFFFFF.toInt())
    // caption
    p.textSize = 30f
    p.color = 0xFF9AA4AD.toInt()
    c.drawText("Upload this QR to Saira agent — she reads it and", w / 2f, 1340f, p)
    c.drawText("works inside exactly this code.", w / 2f, 1385f, p)
    qr.recycle()
    logo?.recycle()
    return out
}
