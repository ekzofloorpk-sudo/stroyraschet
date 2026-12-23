package app.stroyraschet

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider

class MainActivity : AppCompatActivity() {
    private lateinit var web: WebView

    private val icons = mapOf("neon" to "IconNeon", "3d" to "Icon3d", "keys" to "IconKeys", "glass" to "IconGlass",
        "crystalNight" to "IconCrystalNight", "crystalDay" to "IconCrystalDay")

    private fun component(key: String) =
        android.content.ComponentName(this, "app.stroyraschet.${icons[key]}")

    // Мост между страницей и приложением: номер версии и ручная проверка обновления
    private var pendingBackup: String? = null
    private val saveData = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val text = pendingBackup
        pendingBackup = null
        if (uri != null) runCatching {
            requireNotNull(contentResolver.openOutputStream(uri, "wt")).use {
                it.write(requireNotNull(text).toByteArray())
            }
            message("История и настройки сохранены")
        }.onFailure { message("Не удалось сохранить данные") }
    }

    private val loadData = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) runCatching {
            val text = requireNotNull(contentResolver.openInputStream(uri)).bufferedReader().use {
                val buf = CharArray(262145)
                var n = 0
                while (n < buf.size) {
                    val count = it.read(buf, n, buf.size - n)
                    if (count < 0) break
                    n += count
                }
                require(n < buf.size)
                String(buf, 0, n)
            }
            val data = org.json.JSONObject(text)
            require(data.getString("icon") in icons)
            val json = org.json.JSONObject.quote(data.toString())
            AlertDialog.Builder(this).setTitle("Заменить историю и настройки?")
                .setPositiveButton("Восстановить") { _, _ ->
                    web.evaluateJavascript("restoreBackup(JSON.parse($json))") {
                        message(if (it == "true") "Данные восстановлены" else "Ошибка формата копии")
                    }
                }.setNegativeButton("Отмена", null).show()
        }.onFailure { message("Не удалось прочитать копию") }
    }

    inner class Bridge {
        @JavascriptInterface
        fun backup(text: String) {
            runOnUiThread {
                if (text.length > 262144) message("Копия слишком большая")
                else {
                    pendingBackup = text
                    saveData.launch("calculator.json")
                }
            }
        }

        @JavascriptInterface
        fun restore() {
            runOnUiThread { loadData.launch(arrayOf("application/json", "text/plain")) }
        }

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
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
        }
        web.addJavascriptInterface(Bridge(), "Android")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) = true
        }
        web.loadUrl("file:///android_asset/index.html")
        checkUpdate(false)
    }

    // ---- Автообновление через GitHub Releases ----

    private val updating = java.util.concurrent.atomic.AtomicBoolean()

    private fun checkUpdate(manual: Boolean) {
        if (!updating.compareAndSet(false, true)) return
        Thread {
            val result = runCatching { Updates.latest() }
            runOnUiThread {
                updating.set(false)
                if (isFinishing || isDestroyed) return@runOnUiThread
                val version = result.getOrNull()
                when {
                    version == null -> {
                        if (manual) message("Не удалось проверить обновление. Проверьте сеть и данные релиза.")
                    }
                    version > BuildConfig.VERSION_CODE -> AlertDialog.Builder(this)
                        .setTitle("Доступно обновление")
                        .setMessage("Вышла версия $version. Скачать и проверить подпись?")
                        .setPositiveButton("Обновить") { _, _ -> startUpdate(version) }
                        .setNegativeButton("Позже", null).show()
                    manual -> message("У вас последняя версия")
                }
            }
        }.start()
    }

    private fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun startUpdate(version: Int) {
        if (!packageManager.canRequestPackageInstalls()) {
            message("Разрешите установку и повторите проверку через меню оформления")
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }.onFailure { message("Откройте настройки установки приложений вручную") }
            return
        }
        if (!updating.compareAndSet(false, true)) return
        message("Скачиваю и проверяю обновление…")
        Thread {
            val result = runCatching { Updates.download(this, version) }
            runOnUiThread {
                updating.set(false)
                if (isFinishing || isDestroyed) return@runOnUiThread
                val file = result.getOrNull()
                if (file == null) {
                    message(when (val error = result.exceptionOrNull()) {
                        is java.io.IOException -> "Ошибка загрузки. Проверьте сеть и место на устройстве."
                        is SecurityException -> error.message ?: "Проверка обновления не пройдена"
                        else -> "Не удалось проверить APK. Установка отменена."
                    })
                    return@runOnUiThread
                }
                runCatching {
                    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                    startActivity(Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    })
                }.onFailure { message("Не удалось открыть установщик Android") }
            }
        }.start()
    }
}
