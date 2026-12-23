package app.stroyraschet

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private val latestUrl =
        "https://api.github.com/repos/ekzofloorpk-sudo/stroyraschet/releases/latest"

    private val icons = mapOf("neon" to "IconNeon", "3d" to "Icon3d", "keys" to "IconKeys", "glass" to "IconGlass",
        "crystalNight" to "IconCrystalNight", "crystalDay" to "IconCrystalDay")

    private fun component(key: String) =
        android.content.ComponentName(this, "app.stroyraschet.${icons[key]}")

    // Мост между страницей и приложением: номер версии и ручная проверка обновления
    inner class Bridge {
        @JavascriptInterface
        fun version(): String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

        @JavascriptInterface
        fun check() {
            checkUpdate(true)
        }

        // Текущая иконка: "neon", "3d" или "keys"
        @JavascriptInterface
        fun icon(): String {
            return icons.keys.firstOrNull {
                packageManager.getComponentEnabledSetting(component(it)) ==
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: "neon"
        }

        // Переключает иконку приложения: сначала включаем новую, затем выключаем остальные
        @JavascriptInterface
        fun setIcon(kind: String) {
            if (kind !in icons) return
            runOnUiThread {
                for (key in listOf(kind) + icons.keys.filter { it != kind }) {
                    packageManager.setComponentEnabledSetting(
                        component(key),
                        if (key == kind) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        android.content.pm.PackageManager.DONT_KILL_APP
                    )
                }
                Toast.makeText(this@MainActivity, "Иконка сменится через несколько секунд", Toast.LENGTH_LONG).show()
            }
        }

        // Выбранный стиль хранится в настройках приложения
        @JavascriptInterface
        fun style(): String =
            getSharedPreferences("app", Context.MODE_PRIVATE).getString("style", "") ?: ""

        @JavascriptInterface
        fun saveStyle(value: String) {
            getSharedPreferences("app", Context.MODE_PRIVATE).edit().putString("style", value).commit()
        }

        // Красит строку статуса и нижнюю панель под стиль оформления
        @JavascriptInterface
        fun bars(color: String, light: Boolean) {
            runOnUiThread {
                try {
                    val c = android.graphics.Color.parseColor(color)
                    window.statusBarColor = c
                    window.navigationBarColor = c
                    val ctl = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                    ctl.isAppearanceLightStatusBars = light
                    ctl.isAppearanceLightNavigationBars = light
                    web.setBackgroundColor(c)
                } catch (e: Exception) {
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            textZoom = 100
        }
        web.addJavascriptInterface(Bridge(), "Android")
        web.webViewClient = WebViewClient()
        web.loadUrl("file:///android_asset/index.html")
        checkUpdate(false)
    }

    // ---- Автообновление через GitHub Releases ----

    private fun checkUpdate(manual: Boolean) {
        Thread {
            val info = try { fetchLatest() } catch (e: Exception) { null }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (info != null && info.first > BuildConfig.VERSION_CODE) {
                    askUpdate(info.first, info.second)
                } else if (manual) {
                    val msg = if (info == null) "Не удалось проверить обновление" else "У вас последняя версия"
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun fetchLatest(): Pair<Int, String>? {
        val c = URL(latestUrl).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        if (c.responseCode != 200) return null
        val j = JSONObject(c.inputStream.bufferedReader().readText())
        val ver = j.getString("tag_name").trimStart('v', 'V').toIntOrNull() ?: return null
        val assets = j.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.getString("name").endsWith(".apk")) {
                return Pair(ver, a.getString("browser_download_url"))
            }
        }
        return null
    }

    private fun askUpdate(remote: Int, url: String) {
        AlertDialog.Builder(this)
            .setTitle("Доступно обновление")
            .setMessage("Вышла новая версия ($remote), у вас ${BuildConfig.VERSION_CODE}. Скачать и установить?")
            .setPositiveButton("Обновить") { _, _ -> startUpdate(url) }
            .setNegativeButton("Позже", null)
            .show()
    }

    private fun startUpdate(url: String) {
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Разрешите установку из этого приложения и нажмите «Обновить» снова", Toast.LENGTH_LONG).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
            )
            return
        }
        val dir = getExternalFilesDir(null) ?: filesDir
        val file = File(dir, "update.apk")
        if (file.exists()) file.delete()
        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle("Калькулятор Pro+")
            .setDestinationUri(Uri.fromFile(file))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        val id = dm.enqueue(req)
        Toast.makeText(this, "Скачиваю обновление…", Toast.LENGTH_SHORT).show()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) == id) {
                    unregisterReceiver(this)
                    install(file)
                }
            }
        }
        ContextCompat.registerReceiver(
            this, receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    private fun install(file: File) {
        if (!file.exists() || file.length() == 0L) {
            Toast.makeText(this, "Не удалось скачать обновление", Toast.LENGTH_LONG).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }
}
