package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CopyPayNumberTest {

    @Test
    fun sellerBkashNumberIsCopiedToClipboard() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        copyPayNumber(context, "bKash", "01712345678")

        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("01712345678", cm.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals("bKash নম্বর কপি হয়েছে: 01712345678", ShadowToast.getTextOfLatestToast())
    }
}
