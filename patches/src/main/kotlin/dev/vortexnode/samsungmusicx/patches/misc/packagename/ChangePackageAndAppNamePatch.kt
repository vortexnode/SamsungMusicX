package dev.vortexnode.samsungmusicx.patches.misc.packagename

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.stringOption
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference
import dev.vortexnode.samsungmusicx.patches.shared.STOCK_PACKAGE_NAME
import dev.vortexnode.samsungmusicx.patches.shared.TARGET_VERSION
import org.w3c.dom.Element
import java.io.File

private const val DEFAULT_PACKAGE_NAME = "dev.vortexnode.samsungmusicx"
private const val DEFAULT_APP_NAME = "SamsungMusicX"
private const val STOCK_APP_NAME = "Samsung Music"
private const val OPTION_CUSTOM = "__custom__"
private const val ICON_SAMSUNGMUSICX = "samsungmusicx"
private const val ICON_STOCK = "stock"
private const val STOCK_C2D_PERMISSION = "com.samsung.android.app.music.permission.C2D_MESSAGE"
private const val RUNTIME_MANIFEST_META = "runtime.manifest.overlay"
private const val MAIN_ACTIVITY_NAME = "com.sec.android.app.music.common.activity.MusicMainActivity"
private const val USER_UTIL_CLASS = "Lcom/samsung/android/app/musiclibrary/ui/util/b;"

private val APP_NAME_RESOURCE_KEYS = setOf(
    "brand_name",
    "brand_name_for_jpn",
    "short_app_name",
    "app_name",
    "app_name_for_galaxy",
    "edge_brand_name",
)

private val ICON_RESOURCE_CANDIDATES = mapOf(
    "-I.png" to listOf("res/-I.png", "res/mipmap-hdpi/music_icon.png"),
    "lp.png" to listOf("res/lp.png", "res/mipmap-xxhdpi/music_icon.png"),
    "3i.png" to listOf("res/3i.png", "res/drawable-mdpi/samsung_music_background.png"),
    "88.png" to listOf("res/88.png", "res/drawable-xhdpi/samsung_music_background.png"),
    "Xe.png" to listOf("res/Xe.png", "res/drawable-xxhdpi/samsung_music_background.png"),
    "CN.png" to listOf("res/CN.png", "res/drawable-mdpi/samsung_music_foreground.png"),
    "2O.png" to listOf("res/2O.png", "res/drawable-xhdpi/samsung_music_foreground.png"),
    "yF.png" to listOf("res/yF.png", "res/drawable-xxhdpi/samsung_music_foreground.png"),
    "pt.png" to listOf("res/pt.png", "res/drawable-mdpi/samsung_music_monochrome.png"),
    "7N.png" to listOf("res/7N.png", "res/drawable-xhdpi/samsung_music_monochrome.png"),
    "ds.png" to listOf("res/ds.png", "res/drawable-xxhdpi/samsung_music_monochrome.png"),
)

private val STORE_URL_MARKERS = listOf(
    "market://details?id=$STOCK_PACKAGE_NAME",
    "play.google.com/store/apps/details?id=$STOCK_PACKAGE_NAME",
    "samsungapps://ProductDetail/$STOCK_PACKAGE_NAME",
)

@Suppress("unused")
val changePackageAndAppNamePatch = resourcePatch(
    name = "Change package and app name",
    description = "Isolates SamsungMusicX from stock Samsung Music by renaming the package, app name, providers, permissions, shortcuts, and launcher icon.",
) {
    compatibleWith(
        Compatibility(
            name = "Samsung Music",
            packageName = STOCK_PACKAGE_NAME,
            targets = listOf(AppTarget(version = TARGET_VERSION)),
        ),
    )

    val packageNameOption = stringOption(
        key = "packageName",
        default = DEFAULT_PACKAGE_NAME,
        values = mapOf(
            "SamsungMusicX (dev.vortexnode.samsungmusicx)" to DEFAULT_PACKAGE_NAME,
            "Original (com.sec.android.app.music)" to STOCK_PACKAGE_NAME,
            "Custom (enter below)" to OPTION_CUSTOM,
        ),
        title = "Package name",
        description = "Choose between SamsungMusicX (default), original Samsung Music, or Custom.",
        required = true,
    )

    val customPackageNameOption = stringOption(
        key = "customPackageName",
        default = "",
        title = "Custom package name",
        description = "Used only when Package name is set to Custom (e.g. com.example.musicx).",
        required = false,
    )

    val appNameOption = stringOption(
        key = "appName",
        default = DEFAULT_APP_NAME,
        values = mapOf(
            "SamsungMusicX" to DEFAULT_APP_NAME,
            "Samsung Music (Original)" to STOCK_APP_NAME,
            "Custom (enter below)" to OPTION_CUSTOM,
        ),
        title = "App name",
        description = "Choose between SamsungMusicX (default), original Samsung Music, or Custom.",
        required = true,
    )

    val customAppNameOption = stringOption(
        key = "customAppName",
        default = "",
        title = "Custom app name",
        description = "Used only when App name is set to Custom.",
        required = false,
    )

    val appIconOption = stringOption(
        key = "appIcon",
        default = ICON_SAMSUNGMUSICX,
        values = mapOf(
            "SamsungMusicX (X logo)" to ICON_SAMSUNGMUSICX,
            "Original Samsung Music" to ICON_STOCK,
        ),
        title = "App icon",
        description = "Choose between the SamsungMusicX icon with the X logo (default) or the original Samsung Music icon.",
        required = true,
    )

    fun resolvePackageName(): String {
        val selected = packageNameOption.value?.trim().orEmpty()
        if (selected == OPTION_CUSTOM) {
            val custom = customPackageNameOption.value?.trim().orEmpty()
            if (custom.isEmpty() || !custom.contains('.')) {
                throw PatchException("Custom package name must be a valid package identifier (e.g. com.example.musicx).")
            }
            return custom
        }
        return selected.ifEmpty { DEFAULT_PACKAGE_NAME }
    }

    fun resolveAppName(): String {
        val selected = appNameOption.value?.trim().orEmpty()
        if (selected == OPTION_CUSTOM) {
            val custom = customAppNameOption.value?.trim().orEmpty()
            if (custom.isEmpty()) {
                throw PatchException("Custom app name cannot be empty when App name is set to Custom.")
            }
            return custom
        }
        return selected.ifEmpty { DEFAULT_APP_NAME }
    }

    dependsOn(
        bytecodePatch {
            execute {
                val targetPkg = resolvePackageName()
                val renamePackage = targetPkg != STOCK_PACKAGE_NAME

                classDefForEach { classDef ->
                    // ActivityManager.getCurrentUser() throws SecurityException on re-signed APKs,
                    // causing musiclibrary/ui/util/b.l() to return false and hide Lock screen music.
                    if (classDef.type == USER_UTIL_CLASS) {
                        val mutableClass = mutableClassDefBy(classDef)
                        mutableClass.methods.firstOrNull {
                            it.name == "l" && it.parameterTypes.isEmpty() && it.returnType == "Z"
                        }?.addInstructions(
                            0,
                            """
                            const/4 v0, 0x1
                            return v0
                            """.trimIndent(),
                        )
                    }

                    if (!renamePackage) return@classDefForEach

                    val mutableClass by lazy { mutableClassDefBy(classDef) }
                    classDef.methods.forEach methodLoop@{ method ->
                        val implementation = method.implementation ?: return@methodLoop
                        val mutableMethod by lazy {
                            mutableClass.methods.first {
                                it.name == method.name &&
                                    it.returnType == method.returnType &&
                                    it.parameterTypes == method.parameterTypes
                            }
                        }

                        implementation.instructions.forEachIndexed { index, instruction ->
                            if (instruction.opcode != Opcode.CONST_STRING) return@forEachIndexed
                            val strInst = instruction as? Instruction21c ?: return@forEachIndexed
                            val original = (strInst.reference as? StringReference)?.string ?: return@forEachIndexed

                            if (!original.contains(STOCK_PACKAGE_NAME) && original != STOCK_C2D_PERMISSION) {
                                return@forEachIndexed
                            }
                            if (STORE_URL_MARKERS.any { original.contains(it) }) {
                                return@forEachIndexed
                            }

                            val updated = original
                                .replace(STOCK_C2D_PERMISSION, "$targetPkg.permission.C2D_MESSAGE")
                                .replace(STOCK_PACKAGE_NAME, targetPkg)

                            if (updated != original) {
                                mutableMethod.replaceInstruction(
                                    index,
                                    BuilderInstruction21c(
                                        Opcode.CONST_STRING,
                                        strInst.registerA,
                                        ImmutableStringReference(updated),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        },
    )

    execute {
        val targetPkg = resolvePackageName()
        val targetAppName = resolveAppName()
        val selectedIcon = appIconOption.value?.trim() ?: ICON_SAMSUNGMUSICX

        // 1. Update AndroidManifest.xml (labels, package, permissions, authorities, actions, and disable One UI runtime.manifest.overlay)
        document("AndroidManifest.xml").use { doc ->
            val manifest = doc.documentElement

            // Remove One UI runtime.manifest.overlay so One UI Home does not override launcher label with short_app_name ("Music")
            val metaNodes = doc.getElementsByTagName("meta-data")
            for (i in metaNodes.length - 1 downTo 0) {
                val el = metaNodes.item(i) as? Element ?: continue
                if (el.getAttribute("android:name") == RUNTIME_MANIFEST_META) {
                    el.parentNode?.removeChild(el)
                }
            }

            // Set explicit android:label on <application> and MusicMainActivity so Settings and Launcher always use targetAppName
            val appNodes = doc.getElementsByTagName("application")
            if (appNodes.length > 0) {
                (appNodes.item(0) as? Element)?.setAttribute("android:label", targetAppName)
            }
            val activityNodes = doc.getElementsByTagName("activity")
            for (i in 0 until activityNodes.length) {
                val el = activityNodes.item(i) as? Element ?: continue
                if (el.getAttribute("android:name") == MAIN_ACTIVITY_NAME) {
                    el.setAttribute("android:label", targetAppName)
                }
            }

            if (targetPkg != STOCK_PACKAGE_NAME) {
                manifest.setAttribute("package", targetPkg)

                fun rewritePackagePrefix(value: String): String {
                    if (value == STOCK_C2D_PERMISSION) return "$targetPkg.permission.C2D_MESSAGE"
                    if (value.startsWith("$STOCK_PACKAGE_NAME.")) {
                        return targetPkg + value.removePrefix(STOCK_PACKAGE_NAME)
                    }
                    return value
                }

                for (tag in listOf("permission", "uses-permission")) {
                    val nodes = doc.getElementsByTagName(tag)
                    for (i in 0 until nodes.length) {
                        val el = nodes.item(i) as? Element ?: continue
                        val name = el.getAttribute("android:name")
                        if (name.isNotEmpty()) {
                            val updated = rewritePackagePrefix(name)
                            if (updated != name) el.setAttribute("android:name", updated)
                        }
                    }
                }

                val providers = doc.getElementsByTagName("provider")
                for (i in 0 until providers.length) {
                    val el = providers.item(i) as? Element ?: continue
                    val authorities = el.getAttribute("android:authorities")
                    if (authorities.contains(STOCK_PACKAGE_NAME)) {
                        el.setAttribute("android:authorities", authorities.replace(STOCK_PACKAGE_NAME, targetPkg))
                    }
                    for (permAttr in listOf("android:readPermission", "android:writePermission", "android:permission")) {
                        val perm = el.getAttribute(permAttr)
                        if (perm.isNotEmpty()) {
                            val updated = rewritePackagePrefix(perm)
                            if (updated != perm) el.setAttribute(permAttr, updated)
                        }
                    }
                }

                for (tag in listOf("action", "category", "data")) {
                    val nodes = doc.getElementsByTagName(tag)
                    for (i in 0 until nodes.length) {
                        val el = nodes.item(i) as? Element ?: continue
                        val name = el.getAttribute("android:name")
                        if (name.startsWith("$STOCK_PACKAGE_NAME.intent.action.") ||
                            name.startsWith("$STOCK_PACKAGE_NAME.musicservicecommand.")
                        ) {
                            el.setAttribute("android:name", targetPkg + name.removePrefix(STOCK_PACKAGE_NAME))
                        }
                    }
                }
            }
        }

        // 2. Directly decode & update res/values/strings.xml so resources.arsc is guaranteed to be recompiled
        document("res/values/strings.xml").use { doc ->
            val strings = doc.getElementsByTagName("string")
            for (i in 0 until strings.length) {
                val el = strings.item(i) as? Element ?: continue
                if (el.getAttribute("name") in APP_NAME_RESOURCE_KEYS) {
                    el.textContent = targetAppName
                }
            }
        }

        // 3. Update searchable, shortcuts, and theme metadata XMLs in res/
        val resDir = get("res")
        if (targetPkg != STOCK_PACKAGE_NAME && resDir.exists()) {
            resDir.walkTopDown()
                .filter { it.isFile && it.extension == "xml" && !it.parentFile.name.startsWith("values") }
                .forEach { xmlFile ->
                    val text = xmlFile.readText()
                    if (!text.contains(STOCK_PACKAGE_NAME)) return@forEach
                    val updated = text
                        .replace("TargetPackageName=\"$STOCK_PACKAGE_NAME\"", "TargetPackageName=\"$targetPkg\"")
                        .replace("android:targetPackage=\"$STOCK_PACKAGE_NAME\"", "android:targetPackage=\"$targetPkg\"")
                        .replace("android:searchSuggestAuthority=\"$STOCK_PACKAGE_NAME.", "android:searchSuggestAuthority=\"$targetPkg.")
                        .replace("android:searchSuggestIntentAction=\"$STOCK_PACKAGE_NAME.", "android:searchSuggestIntentAction=\"$targetPkg.")
                        .replace("android:action=\"$STOCK_PACKAGE_NAME.", "android:action=\"$targetPkg.")
                    if (updated != text) {
                        xmlFile.writeText(updated)
                    }
                }
        }

        // 4. Replace adaptive + legacy launcher icons when selected
        if (selectedIcon != ICON_STOCK) {
            val cl = object {}.javaClass.classLoader
            for ((assetName, candidates) in ICON_RESOURCE_CANDIDATES) {
                val bytes = cl.getResourceAsStream("samsungmusicx/icons/$assetName")?.use { it.readBytes() }
                    ?: throw PatchException("Missing bundled icon asset: samsungmusicx/icons/$assetName")

                var written = false
                for (relPath in candidates) {
                    val targetFile: File = get(relPath)
                    if (targetFile.exists()) {
                        targetFile.writeBytes(bytes)
                        written = true
                        break
                    }
                }
                if (!written) {
                    val fallback = get(candidates.first())
                    fallback.parentFile?.mkdirs()
                    fallback.writeBytes(bytes)
                }
            }
        }
    }
}
