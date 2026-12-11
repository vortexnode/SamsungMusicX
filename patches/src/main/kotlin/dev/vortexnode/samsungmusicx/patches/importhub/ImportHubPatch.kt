package dev.vortexnode.samsungmusicx.patches.importhub

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import dev.vortexnode.samsungmusicx.patches.shared.STOCK_PACKAGE_NAME
import dev.vortexnode.samsungmusicx.patches.shared.TARGET_VERSION
import org.w3c.dom.Document
import org.w3c.dom.Element

private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
private const val MANAGE_PLAYLISTS_FRAGMENT = "Lcom/samsung/android/app/music/settings/manageplaylist/P;"
private const val EXTENSION_BRIDGE = "Ldev/vortexnode/samsungmusicx/extension/ImportHubBridge;"
private const val IMPORT_HUB_ACTIVITY = "dev.vortexnode.samsungmusicx.extension.ImportHubActivity"
private const val PREF_KEY = "samsungmusicx_import_hub"

private val importHubResourcePatch = resourcePatch(
    description = "Adds SamsungMusicX Import Hub entry to Manage playlists and registers ImportHubActivity.",
) {
    execute {
        document("res/values/strings.xml").use { doc ->
            upsertString(doc, "samsungmusicx_import_hub_title", "SamsungMusicX Import Hub")
            upsertString(
                doc,
                "samsungmusicx_import_hub_summary",
                "Import playlists, favorites, albums, or queue (M3U, M3U8, CSV, JSON, SMPL, TXT)",
            )
        }

        runCatching {
            document("res/values-ru/strings.xml").use { doc ->
                upsertString(doc, "samsungmusicx_import_hub_title", "Импорт SamsungMusicX")
                upsertString(
                    doc,
                    "samsungmusicx_import_hub_summary",
                    "Импорт плейлистов, избранного, альбомов или очереди (M3U, M3U8, CSV, JSON, SMPL, TXT)",
                )
            }
        }

        document("res/cR.xml").use { doc ->
            val root = doc.documentElement
            if (!hasPreferenceKey(root, PREF_KEY)) {
                val pref = doc.createElement("androidx.preference.Preference").apply {
                    setAttributeNS(ANDROID_NS, "android:title", "@string/samsungmusicx_import_hub_title")
                    setAttributeNS(ANDROID_NS, "android:key", PREF_KEY)
                    setAttributeNS(ANDROID_NS, "android:summary", "@string/samsungmusicx_import_hub_summary")
                }
                val first = root.firstChild
                if (first != null) {
                    root.insertBefore(pref, first)
                } else {
                    root.appendChild(pref)
                }
            }
        }

        document("AndroidManifest.xml").use { doc ->
            val app = doc.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("Could not find <application> in AndroidManifest.xml")

            if (!hasActivity(app, IMPORT_HUB_ACTIVITY)) {
                val activity = doc.createElement("activity").apply {
                    setAttributeNS(ANDROID_NS, "android:name", IMPORT_HUB_ACTIVITY)
                    setAttributeNS(ANDROID_NS, "android:exported", "false")
                    setAttributeNS(ANDROID_NS, "android:theme", "@android:style/Theme.Translucent.NoTitleBar")
                }
                app.appendChild(activity)
            }
        }
    }
}

@Suppress("unused")
val importHubPatch = bytecodePatch(
    name = "Import Hub",
    description = "Adds SamsungMusicX Import Hub inside Manage playlists to import playlists, favorite tracks, favorite albums, and playback queue from M3U/M3U8, SMPL, JSON, CSV, and TXT.",
) {
    compatibleWith(
        Compatibility(
            name = "Samsung Music",
            packageName = STOCK_PACKAGE_NAME,
            targets = listOf(AppTarget(version = TARGET_VERSION)),
        ),
    )

    dependsOn(importHubResourcePatch)
    extendWith("extensions/extension.mpe")

    execute {
        val fragmentClass = mutableClassDefBy(MANAGE_PLAYLISTS_FRAGMENT)
        val clickMethod = fragmentClass.methods.firstOrNull { method ->
            method.name == "s0" &&
                method.returnType == "Z" &&
                method.parameterTypes.size == 1 &&
                method.parameterTypes[0].toString() == "Landroidx/preference/Preference;"
        } ?: throw PatchException("Could not find ManagePlaylists preference click handler P.s0(Preference)Z")

        clickMethod.addInstructions(
            0,
            """
            invoke-virtual { p0 }, Landroidx/fragment/app/G;->getActivity()Landroidx/fragment/app/L;
            move-result-object v0
            iget-object v1, p1, Landroidx/preference/Preference;->l:Ljava/lang/String;
            invoke-static { v0, v1 }, $EXTENSION_BRIDGE->onPreferenceClick(Landroid/app/Activity;Ljava/lang/String;)Z
            move-result v0
            if-eqz v0, :cond_import_hub_skip
            const/4 v0, 0x1
            return v0
            :cond_import_hub_skip
            nop
            """.trimIndent(),
        )
    }
}

private fun upsertString(doc: Document, name: String, value: String) {
    val resources = doc.documentElement
    val nodes = resources.getElementsByTagName("string")
    for (i in 0 until nodes.length) {
        val el = nodes.item(i) as? Element ?: continue
        if (el.getAttribute("name") == name) {
            el.textContent = value
            return
        }
    }
    val el = doc.createElement("string")
    el.setAttribute("name", name)
    el.textContent = value
    resources.appendChild(el)
}

private fun hasPreferenceKey(root: Element, key: String): Boolean {
    val children = root.childNodes
    for (i in 0 until children.length) {
        val el = children.item(i) as? Element ?: continue
        if (el.getAttributeNS(ANDROID_NS, "key") == key || el.getAttribute("android:key") == key) {
            return true
        }
    }
    return false
}

private fun hasActivity(app: Element, name: String): Boolean {
    val activities = app.getElementsByTagName("activity")
    for (i in 0 until activities.length) {
        val el = activities.item(i) as? Element ?: continue
        if (el.getAttributeNS(ANDROID_NS, "name") == name || el.getAttribute("android:name") == name) {
            return true
        }
    }
    return false
}
