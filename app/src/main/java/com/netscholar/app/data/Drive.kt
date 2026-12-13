package com.netscholar.app.data

import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Uploads to the SIGNED-IN USER'S OWN Google Drive (drive.file scope). Nothing is stored centrally. */
object Drive {
    private const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val MAX_BYTES = 15 * 1024 * 1024

    /** Public thumbnail of a file that is shared as anyone-with-link (works as a direct image URL). */
    /** Direct download link of a file shared as anyone-with-link; used to stream voice notes. */
    fun audioUrl(fileId: String) = "https://drive.google.com/uc?export=download&id=$fileId"

    fun viewUrl(fileId: String) = "https://drive.google.com/file/d/$fileId/view"

    fun thumbnailUrl(fileId: String) = "https://drive.google.com/thumbnail?id=$fileId&sz=w1000"

    data class Uploaded(val id: String, val name: String, val mimeType: String, val webViewLink: String, val webContentLink: String?)

    suspend fun authorize(ctx: Context): AuthorizationResult {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()
        return Identity.getAuthorizationClient(ctx).authorize(request).await()
    }

    private fun call(method: String, url: String, token: String, contentType: String?, body: ByteArray?): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 20_000
        conn.readTimeout = 120_000
        conn.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            conn.doOutput = true
            if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return code to text
    }

    private fun hint(text: String): String = when {
        text.contains("SERVICE_DISABLED", true) || text.contains("accessNotConfigured", true) ->
            "The Google Drive API is not enabled for this app's Google Cloud project."
        text.contains("insufficientPermissions", true) -> "Drive permission was not granted."
        else -> text.take(200)
    }

    suspend fun upload(token: String, name: String, mime: String, bytes: ByteArray): Uploaded = withContext(Dispatchers.IO) {
        val boundary = "ns${System.currentTimeMillis()}"
        val meta = JSONObject().put("name", name).put("mimeType", mime).toString()
        val out = ByteArrayOutputStream()
        out.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n".toByteArray())
        out.write("--$boundary\r\nContent-Type: $mime\r\n\r\n".toByteArray())
        out.write(bytes)
        out.write("\r\n--$boundary--".toByteArray())

        val (code, text) = call(
            "POST",
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,mimeType,webViewLink,webContentLink",
            token, "multipart/related; boundary=$boundary", out.toByteArray()
        )
        if (code !in 200..299) error("Drive upload failed ($code). ${hint(text)}")
        val json = JSONObject(text)
        val id = json.getString("id")

        // Anyone with the link can view, so classmates can open it.
        val (pCode, pText) = call(
            "POST", "https://www.googleapis.com/drive/v3/files/$id/permissions", token,
            "application/json", """{"role":"reader","type":"anyone"}""".toByteArray()
        )
        if (pCode !in 200..299) {
            runCatching { call("DELETE", "https://www.googleapis.com/drive/v3/files/$id", token, null, null) }
            error("Could not share the file ($pCode). ${hint(pText)}")
        }
        Uploaded(
            id = id,
            name = json.optString("name", name),
            mimeType = json.optString("mimeType", mime),
            webViewLink = json.optString("webViewLink", "https://drive.google.com/file/d/$id/view"),
            webContentLink = json.optString("webContentLink").ifBlank { null }
        )
    }

    /** Switch the "anyone with the link" access of a file on or off (used to lock and unlock materials). */
    suspend fun setAnyoneAccess(token: String, fileId: String, open: Boolean) {
        withContext(Dispatchers.IO) {
            val (code, text) = call("GET", "https://www.googleapis.com/drive/v3/files/$fileId/permissions?fields=permissions(id,type)", token, null, null)
            if (code !in 200..299) error("Drive error ($code). ${hint(text)}")
            val arr = JSONObject(text).optJSONArray("permissions") ?: org.json.JSONArray()
            val anyone = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optString("type") == "anyone" }.map { it.getString("id") }
            if (open && anyone.isEmpty()) {
                val (c, t) = call(
                    "POST", "https://www.googleapis.com/drive/v3/files/$fileId/permissions", token,
                    "application/json", """{"role":"reader","type":"anyone"}""".toByteArray()
                )
                if (c !in 200..299) error("Could not open the file ($c). ${hint(t)}")
            }
            if (!open) anyone.forEach { call("DELETE", "https://www.googleapis.com/drive/v3/files/$fileId/permissions/$it", token, null, null) }
        }
    }

    /** Give one Google account read access to a (locked) file, without sending an email. */
    suspend fun grantUser(token: String, fileId: String, email: String) {
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("role", "reader").put("type", "user").put("emailAddress", email).toString().toByteArray()
            val (c, t) = call(
                "POST", "https://www.googleapis.com/drive/v3/files/$fileId/permissions?sendNotificationEmail=false",
                token, "application/json", body
            )
            if (c !in 200..299) error("Could not share with that Google account ($c). ${hint(t)}")
        }
    }

    suspend fun delete(token: String, fileId: String) = withContext(Dispatchers.IO) {
        call("DELETE", "https://www.googleapis.com/drive/v3/files/$fileId", token, null, null)
        Unit
    }
}
