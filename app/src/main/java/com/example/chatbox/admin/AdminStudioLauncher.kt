package com.example.chatbox.admin

import android.content.Context
import android.content.Intent

object AdminStudioLauncher {

    fun openBoardStudio(context: Context) {
        val intent = Intent(context, AvatarBoardStudioActivity::class.java)
        context.startActivity(intent)
    }

    fun openDrawableStudio(context: Context) {
        val intent = Intent(context, DrawableAvatarActivity::class.java)
        context.startActivity(intent)
    }
}
