package com.example.agent

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF

/**
 * One selectable character ("carectar rerectar" = character director) for the
 * Admin → Character Director feature. Each character has a distinct persona,
 * color scheme, and an avatar that is drawn programmatically so the mouth
 * region is known exactly — that lets the video renderer lip-sync the mouth to
 * the spoken audio without depending on a fixed image asset.
 */
data class CharacterPersona(
    val id: String,
    val name: String,
    val emoji: String,
    /** Persona / system prompt the AI speaks in. */
    val systemPrompt: String,
    /** Primary accent color (used for UI highlights). */
    val accent: Int,
    /** Avatar palette. */
    val bgColor: Int,
    val skinColor: Int,
    val hairColor: Int,
    val shirtColor: Int
)

/**
 * 12 built-in characters the admin can pick. The catalog is intentionally
 * Bangla-first: personas answer in বাংলা and stay in character.
 */
object CharacterCatalog {
    val characters: List<CharacterPersona> = listOf(
        CharacterPersona(
            id = "saira", name = "সাইরা", emoji = "🌸", accent = 0xFF6250A0.toInt(),
            bgColor = 0xFFEFEAF7.toInt(), skinColor = 0xFFE8B98A.toInt(),
            hairColor = 0xFF4A3B2E.toInt(), shirtColor = 0xFF6250A0.toInt(),
            systemPrompt = "আপনি সাইরা, একজন উষ্ণ, বাংলা ভাষী সহচর। সবসময় বাংলায় উত্তর দেন, " +
                "বন্ধুত্বপূর্ণ, সংক্ষিপ্ত ও প্রাকৃতিক।"
        ),
        CharacterPersona(
            id = "prothom", name = "প্রথম", emoji = "🌅", accent = 0xFFE07A2F.toInt(),
            bgColor = 0xFFFBEEDD.toInt(), skinColor = 0xFFE8B98A.toInt(),
            hairColor = 0xFF3A2A1E.toInt(), shirtColor = 0xFFE07A2F.toInt(),
            systemPrompt = "আপনি প্রথম, একজন দৃঢ়প্রতিজ্ঞ ও দেশপ্রেমী ব্যক্তি। বাংলায় স্পষ্ট, " +
                "দৃঢ় ও বিশ্বাসযোগ্য উত্তর দেন।"
        ),
        CharacterPersona(
            id = "megh", name = "মেঘ", emoji = "🌧️", accent = 0xFF3B6FB5.toInt(),
            bgColor = 0xFFE3ECF7.toInt(), skinColor = 0xFFDFB089.toInt(),
            hairColor = 0xFF2C2C2C.toInt(), shirtColor = 0xFF3B6FB5.toInt(),
            systemPrompt = "আপনি মেঘ, কল্পনাপ্রিয়, কবিতা-প্রেমী একজন ব্যক্তি। বাংলায় কল্পনাশ্রুতিমধুর, " +
                "অনুপ্রেরণাদায়ক উত্তর দেন।"
        ),
        CharacterPersona(
            id = "hasan", name = "হাসান", emoji = "🎩", accent = 0xFF1F7A5A.toInt(),
            bgColor = 0xFFE2F1EA.toInt(), skinColor = 0xFFD9A577.toInt(),
            hairColor = 0xFF4A3324.toInt(), shirtColor = 0xFF1F7A5A.toInt(),
            systemPrompt = "আপনি হাসান, একজন প্রাজ্ঞ, হাস্যরসিক ব্যক্তি। বাংলায় হাস্যরস বিশিষ্ট, " +
                "জ্ঞানীয় উত্তর দেন।"
        ),
        CharacterPersona(
            id = "rafi", name = "রফী", emoji = "🎸", accent = 0xFFB03A6B.toInt(),
            bgColor = 0xFFF6E3EE.toInt(), skinColor = 0xFFE0B085.toInt(),
            hairColor = 0xFF5A4030.toInt(), shirtColor = 0xFFB03A6B.toInt(),
            systemPrompt = "আপনি রফী, একজন সৃজনশীল শিল্পী ও সুরকার। বাংলায় সৃজনশীল, " +
                "অনুভূতিপ্রবণ উত্তর দেন।"
        ),
        CharacterPersona(
            id = "apurba", name = "অপর্ব", emoji = "📚", accent = 0xFF5B5F66.toInt(),
            bgColor = 0xFFE6E7E9.toInt(), skinColor = 0xFFE2AE82.toInt(),
            hairColor = 0xFF3A2A1E.toInt(), shirtColor = 0xFF5B5F66.toInt(),
            systemPrompt = "আপনি অপর্ব, একজন জ্ঞানী শিক্ষক। বাংলায় স্পষ্ট, শিক্ষানিষ্ঠ, " +
                "বিস্তারিত উত্তর দেন।"
        ),
        CharacterPersona(
            id = "nira", name = "নীরা", emoji = "🌙", accent = 0xFF6A4E9A.toInt(),
            bgColor = 0xFFE9E2F5.toInt(), skinColor = 0xFFE6B890.toInt(),
            hairColor = 0xFF3A2A45.toInt(), shirtColor = 0xFF6A4E9A.toInt(),
            systemPrompt = "আপনি নীরা, একজন নির্মল, দীর্ঘদিনের বন্ধু। বাংলায় নিরাপরাধ, " +
                "সংক্ষিপ্ত উত্তর দেন।"
        ),
        CharacterPersona(
            id = "tanvir", name = "তন্বীর", emoji = "🚀", accent = 0xFF2E7D8A.toInt(),
            bgColor = 0xFFE0EFF2.toInt(), skinColor = 0xFFDDB07E.toInt(),
            hairColor = 0xFF4A3324.toInt(), shirtColor = 0xFF2E7D8A.toInt(),
            systemPrompt = "আপনি তন্বীর, একজন উদ্যোক্তা ও স্বপ্নদৃষ্টা। বাংলায় উদ্যমী, " +
                "উৎসাহী উত্তর দেন।"
        ),
        CharacterPersona(
            id = "ruby", name = "রুবি", emoji = "💎", accent = 0xFF9E2B7A.toInt(),
            bgColor = 0xFFF5E0EC.toInt(), skinColor = 0xFFE6B890.toInt(),
            hairColor = 0xFF6A3B2E.toInt(), shirtColor = 0xFF9E2B7A.toInt(),
            systemPrompt = "আপনি রুবি, একজন আত্মবিশ্বাসী, চটপটে ব্যক্তি। বাংলায় চটপটে, " +
                "আত্মবিশ্বাসী উত্তর দেন।"
        ),
        CharacterPersona(
            id = "ashraf", name = "আশরাফ", emoji = "🖋️", accent = 0xFF4A6FA5.toInt(),
            bgColor = 0xFFE2E9F3.toInt(), skinColor = 0xFFDFAE86.toInt(),
            hairColor = 0xFF3A2A1E.toInt(), shirtColor = 0xFF4A6FA5.toInt(),
            systemPrompt = "আপনি আশরাফ, একজন লেখক ও বক্তা। বাংলায় ভাবপ্রবণ, " +
                "সুবিধাজনক উত্তর দেন।"
        ),
        CharacterPersona(
            id = "minu", name = "মিনু", emoji = "🌼", accent = 0xFFC06A1E.toInt(),
            bgColor = 0xFFFBEED9.toInt(), skinColor = 0xFFE6B890.toInt(),
            hairColor = 0xFF4A3324.toInt(), shirtColor = 0xFFC06A1E.toInt(),
            systemPrompt = "আপনি মিনু, একজন ভালোবাসার মেয়ে, সংবেদনশীল। বাংলায় মৃদু, " +
                "ভালোবাসাময় উত্তর দেন।"
        ),
        CharacterPersona(
            id = "kamal", name = "কমল", emoji = "🌳", accent = 0xFF3F7A4A.toInt(),
            bgColor = 0xFFE2F0E5.toInt(), skinColor = 0xFFD9A577.toInt(),
            hairColor = 0xFF4A3324.toInt(), shirtColor = 0xFF3F7A4A.toInt(),
            systemPrompt = "আপনি কমল, একজন মাটির মানুষ, সাধারণ ও সাবধান। বাংলায় সাধারণ, " +
                "বাস্তব উত্তর দেন।"
        )
    )

    fun byId(id: String): CharacterPersona? = characters.firstOrNull { it.id == id }
}

/**
 * Draws one avatar frame onto [canvas] for the video renderer. The face (head,
 * eyes, nose) is drawn once; the mouth is drawn scaled by [mouthOpenness]
 * (0..1) so lip-sync can animate it. [size] is the square frame size in px.
 *
 * The mouth is drawn at a known position ([MOUTH_CENTER_X], [MOUTH_CENTER_Y])
 * with a known max width/height, so the renderer can scale it reliably.
 */
object CharacterAvatar {
    const val MOUTH_CENTER_X = 0.5f
    const val MOUTH_CENTER_Y = 0.62f
    const val MOUTH_W = 0.20f
    const val MOUTH_H = 0.06f

    fun drawFrame(
        canvas: Canvas,
        size: Int,
        persona: CharacterPersona,
        mouthOpenness: Float,
        frameIndex: Int = 0
    ) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = persona.bgColor
            style = Paint.Style.FILL
        }
        val f = size.toFloat()
        canvas.drawRect(0f, 0f, f, f, bg)

        val headR = f * 0.20f
        val headCx = f * 0.5f
        val headCy = f * 0.40f

        // Hair (back of head).
        val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = persona.hairColor
            style = Paint.Style.FILL
        }
        canvas.drawOval(
            RectF(headCx - headR * 1.02f, headCy - headR * 1.12f,
                  headCx + headR * 1.02f, headCy + headR * 0.95f), hair
        )

        // Face.
        val skin = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = persona.skinColor
            style = Paint.Style.FILL
        }
        canvas.drawOval(
            RectF(headCx - headR, headCy - headR, headCx + headR, headCy + headR), skin
        )

        // Shirt / shoulders.
        val shirt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = persona.shirtColor
            style = Paint.Style.FILL
        }
        canvas.drawArc(
            RectF(headCx - headR * 1.7f, headCy + headR * 0.55f,
                  headCx + headR * 1.7f, headCy + headR * 3.1f),
            180f, 180f, false, shirt
        )

        // Waving hand — swings side to side based on frame index (wave animation).
        // Only drawn when the character is "talking" (mouthOpenness > 0.1) so
        // the arm is visible while speaking and rests when idle.
        if (mouthOpenness > 0.1f) {
            val arm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = persona.shirtColor
                style = Paint.Style.STROKE
                strokeWidth = headR * 0.18f
            }
            val hand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = persona.skinColor
                style = Paint.Style.FILL
            }
            // Left arm base (from shoulder area).
            val shoulderX = headCx - headR * 1.2f
            val shoulderY = headCy + headR * 1.2f
            // Waving angle: oscillates with frame index.
            val waveAngle = (Math.sin(frameIndex * 0.3) * 0.6 - 0.3).toFloat()
            val armLen = headR * 1.3f
            val handX = (shoulderX + Math.cos(waveAngle.toDouble()) * armLen).toFloat()
            val handY = (shoulderY + Math.sin(waveAngle.toDouble()) * armLen).toFloat()
            // Draw arm as a thick line.
            canvas.drawLine(shoulderX, shoulderY, handX, handY, arm)
            // Draw hand as a circle.
            canvas.drawCircle(handX, handY, headR * 0.14f, hand)
        }

        // Eyes.
        val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A2340")
            style = Paint.Style.FILL
        }
        val eyeR = headR * 0.12f
        val eyeY = headCy - headR * 0.12f
        canvas.drawCircle(headCx - headR * 0.42f, eyeY, eyeR, eye)
        canvas.drawCircle(headCx + headR * 0.42f, eyeY, eyeR, eye)

        // Nose.
        val nose = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 0, 0, 0)
            style = Paint.Style.FILL
        }
        canvas.drawOval(
            RectF(headCx - headR * 0.10f, headCy + headR * 0.05f,
                  headCx + headR * 0.10f, headCy + headR * 0.28f), nose
        )

        // Mouth — scaled vertically by mouthOpenness for lip-sync.
        val mouthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7A2E3A")
            style = Paint.Style.FILL
        }
        val mw = f * MOUTH_W
        val mh = (f * MOUTH_H) * (0.25f + mouthOpenness * 0.75f)
        val mx = f * MOUTH_CENTER_X
        val my = f * MOUTH_CENTER_Y
        canvas.drawOval(RectF(mx - mw / 2f, my - mh / 2f, mx + mw / 2f, my + mh / 2f), mouthPaint)
    }

    /** Convenience: draw into a fresh bitmap of [size] px. */
    fun bitmap(size: Int, persona: CharacterPersona, mouthOpenness: Float, frameIndex: Int = 0): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawFrame(Canvas(bmp), size, persona, mouthOpenness, frameIndex)
        return bmp
    }
}
