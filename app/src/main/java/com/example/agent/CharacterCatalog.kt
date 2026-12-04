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
 * Draws one 2D animated cartoon avatar frame onto [canvas] for the video renderer.
 *
 * Each character gets a distinct cartoon look: different hair styles, blinking
 * eyes, moving eyebrows, head bobbing, and a waving arm while speaking — all
 * driven by [frameIndex] so the animation loops smoothly at the renderer's FPS.
 *
 * The mouth is drawn at a known position ([MOUTH_CENTER_X], [MOUTH_CENTER_Y])
 * with a known max width/height, so the renderer can scale it reliably for
 * lip-sync.
 */
object CharacterAvatar {
    const val MOUTH_CENTER_X = 0.5f
    const val MOUTH_CENTER_Y = 0.62f
    const val MOUTH_W = 0.20f
    const val MOUTH_H = 0.06f

    // Hair style identifiers, assigned per character in the catalog.
    const val HAIR_SHORT = 0
    const val HAIR_LONG = 1
    const val HAIR_CURLY = 2
    const val HAIR_BUN = 3
    const val HAIR_BALDC = 4
    const val HAIR_WAVE = 5

    /** Hair style per character id. */
    private val hairStyles = mapOf(
        "saira" to HAIR_LONG, "prothom" to HAIR_SHORT, "megh" to HAIR_CURLY,
        "hasan" to HAIR_BALDC, "rafi" to HAIR_LONG, "apurba" to HAIR_BUN,
        "nira" to HAIR_LONG, "tanvir" to HAIR_SHORT, "ruby" to HAIR_WAVE,
        "ashraf" to HAIR_SHORT, "minu" to HAIR_LONG, "kamal" to HAIR_SHORT
    )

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

        // Subtle background pattern (decorative circles).
        val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = persona.bgColor
            alpha = 30
            style = Paint.Style.FILL
        }
        val decoR = f * 0.06f
        for (i in 0 until 5) {
            val ang = (i * 1.3f + frameIndex * 0.001f)
            val cx = (f * 0.5f + Math.cos(ang.toDouble()) * (f * 0.35f).toDouble()).toFloat()
            val cy = (f * 0.5f + Math.sin(ang.toDouble()) * (f * 0.35f).toDouble()).toFloat()
            canvas.drawCircle(cx, cy, decoR, decoPaint)
        }

        // Head bobbing: gentle up-down sine based on frame index.
        val bob = (Math.sin(frameIndex * 0.08) * (f * 0.008f).toDouble()).toFloat()
        val headR = f * 0.20f
        val headCx = f * 0.5f
        val headCy = f * 0.40f + bob

        // Shirt / shoulders (drawn first so head overlaps).
        val shirt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = persona.shirtColor
            style = Paint.Style.FILL
        }
        canvas.drawArc(
            RectF(headCx - headR * 1.8f, headCy + headR * 0.5f,
                  headCx + headR * 1.8f, headCy + headR * 3.2f),
            180f, 180f, false, shirt
        )
        // Collar detail.
        val collar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(80, 255, 255, 255)
            style = Paint.Style.FILL
        }
        canvas.drawPath(android.graphics.Path().apply {
            moveTo(headCx - headR * 0.3f, headCy + headR * 0.8f)
            lineTo(headCx, headCy + headR * 1.1f)
            lineTo(headCx + headR * 0.3f, headCy + headR * 0.8f)
            lineTo(headCx, headCy + headR * 0.9f)
            close()
        }, collar)

        // Hair (back of head) — drawn before face.
        val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = persona.hairColor
            style = Paint.Style.FILL
        }
        drawHairBack(canvas, headCx, headCy, headR, hair, persona.id)

        // Face.
        val skin = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = persona.skinColor
            style = Paint.Style.FILL
        }
        canvas.drawOval(
            RectF(headCx - headR, headCy - headR, headCx + headR, headCy + headR), skin
        )

        // Ears.
        canvas.drawOval(
            RectF(headCx - headR * 1.05f, headCy - headR * 0.1f,
                  headCx - headR * 0.75f, headCy + headR * 0.2f), skin
        )
        canvas.drawOval(
            RectF(headCx + headR * 0.75f, headCy - headR * 0.1f,
                  headCx + headR * 1.05f, headCy + headR * 0.2f), skin
        )

        // Cheek blush.
        val blush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(60, 255, 120, 120)
            style = Paint.Style.FILL
        }
        canvas.drawOval(
            RectF(headCx - headR * 0.65f, headCy + headR * 0.15f,
                  headCx - headR * 0.35f, headCy + headR * 0.35f), blush
        )
        canvas.drawOval(
            RectF(headCx + headR * 0.35f, headCy + headR * 0.15f,
                  headCx + headR * 0.65f, headCy + headR * 0.35f), blush
        )

        // Eyebrows — arc upward, move with frame for expression.
        val browPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = persona.hairColor
            style = Paint.Style.STROKE
            strokeWidth = headR * 0.06f
            strokeCap = Paint.Cap.ROUND
        }
        val browY = headCy - headR * 0.30f
        val browOffset = (Math.sin(frameIndex * 0.1) * (headR * 0.03f).toDouble()).toFloat()
        canvas.drawArc(
            RectF(headCx - headR * 0.62f, browY - headR * 0.08f + browOffset,
                  headCx - headR * 0.20f, browY + headR * 0.08f + browOffset),
            180f, 180f, false, browPaint
        )
        canvas.drawArc(
            RectF(headCx + headR * 0.20f, browY - headR * 0.08f + browOffset,
                  headCx + headR * 0.62f, browY + headR * 0.08f + browOffset),
            180f, 180f, false, browPaint
        )

        // Eyes — blink animation: close every ~120 frames for ~8 frames.
        val blinkPhase = frameIndex % 128
        val blinkAmount = if (blinkPhase < 8) {
            1f - (blinkPhase.toFloat() / 8f)
        } else if (blinkPhase in 120..128) {
            1f - ((128 - blinkPhase).toFloat() / 8f)
        } else {
            0f
        }
        val eyeR = headR * 0.13f
        val eyeY = headCy - headR * 0.12f
        val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A2340")
            style = Paint.Style.FILL
        }
        val eyeWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        if (blinkAmount < 1f) {
            // Open eye: white circle + dark pupil.
            val lx = headCx - headR * 0.42f
            val rx = headCx + headR * 0.42f
            canvas.drawCircle(lx, eyeY, eyeR, eyeWhite)
            canvas.drawCircle(rx, eyeY, eyeR, eyeWhite)
            canvas.drawCircle(lx, eyeY, eyeR * 0.65f, eyePaint)
            canvas.drawCircle(rx, eyeY, eyeR * 0.65f, eyePaint)
            // Eye shine.
            val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawCircle(lx - eyeR * 0.2f, eyeY - eyeR * 0.2f, eyeR * 0.2f, shine)
            canvas.drawCircle(rx - eyeR * 0.2f, eyeY - eyeR * 0.2f, eyeR * 0.2f, shine)
        } else {
            // Closed eye: thin line.
            val closedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2A2340")
                style = Paint.Style.STROKE
                strokeWidth = headR * 0.04f
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(
                headCx - headR * 0.60f, eyeY,
                headCx - headR * 0.24f, eyeY, closedPaint
            )
            canvas.drawLine(
                headCx + headR * 0.24f, eyeY,
                headCx + headR * 0.60f, eyeY, closedPaint
            )
        }

        // Nose.
        val nose = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(100, 0, 0, 0)
            style = Paint.Style.FILL
        }
        canvas.drawOval(
            RectF(headCx - headR * 0.08f, headCy + headR * 0.08f,
                  headCx + headR * 0.08f, headCy + headR * 0.25f), nose
        )

        // Mouth — expressive lip-sync shapes based on mouthOpenness.
        // Uses a rounded rectangle that opens/closes, plus tongue hint when
        // wide open, to look like natural talking.
        val mouthPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7A2E3A")
            style = Paint.Style.FILL
        }
        val tonguePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E85A6A")
            style = Paint.Style.FILL
        }
        val teethPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 255, 255, 255)
            style = Paint.Style.FILL
        }
        val mw = f * MOUTH_W
        val mh = (f * MOUTH_H) * (0.3f + mouthOpenness * 1.2f)
        val mx = f * MOUTH_CENTER_X
        val my = f * MOUTH_CENTER_Y + bob
        val mouthRect = RectF(mx - mw / 2f, my - mh / 2f, mx + mw / 2f, my + mh / 2f)
        canvas.drawRoundRect(mouthRect, mw * 0.3f, mh * 0.3f, mouthPaint)
        // Teeth (top) when open.
        if (mouthOpenness > 0.3f) {
            canvas.drawRect(
                RectF(mx - mw * 0.35f, my - mh * 0.35f, mx + mw * 0.35f, my - mh * 0.05f),
                teethPaint
            )
        }
        // Tongue (bottom) when wide open.
        if (mouthOpenness > 0.6f) {
            canvas.drawOval(
                RectF(mx - mw * 0.2f, my + mh * 0.05f, mx + mw * 0.2f, my + mh * 0.5f),
                tonguePaint
            )
        }

        // Hair (front) — drawn on top of face.
        drawHairFront(canvas, headCx, headCy, headR, hair, persona.id, frameIndex)

        // Talking gestures — natural arm movement + body lean while speaking.
        // When talking, the character gestures with both arms and leans slightly.
        if (mouthOpenness > 0.1f) {
            // Body lean: subtle side-to-side based on frame index.
            val leanAngle = (Math.sin(frameIndex * 0.12) * 0.04).toFloat()
            val leanX = (Math.sin(leanAngle.toDouble()) * (headR * 0.3f).toDouble()).toFloat()

            val armPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = persona.shirtColor
                style = Paint.Style.STROKE
                strokeWidth = headR * 0.18f
                strokeCap = Paint.Cap.ROUND
            }
            val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = persona.skinColor
                style = Paint.Style.FILL
            }

            // Left arm (viewer's right) — raised gesture, oscillates.
            val leftShoulderX = headCx + headR * 1.2f + leanX
            val leftShoulderY = headCy + headR * 1.1f + bob
            val leftSwing = (Math.sin(frameIndex * 0.18) * 0.5 - 0.1).toFloat()
            val leftArmLen = headR * 1.5f
            val leftHandX = (leftShoulderX + Math.cos(leftSwing.toDouble()) * leftArmLen.toDouble()).toFloat()
            val leftHandY = (leftShoulderY + Math.sin(leftSwing.toDouble()) * leftArmLen.toDouble()).toFloat()
            canvas.drawLine(leftShoulderX, leftShoulderY, leftHandX, leftHandY, armPaint)
            canvas.drawCircle(leftHandX, leftHandY, headR * 0.16f, handPaint)

            // Right arm (viewer's left) — pointing or gesturing downward.
            val rightShoulderX = headCx - headR * 1.2f - leanX
            val rightShoulderY = headCy + headR * 1.1f + bob
            val rightSwing = (Math.sin(frameIndex * 0.15 + 1.0) * 0.4 + 0.3).toFloat()
            val rightArmLen = headR * 1.2f
            val rightHandX = (rightShoulderX + Math.cos(rightSwing.toDouble()) * rightArmLen.toDouble()).toFloat()
            val rightHandY = (rightShoulderY + Math.sin(rightSwing.toDouble()) * rightArmLen.toDouble()).toFloat()
            canvas.drawLine(rightShoulderX, rightShoulderY, rightHandX, rightHandY, armPaint)
            canvas.drawCircle(rightHandX, rightHandY, headR * 0.16f, handPaint)
        }

        // When idle (not talking), a subtle resting arm position.
        if (mouthOpenness <= 0.1f) {
            val idleArm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = persona.shirtColor
                style = Paint.Style.STROKE
                strokeWidth = headR * 0.18f
                strokeCap = Paint.Cap.ROUND
            }
            val idleHand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = persona.skinColor
                style = Paint.Style.FILL
            }
            // Both arms rest at sides, with slight natural sway.
            val sway = (Math.sin(frameIndex * 0.05) * headR * 0.05).toFloat()
            // Right arm.
            val rShoulderX = headCx + headR * 1.2f
            val rShoulderY = headCy + headR * 1.1f + bob
            canvas.drawLine(rShoulderX, rShoulderY, rShoulderX + sway, headCy + headR * 2.2f, idleArm)
            canvas.drawCircle(rShoulderX + sway, headCy + headR * 2.2f, headR * 0.16f, idleHand)
            // Left arm.
            val lShoulderX = headCx - headR * 1.2f
            canvas.drawLine(lShoulderX, rShoulderY, lShoulderX - sway, headCy + headR * 2.2f, idleArm)
            canvas.drawCircle(lShoulderX - sway, headCy + headR * 2.2f, headR * 0.16f, idleHand)
        }
    }

    private fun drawHairBack(
        canvas: Canvas, cx: Float, cy: Float, r: Float,
        paint: Paint, id: String
    ) {
        val style = hairStyles[id] ?: HAIR_SHORT
        when (style) {
            HAIR_LONG, HAIR_WAVE -> {
                canvas.drawOval(
                    RectF(cx - r * 1.1f, cy - r * 1.2f, cx + r * 1.1f, cy + r * 1.3f),
                    paint
                )
            }
            HAIR_CURLY -> {
                canvas.drawOval(
                    RectF(cx - r * 1.15f, cy - r * 1.25f, cx + r * 1.15f, cy + r * 1.1f),
                    paint
                )
            }
            HAIR_BUN -> {
                canvas.drawOval(
                    RectF(cx - r * 1.05f, cy - r * 1.15f, cx + r * 1.05f, cy + r * 1.0f),
                    paint
                )
            }
            HAIR_BALDC -> {
                canvas.drawOval(
                    RectF(cx - r * 0.8f, cy - r * 0.9f, cx + r * 0.8f, cy + r * 0.8f),
                    paint
                )
            }
            else -> {
                canvas.drawOval(
                    RectF(cx - r * 1.0f, cy - r * 1.1f, cx + r * 1.0f, cy + r * 0.95f),
                    paint
                )
            }
        }
    }

    private fun drawHairFront(
        canvas: Canvas, cx: Float, cy: Float, r: Float,
        paint: Paint, id: String, frameIndex: Int
    ) {
        val style = hairStyles[id] ?: HAIR_SHORT
        when (style) {
            HAIR_SHORT -> {
                // Short hair: a rounded cap on top.
                canvas.drawArc(
                    RectF(cx - r * 1.05f, cy - r * 1.1f, cx + r * 1.05f, cy + r * 0.2f),
                    180f, 180f, false, paint
                )
                // Side fringe.
                canvas.drawOval(
                    RectF(cx - r * 1.05f, cy - r * 0.5f, cx - r * 0.7f, cy + r * 0.1f),
                    paint
                )
                canvas.drawOval(
                    RectF(cx + r * 0.7f, cy - r * 0.5f, cx + r * 1.05f, cy + r * 0.1f),
                    paint
                )
            }
            HAIR_LONG -> {
                // Long hair: cap + side strands down to shoulders.
                canvas.drawArc(
                    RectF(cx - r * 1.1f, cy - r * 1.15f, cx + r * 1.1f, cy + r * 0.3f),
                    180f, 180f, false, paint
                )
                // Left side strand.
                canvas.drawOval(
                    RectF(cx - r * 1.1f, cy - r * 0.2f, cx - r * 0.6f, cy + r * 0.9f),
                    paint
                )
                // Right side strand.
                canvas.drawOval(
                    RectF(cx + r * 0.6f, cy - r * 0.2f, cx + r * 1.1f, cy + r * 0.9f),
                    paint
                )
            }
            HAIR_CURLY -> {
                // Curly hair: bumpy cap with circles.
                canvas.drawArc(
                    RectF(cx - r * 1.1f, cy - r * 1.2f, cx + r * 1.1f, cy + r * 0.3f),
                    180f, 180f, false, paint
                )
                // Curl bumps.
                for (i in 0 until 7) {
                    val ang = Math.PI * (0.2 + i * 0.1)
                    val bx = (cx + Math.cos(ang) * (r * 0.9f).toDouble()).toFloat()
                    val by = (cy - r * 0.3f + Math.sin(ang) * (r * 0.6f).toDouble()).toFloat()
                    canvas.drawCircle(bx, by, r * 0.22f, paint)
                }
            }
            HAIR_BUN -> {
                // Bun on top + cap.
                canvas.drawArc(
                    RectF(cx - r * 1.0f, cy - r * 1.05f, cx + r * 1.0f, cy + r * 0.2f),
                    180f, 180f, false, paint
                )
                canvas.drawCircle(cx, cy - r * 1.15f, r * 0.25f, paint)
            }
            HAIR_WAVE -> {
                // Wavy hair: cap with wavy side strands.
                canvas.drawArc(
                    RectF(cx - r * 1.1f, cy - r * 1.15f, cx + r * 1.1f, cy + r * 0.3f),
                    180f, 180f, false, paint
                )
                val waveOff = (Math.sin(frameIndex * 0.15) * (r * 0.08f).toDouble()).toFloat()
                canvas.drawOval(
                    RectF(cx - r * 1.05f, cy - r * 0.3f + waveOff, cx - r * 0.65f, cy + r * 0.8f),
                    paint
                )
                canvas.drawOval(
                    RectF(cx + r * 0.65f, cy - r * 0.3f - waveOff, cx + r * 1.05f, cy + r * 0.8f),
                    paint
                )
            }
            HAIR_BALDC -> {
                // Sparse hair: thin cap.
                canvas.drawArc(
                    RectF(cx - r * 0.7f, cy - r * 0.7f, cx + r * 0.7f, cy + r * 0.1f),
                    180f, 180f, false, paint
                )
            }
        }
    }

    /** Convenience: draw into a fresh bitmap of [size] px. */
    fun bitmap(size: Int, persona: CharacterPersona, mouthOpenness: Float, frameIndex: Int = 0): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawFrame(Canvas(bmp), size, persona, mouthOpenness, frameIndex)
        return bmp
    }
}
