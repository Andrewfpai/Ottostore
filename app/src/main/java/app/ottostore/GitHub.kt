package app.ottostore

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** What the newest GitHub release of an app offers, read from its `app.json`. */
data class Release(
    val packageName: String,
    val name: String,
    val versionCode: Long,
    val versionName: String,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String,
    val minSdk: Int,
    val notes: String,
    val publishedAt: String,
)

sealed interface Latest {
    data class Found(val release: Release) : Latest
    /** No release yet (or the repo isn't public yet). Not an error. */
    data object NotPublished : Latest
}

/** An error with a message that can be shown to the user as is. */
class FriendlyException(message: String) : Exception(message)

/**
 * Reads releases with plain HttpURLConnection and org.json.
 *
 * The releases/latest answer is cached with its ETag, so repeat checks send If-None-Match and
 * get a 304, which GitHub doesn't count against the 60-requests-an-hour limit.
 */
object GitHub {
    private const val UA = "Ottostore-app"

    suspend fun latest(context: Context, repo: String): Latest = withContext(Dispatchers.IO) {
        val cache = context.getSharedPreferences("github_cache", Context.MODE_PRIVATE)
        val etag = cache.getString("etag:$repo", null)
        val cachedBody = cache.getString("body:$repo", null)

        val fresh: String? = try { friendly {
            val conn = open(URL("https://api.github.com/repos/$repo/releases/latest"))
            try {
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                if (etag != null && cachedBody != null) conn.setRequestProperty("If-None-Match", etag)
                when (val code = conn.responseCode) {
                    200 -> {
                        val text = conn.inputStream.bufferedReader().use { it.readText() }
                        cache.edit()
                            .putString("etag:$repo", conn.getHeaderField("ETag"))
                            .putString("body:$repo", text)
                            .apply()
                        text
                    }
                    304 -> cachedBody!!
                    404 -> {
                        cache.edit().remove("etag:$repo").remove("body:$repo").apply()
                        null
                    }
                    403, 429 -> throw FriendlyException("GitHub asked Ottostore to slow down. Try again in a little while.")
                    else -> throw FriendlyException("GitHub answered with an error ($code). Try again later.")
                }
            } finally {
                conn.disconnect()
            }
        } } catch (e: FriendlyException) {
            // Rate-limited or offline: keep showing the last answer we had, if any.
            cachedBody ?: throw e
        }
        val body = fresh ?: return@withContext Latest.NotPublished

        val rel = JSONObject(body)
        val assets = rel.optJSONArray("assets")
        var appJsonUrl: String? = null
        val assetByName = HashMap<String, Pair<String, Long>>()
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.optString("name")
            val url = a.optString("browser_download_url")
            if (name == "app.json") appJsonUrl = url
            assetByName[name] = url to a.optLong("size")
        }
        // A release made by hand without app.json isn't something Ottostore can install.
        val jsonUrl = appJsonUrl ?: return@withContext Latest.NotPublished

        // app.json never changes inside a release, so keep it per release id.
        val releaseId = rel.optLong("id")
        val jsonKey = "appjson:$repo:$releaseId"
        val appJsonText = cache.getString(jsonKey, null) ?: friendly {
            String(fetchBytes(jsonUrl), Charsets.UTF_8)
        }.also { text ->
            val edit = cache.edit()
            cache.all.keys.filter { it.startsWith("appjson:$repo:") }.forEach { edit.remove(it) }
            edit.putString(jsonKey, text).apply()
        }

        val j = JSONObject(appJsonText)
        val apkName = j.getString("apk")
        val apk = assetByName[apkName]
            ?: throw FriendlyException("The newest release is missing its APK file.")
        Latest.Found(
            Release(
                packageName = j.getString("packageName"),
                name = j.optString("name"),
                versionCode = j.getLong("versionCode"),
                versionName = j.getString("versionName"),
                apkName = apkName,
                apkUrl = apk.first,
                apkSize = apk.second,
                sha256 = j.getString("sha256").lowercase(),
                minSdk = j.optInt("minSdk", 21),
                notes = j.optString("notes"),
                publishedAt = rel.optString("published_at"),
            )
        )
    }

    /**
     * Downloads [url] to [dest], following redirects by hand (GitHub sends asset downloads on
     * to another host, which HttpURLConnection won't always follow). Returns the file's sha256.
     */
    suspend fun download(url: String, dest: File, onProgress: (read: Long, total: Long) -> Unit): String =
        withContext(Dispatchers.IO) {
            friendly {
                val conn = openFollowingRedirects(url)
                try {
                    val total = conn.contentLengthLong
                    val digest = MessageDigest.getInstance("SHA-256")
                    dest.parentFile?.mkdirs()
                    conn.inputStream.use { input ->
                        dest.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var read = 0L
                            var lastReport = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                read += n
                                if (read - lastReport > 128 * 1024 || read == total) {
                                    lastReport = read
                                    onProgress(read, total)
                                }
                            }
                            onProgress(read, total)
                        }
                    }
                    digest.digest().joinToString("") { "%02x".format(it) }
                } finally {
                    conn.disconnect()
                }
            }
        }

    private fun fetchBytes(url: String): ByteArray {
        val conn = openFollowingRedirects(url)
        try {
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    private fun openFollowingRedirects(start: String): HttpURLConnection {
        var url = URL(start)
        repeat(10) {
            if (url.protocol != "https") throw FriendlyException("The download address isn't secure, so Ottostore stopped.")
            val conn = open(url)
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw FriendlyException("The download moved without saying where.")
                url = URL(url, location)
                return@repeat
            }
            if (code != 200) {
                conn.disconnect()
                if (code == 403 || code == 429) throw FriendlyException("GitHub asked Ottostore to slow down. Try again in a little while.")
                throw FriendlyException("The download failed ($code). Try again later.")
            }
            return conn
        }
        throw FriendlyException("The download was redirected too many times.")
    }

    private fun open(url: URL): HttpURLConnection = (url.openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = 15_000
        readTimeout = 30_000
        useCaches = false
        setRequestProperty("User-Agent", UA)
    }

    private inline fun <T> friendly(block: () -> T): T = try {
        block()
    } catch (e: FriendlyException) {
        throw e
    } catch (e: UnknownHostException) {
        throw FriendlyException("No connection. Check your internet and try again.")
    } catch (e: SocketTimeoutException) {
        throw FriendlyException("The connection timed out. Try again.")
    } catch (e: IOException) {
        throw FriendlyException("The connection dropped. Try again.")
    }
}
