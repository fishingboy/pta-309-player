package io.github.fishingboy.pta309player

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.AssetManager
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

/** manifest 裡的一個元件，以及它的 intent filter 列出的 action。 */
class ManifestComponent(
    val type: String,
    val name: String,
    val exported: String?,
    val permission: String?,
) {
    val actions = ArrayList<String>()
}

class PackageReport(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val sourceDir: String,
    val versionName: String?,
    /** 解析失敗時是 null，原因在 [error]。 */
    val components: List<ManifestComponent>?,
    val error: String?,
) {
    /** 套件名稱或顯示名稱看起來和藍牙、音樂有關。 */
    val isRelated: Boolean get() = ManifestScanner.isRelated(packageName) || ManifestScanner.isRelated(label)

    /** 看起來就是藍牙程式，值得把 APK 複製出來分析。 */
    val isBluetooth: Boolean
        get() {
            val text = "$packageName $label".lowercase(Locale.ROOT)
            return BLUETOOTH_KEYWORDS.any { it in text }
        }

    private companion object {
        val BLUETOOTH_KEYWORDS = listOf("bluetooth", "blue", "bt", "a2dp", "avrcp", "藍", "蓝")
    }
}

/**
 * 讀出車機上每個程式的 manifest，找出它們接收哪些廣播、開放哪些服務。
 *
 * 系統沒有 API 能查別的程式的 intent filter，所以直接解析各個 APK 裡的
 * AndroidManifest.xml。要找的是車機廠商的藍牙程式留了什麼對外的介面。
 * 會讀很多檔案，要在背景執行緒呼叫。
 */
object ManifestScanner {

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    private val COMPONENT_TAGS = setOf("activity", "activity-alias", "service", "receiver", "provider")

    private val RELATED_KEYWORDS = listOf(
        "bluetooth", "blue", "bt", "a2dp", "avrcp", "music", "audio", "media", "player",
        "song", "track", "id3", "藍", "蓝", "音樂", "音乐",
    )

    fun isRelated(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        return RELATED_KEYWORDS.any { it in lower }
    }

    fun scan(context: Context): List<PackageReport> {
        val pm = context.packageManager
        return pm.getInstalledPackages(0).map { info ->
            val app = info.applicationInfo
            val sourceDir = app?.sourceDir.orEmpty()
            var components: List<ManifestComponent>? = null
            var error: String? = null
            try {
                components = parse(sourceDir)
            } catch (e: Exception) {
                val cause = (e as? java.lang.reflect.InvocationTargetException)?.targetException ?: e
                error = "${cause.javaClass.simpleName}: ${cause.message}"
            }
            PackageReport(
                packageName = info.packageName,
                label = app?.let { pm.getApplicationLabel(it).toString() }.orEmpty(),
                isSystem = app != null && (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                sourceDir = sourceDir,
                versionName = info.versionName,
                components = components,
                error = error,
            )
        }.sortedBy { it.packageName }
    }

    private fun parse(apkPath: String): List<ManifestComponent> {
        // AssetManager 的建構子與 addAssetPath 是隱藏 API，4.2.2 可以用反射呼叫。
        // 另開一個只裝這個 APK 的 AssetManager，才不會讀到系統框架自己的 manifest。
        val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
        try {
            val cookie = AssetManager::class.java
                .getMethod("addAssetPath", String::class.java)
                .invoke(assets, apkPath) as Int
            if (cookie == 0) throw IllegalStateException("addAssetPath 失敗")

            val parser = assets.openXmlResourceParser(cookie, "AndroidManifest.xml")
            try {
                val components = ArrayList<ManifestComponent>()
                var current: ManifestComponent? = null
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        val tag = parser.name
                        if (tag in COMPONENT_TAGS) {
                            val component = ManifestComponent(
                                type = tag,
                                name = parser.getAttributeValue(ANDROID_NS, "name") ?: "?",
                                exported = parser.getAttributeValue(ANDROID_NS, "exported"),
                                permission = parser.getAttributeValue(ANDROID_NS, "permission"),
                            )
                            components += component
                            current = component
                        } else if (tag == "action") {
                            parser.getAttributeValue(ANDROID_NS, "name")?.let { current?.actions?.add(it) }
                        }
                    } else if (event == XmlPullParser.END_TAG && parser.name in COMPONENT_TAGS) {
                        current = null
                    }
                    event = parser.next()
                }
                return components
            } finally {
                parser.close()
            }
        } finally {
            assets.close()
        }
    }
}
