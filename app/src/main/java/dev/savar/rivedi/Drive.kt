package dev.savar.rivedi

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Voice memos in the user's own Google Drive, in Rivedi's hidden app folder (scope drive.appdata: only Rivedi can see
 * or read those files, and they count against the user's own Drive storage, never the developer's).
 *
 * Memos are matched by file name, which is already unique (a UUID) and already synced with the journal text, so
 * nothing new goes into the journal. A sync uploads memos that aren't in Drive yet, deletes the ones removed here,
 * and clears out files no watch has referred to for a week. Other phones download a memo the first time it plays.
 *
 * Needs a Google Cloud project with the Drive API on and an Android OAuth client for dev.savar.rivedi with the
 * release key's SHA-1; without it Google answers DEVELOPER_ERROR and [error] says so.
 */
object Drive {
    private const val APPDATA = "https://www.googleapis.com/auth/drive.appdata"
    private const val EMAIL = "email"
    private const val API = "https://www.googleapis.com/drive/v3"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    private const val ORPHAN_MS = 7L * 24 * 3600 * 1000

    var on by mutableStateOf(false)
        private set
    var email by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var lastSync by mutableLongStateOf(0L)
        private set
    /** Memos of this journal that are safely in Drive. */
    var inDrive by mutableIntStateOf(0)
        private set
    /**
     * Google wants the user to approve again. While the Cloud project is in Testing, Google ends every approval
     * after 7 days; memos wait on the phone until a tap on Reconnect in Settings.
     */
    var needsConsent by mutableStateOf(false)
        private set
    /** The memo file being downloaded for playback. */
    var downloading by mutableStateOf<String?>(null)
        private set

    private var app: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("drive", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        app = ctx.applicationContext
        val p = prefs(ctx)
        on = p.getBoolean("on", false)
        email = p.getString("email", "") ?: ""
        lastSync = p.getLong("lastSync", 0)
        inDrive = p.getInt("inDrive", 0)
    }

    // ---------- access ----------

    private fun request(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(APPDATA), Scope(EMAIL))).build()

    /** What [connect] needs next: a Google consent screen to show, or nothing (it's done, or it failed). */
    sealed interface Step {
        data class Consent(val intent: PendingIntent) : Step
        data object Done : Step
        data class Failed(val message: String) : Step
    }

    /** First step of turning it on, from Settings. Shows Google's account picker and consent when needed. */
    suspend fun connect(ctx: Context): Step = try {
        val r = Identity.getAuthorizationClient(ctx).authorize(request()).await()
        if (r.hasResolution()) Step.Consent(r.pendingIntent!!) else finish(ctx, r)
    } catch (e: Exception) {
        Step.Failed(describe(e))
    }

    /** After the consent screen. */
    suspend fun connected(ctx: Context, data: Intent?): Step = try {
        finish(ctx, Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data))
    } catch (e: Exception) {
        Step.Failed(describe(e))
    }

    private suspend fun finish(ctx: Context, r: AuthorizationResult): Step {
        val token = r.accessToken ?: return Step.Failed("Google didn't grant access")
        val mail = withContext(Dispatchers.IO) {
            runCatching { JSONObject(Http.get("https://www.googleapis.com/oauth2/v3/userinfo", auth(token))).optString("email") }.getOrDefault("")
        }
        on = true
        email = mail
        error = null
        needsConsent = false
        prefs(ctx).edit().putBoolean("on", true).putString("email", mail).apply()
        syncSoon(ctx)
        return Step.Done
    }

    /** Stops syncing. What's already in Drive stays there (and still plays on other phones that have it on). */
    fun disconnect(ctx: Context) {
        on = false
        error = null
        needsConsent = false
        prefs(ctx).edit().putBoolean("on", false).apply()
    }

    /** A fresh token without any UI, or null (and [error] set) when Google wants the user back in Settings. */
    private suspend fun token(ctx: Context): String? = try {
        val r = Identity.getAuthorizationClient(ctx).authorize(request()).await()
        if (r.hasResolution()) {
            needsConsent = true
            error = null
            null
        } else {
            r.accessToken
        }
    } catch (e: Exception) {
        error = describe(e)
        null
    }

    private fun describe(e: Exception): String = when {
        e is ApiException && e.statusCode == 10 -> "Rivedi isn't registered in your Google Cloud project yet (Android client)"
        e is ApiException && e.statusCode == 16 -> "Cancelled"
        e is ApiException && e.statusCode == 7 -> "No connection"
        e is HttpStatusException && e.code == 403 && "accessNotConfigured" in e.body -> "The Drive API isn't turned on in the Cloud project"
        else -> describeLookup(e)
    }

    private fun auth(token: String) = mapOf("Authorization" to "Bearer $token")

    // ---------- sync ----------

    /** Uploads and clean-up in the background. Safe to call often: runs one at a time. */
    fun syncSoon(ctx: Context? = app) {
        val c = ctx?.applicationContext ?: return
        if (!on) return
        scope.launch {
            if (lock.isLocked) return@launch
            lock.withLock {
                busy = true
                try {
                    syncNow(c)
                } catch (e: Exception) {
                    error = describe(e)
                } finally {
                    busy = false
                }
            }
        }
    }

    /** A memo removed on this phone: its copy in Drive goes at the next sync. */
    fun forget(names: Collection<String>) {
        val c = app ?: return
        if (names.isEmpty()) return
        val p = prefs(c)
        p.edit().putStringSet("gone", (p.getStringSet("gone", emptySet()) ?: emptySet()) + names).apply()
        syncSoon(c)
    }

    private data class Remote(val id: String, val name: String, val created: Long)

    private suspend fun syncNow(ctx: Context) {
        val token = token(ctx) ?: return
        val p = prefs(ctx)
        var remote = list(token)

        // Deleted here.
        val gone = p.getStringSet("gone", emptySet()) ?: emptySet()
        gone.forEach { name -> remote[name]?.let { delete(token, it.id) } }
        if (gone.isNotEmpty()) p.edit().putStringSet("gone", emptySet()).apply()
        remote = remote - gone

        // New here.
        val referenced = Store.watches.filter { !it.deleted }.flatMap { it.memos }.map { it.file }.toSet()
        val dir = Store.memoDir(ctx)
        val uploaded = mutableSetOf<String>()
        referenced.filter { it !in remote }.forEach { name ->
            val f = File(dir, name)
            if (f.isFile && f.length() > 0) {
                upload(token, f)
                uploaded += name
            }
        }

        // Nobody's memo for a week (deleted on another phone, or a whole watch deleted): tidy up.
        val now = System.currentTimeMillis()
        remote.values.filter { it.name !in referenced && now - it.created > ORPHAN_MS }.forEach { delete(token, it.id) }

        inDrive = referenced.count { it in remote || it in uploaded }
        lastSync = now
        error = null
        p.edit().putLong("lastSync", now).putInt("inDrive", inDrive).apply()
    }

    /** Downloads a memo recorded on another phone, for playing. */
    suspend fun fetch(ctx: Context, m: Memo): Boolean {
        if (!on) return false
        downloading = m.file
        try {
            return withContext(Dispatchers.IO) {
                val token = token(ctx) ?: return@withContext false
                val q = URLEncoder.encode("name = '${m.file.replace("'", "\\'")}'", "UTF-8")
                val o = JSONObject(Http.get("$API/files?spaces=appDataFolder&q=$q&fields=files(id)", auth(token)))
                val id = o.optJSONArray("files")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
                if (id == null) {
                    error = "That memo isn't in Drive yet: sync the phone it was recorded on"
                    return@withContext false
                }
                val dest = Store.memoFile(ctx, m)
                val tmp = File(dest.parentFile, dest.name + ".part")
                val c = open("$API/files/$id?alt=media", token)
                try {
                    if (c.responseCode != 200) throw HttpStatusException(c.responseCode)
                    c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                } finally {
                    c.disconnect()
                }
                tmp.renameTo(dest)
            }
        } catch (e: Exception) {
            error = describe(e)
            return false
        } finally {
            downloading = null
        }
    }

    private fun list(token: String): Map<String, Remote> {
        val out = HashMap<String, Remote>()
        var page = ""
        do {
            val url = "$API/files?spaces=appDataFolder&pageSize=1000&fields=nextPageToken,files(id,name,createdTime)" +
                if (page.isNotBlank()) "&pageToken=" + URLEncoder.encode(page, "UTF-8") else ""
            val o = JSONObject(Http.get(url, auth(token)))
            o.optJSONArray("files").mapObjects { f ->
                val created = runCatching { Instant.parse(f.optString("createdTime")).toEpochMilli() }.getOrDefault(0L)
                Remote(f.getString("id"), f.optString("name"), created)
            }.forEach { out[it.name] = it }
            page = o.optString("nextPageToken")
        } while (page.isNotBlank())
        return out
    }

    private fun delete(token: String, id: String) {
        runCatching { Http.send("DELETE", "$API/files/$id", null, auth(token)) }
            .onFailure { if (it !is HttpStatusException || it.code != 404) throw it }
    }

    /** One multipart request: the name and folder, then the audio. */
    private fun upload(token: String, f: File) {
        val boundary = "rivedi" + System.nanoTime()
        val meta = JSONObject().put("name", f.name).put("parents", org.json.JSONArray().put("appDataFolder")).toString()
        val mime = if (f.extension == "ogg") "audio/ogg" else "audio/mp4"
        val head = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: $mime\r\n\r\n"
        val tail = "\r\n--$boundary--\r\n"
        val c = open("$UPLOAD/files?uploadType=multipart&fields=id", token, "POST")
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            c.setFixedLengthStreamingMode(head.toByteArray().size + f.length() + tail.toByteArray().size)
            c.outputStream.use { out ->
                out.write(head.toByteArray())
                f.inputStream().use { it.copyTo(out) }
                out.write(tail.toByteArray())
            }
            if (c.responseCode !in 200..299) {
                throw HttpStatusException(c.responseCode, c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
            }
        } finally {
            c.disconnect()
        }
    }

    private fun open(url: String, token: String, method: String = "GET"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            requestMethod = method
            setRequestProperty("Authorization", "Bearer $token")
        }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
        addOnCanceledListener { c.cancel() }
    }

    /** Screenshot tests. */
    internal fun seed(on: Boolean, email: String = "", inDrive: Int = 0, lastSync: Long = 0) {
        this.on = on
        this.email = email
        this.inDrive = inDrive
        this.lastSync = lastSync
        error = null
    }
}
