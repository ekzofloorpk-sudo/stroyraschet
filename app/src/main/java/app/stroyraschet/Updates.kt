package app.stroyraschet

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.io.ByteArrayOutputStream
import java.net.URL
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection

internal object Updates {
    private const val repo = "ekzofloorpk-sudo/stroyraschet"
    private val modern get() = Build.VERSION.SDK_INT >= 28
    private val name get() = if (modern) "StroyRaschet.apk" else "StroyRaschet-android8.apk"

    private fun fetch(url: String, limit: Int, out: OutputStream) {
        var current = URL(url)
        repeat(5) {
            require(current.protocol == "https" && current.userInfo == null &&
                current.port in listOf(-1, 443) && current.host in setOf(
                    "api.github.com", "github.com", "release-assets.githubusercontent.com",
                    "objects.githubusercontent.com"))
            val c = current.openConnection() as HttpsURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 10000
                c.readTimeout = 30000
                when (c.responseCode) {
                    301, 302, 303, 307, 308 -> current = URL(current, c.getHeaderField("Location"))
                    200 -> {
                        c.inputStream.use { input ->
                            val buf = ByteArray(16384)
                            var total = 0
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                require(total <= limit)
                                out.write(buf, 0, n)
                            }
                            require(total > 0)
                        }
                        return
                    }
                    else -> throw java.io.IOException()
                }
            } finally { c.disconnect() }
        }
        error("Redirect limit")
    }

    private fun bytes(url: String, limit: Int) =
        ByteArrayOutputStream().apply { fetch(url, limit, this) }.toByteArray()

    fun latest(): Int {
        val json = JSONObject(String(bytes("https://api.github.com/repos/$repo/releases/latest", 524288), Charsets.UTF_8))
        val tag = json.getString("tag_name")
        require(tag.matches(Regex("v[1-9][0-9]*")))
        return tag.drop(1).toInt()
    }

    @Suppress("DEPRECATION")
    fun download(context: Context, version: Int): File {
        require(version > BuildConfig.VERSION_CODE)
        val url = "https://github.com/$repo/releases/download/v$version/$name"
        val dir = File(context.cacheDir, "updates")
        dir.mkdirs()
        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000 }
            ?.forEach { it.delete() }
        val file = File.createTempFile("verified", ".apk", dir)
        try {
            val cert = context.resources.openRawResource(R.raw.release_cert).use {
                CertificateFactory.getInstance("X.509").generateCertificate(it)
            }
            val signature = bytes("$url.sig", 1024)
            file.outputStream().use { fetch(url, 64 * 1024 * 1024, it) }
            if (!UpdateProof.verify(file, signature, cert))
                throw SecurityException("Подпись обновления недействительна. Установка отменена.")
            val flags = if (modern) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val apk = context.packageManager.getPackageArchiveInfo(file.path, flags)
                ?: throw SecurityException("Повреждённый или несовместимый APK")
            val signers = if (modern) apk.signingInfo?.apkContentsSigners else apk.signatures
            val code = if (modern) apk.longVersionCode else apk.versionCode.toLong()
            if (apk.packageName != context.packageName || code != version.toLong())
                throw SecurityException("Неверное приложение или версия APK")
            if (signers?.singleOrNull()?.toByteArray()?.contentEquals(cert.encoded) != true)
                throw SecurityException("Сертификат APK не совпадает. Установка отменена.")
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }
}
