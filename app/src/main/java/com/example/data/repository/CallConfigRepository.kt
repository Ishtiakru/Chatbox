package com.example.data.repository

import android.content.Context
import com.example.call.CallIceConfig
import com.example.call.TurnServer
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Admin-managed TURN relay for calls: Firestore `settings/callConfig`
 * { turnUrls: [..], turnUsername, turnPassword, updatedBy, updatedAt }.
 * Any signed-in user may read it (the phones need it to connect); only admins write.
 */
class CallConfigRepository(private val context: Context) {
    private val db by lazy { FirebaseProviders.firestore(context.applicationContext) }
    private val doc get() = db.collection("settings").document("callConfig")

    fun observe(): Flow<TurnServer?> = callbackFlow {
        val reg = doc.addSnapshotListener { snap, _ ->
            @Suppress("UNCHECKED_CAST")
            val urls = (snap?.get("turnUrls") as? List<Any?>).orEmpty().mapNotNull { it as? String }
            val server = TurnServer(
                urls = CallIceConfig.parseUrls(urls.joinToString("\n")),
                username = snap?.getString("turnUsername").orEmpty(),
                password = snap?.getString("turnPassword").orEmpty(),
                apiUrl = snap?.getString("turnApiUrl").orEmpty().takeIf { it.startsWith("https://") }.orEmpty()
            ).takeIf { it.usable }
            trySend(server)
        }
        awaitClose { reg.remove() }
    }

    suspend fun save(uid: String, urlsText: String, username: String, password: String, apiUrl: String = ""): Result<Int> = try {
        val urls = CallIceConfig.parseUrls(urlsText)
        val api = apiUrl.trim().takeIf { it.startsWith("https://") }.orEmpty().take(300)
        doc.set(
            mapOf(
                "turnUrls" to urls,
                "turnApiUrl" to api,
                "turnUsername" to username.trim().take(200),
                "turnPassword" to password.trim().take(200),
                "updatedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Result.success(urls.size + if (api.isNotEmpty()) 1 else 0)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
