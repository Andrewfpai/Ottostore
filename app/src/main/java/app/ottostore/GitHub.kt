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
    /** [stale] is set when this check failed and [release] is the last answer Ottostore had. */
    data class Found(val release: Release, val stale: String? = null) : Latest
    /** No release yet (or the repo isn't public yet). Not an error. */
    data object NotPublished : Latest
}

/** An error with a message that can be shown to the user as is. */
class FriendlyException(message: String) : Exception(message)

/**
 * Reads each app's newest release straight from GitHub's download links, with plain
 * HttpURLConnection and org.json.
 *
 * `github.com/<repo>/releases/latest/download/app.json` always points at the newest release's
 * app.json. Unlike api.github.com (60 requests an hour per internet address, shared by everyone
 * behind the same VPN or Wi-Fi), these download links have no such limit.
 */
object GitHub {
    private const val UA = "Ottostore-app"

    suspend fun latest(context: Context, repo: String): Latest = withContext(Dispatchers.IO) {
        val cache = context.getSharedPreferences("github_cache", Context.MODE_PRIVATE)
        val key = "release:$repo"
        try {
            val release = friendly { fetchLatest(repo) }
            if (release == null) {
                cache.edit().remove(key).apply()
                Latest.NotPublished
            } else {
                cache.edit().putString(key, toJson(release)).apply()
                Latest.Found(release)
            }
        } catch (e: FriendlyException) {
            // Offline or GitHub refused: show the last answer, but say that this check failed.
            val cached = cache.getString(key, null)?.let { runCatching { fromJson(it) }.getOrNull() }
            if (cached != null) Latest.Found(cached, stale = e.message) else throw e
        }
    }

    /** The newest release, or null if the repo has no release with an app.json yet. */
    private fun fetchLatest(repo: String): Release? {
        val hops = mutableListOf<URL>()
        val conn = openFollowingRedirects("https://github.com/$repo/releases/latest/download/app.json", hops)
            ?: return null
        val text = try {
            conn.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
        val j = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw FriendlyException("The newest release's app.json couldn't be read.")
        }
        val apkName = j.getString("apk")
        val versionName = j.getString("versionName")
        // GitHub first redirects .../latest/download/app.json to .../download/<tag>/app.json;
        // the APK sits next to it.
        val tagged = hops.firstOrNull { it.host == "github.com" && "/releases/download/" in it.path }
        val apkUrl = if (tagged != null) URL(tagged, apkName).toString()
        else "https://github.com/$repo/releases/download/v$versionName/$apkName"
        val (size, published) = headInfo(apkUrl)
        return Release(
            packageName = j.getString("packageName"),
            name = j.optString("name"),
            versionCode = j.getLong("versionCode"),
            versionName = versionName,
            apkName = apkName,
            apkUrl = apkUrl,
            apkSize = size,
            sha256 = j.getString("sha256").lowercase(),
            minSdk = j.optInt("minSdk", 21),
            notes = j.optString("notes"),
            publishedAt = published,
        )
    }

    /** The APK's size and upload time, for the screen. Best effort: (0, "") if GitHub won't say. */
    private fun headInfo(url: String): Pair<Long, String> = try {
        val conn = openFollowingRedirects(url, method = "HEAD")
        try {
            val size = conn?.contentLengthLong?.takeIf { it > 0 } ?: 0L
            val modified = conn?.lastModified?.takeIf { it > 0 }
                ?.let { java.time.Instant.ofEpochMilli(it).toString() } ?: ""
            size to modified
        } finally {
            conn?.disconnect()
        }
    } catch (e: Exception) {
        0L to ""
    }

    private fun toJson(r: Release): String = JSONObject()
        .put("packageName", r.packageName).put("name", r.name).put("versionCode", r.versionCode)
        .put("versionName", r.versionName).put("apkName", r.apkName).put("apkUrl", r.apkUrl)
        .put("apkSize", r.apkSize).put("sha256", r.sha256).put("minSdk", r.minSdk)
        .put("notes", r.notes).put("publishedAt", r.publishedAt).toString()

    private fun fromJson(s: String): Release = JSONObject(s).let { j ->
        Release(
            packageName = j.getString("packageName"), name = j.optString("name"),
            versionCode = j.getLong("versionCode"), versionName = j.getString("versionName"),
            apkName = j.getString("apkName"), apkUrl = j.getString("apkUrl"), apkSize = j.optLong("apkSize"),
            sha256 = j.getString("sha256"), minSdk = j.optInt("minSdk", 21), notes = j.optString("notes"),
            publishedAt = j.optString("publishedAt"),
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
                    ?: throw FriendlyException("The file isn't on GitHub anymore. Check again for updates.")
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

    /**
     * Opens [start], following redirects by hand (GitHub sends downloads on to another host,
     * which HttpURLConnection won't always follow). Every address visited goes into [hops].
     * Returns null for 404.
     */
    private fun openFollowingRedirects(
        start: String,
        hops: MutableList<URL> = mutableListOf(),
        method: String = "GET",
    ): HttpURLConnection? {
        var url = URL(start)
        repeat(10) {
            if (url.protocol != "https") throw FriendlyException("The download address isn't secure, so Ottostore stopped.")
            hops += url
            val conn = open(url)
            conn.requestMethod = method
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw FriendlyException("The download moved without saying where.")
                url = URL(url, location)
                return@repeat
            }
            if (code == 404) {
                conn.disconnect()
                return null
            }
            if (code != 200) {
                conn.disconnect()
                if (code == 403 || code == 429) throw FriendlyException("GitHub asked Ottostore to slow down. Try again in a little while.")
                throw FriendlyException("GitHub answered with an error ($code). Try again later.")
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
