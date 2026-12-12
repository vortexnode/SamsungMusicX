package dev.vortexnode.samsungmusicx.patches.ytmusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import dev.vortexnode.samsungmusicx.patches.shared.STOCK_PACKAGE_NAME
import dev.vortexnode.samsungmusicx.patches.shared.TARGET_VERSION
import org.w3c.dom.Element

private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
private const val YTM_BRIDGE = "Ldev/vortexnode/samsungmusicx/extension/YtmBridge;"
private const val YTM_AUTH_ACTIVITY = "dev.vortexnode.samsungmusicx.extension.YtmAuthActivity"
private const val YTM_PLAYLIST_ACTIVITY = "dev.vortexnode.samsungmusicx.extension.YtmPlaylistActivity"

private val ytMusicResourcePatch = resourcePatch(
    description = "Registers YtmAuthActivity and YtmPlaylistActivity in AndroidManifest.xml and enables localhost cleartext traffic.",
) {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val app = doc.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("Could not find <application> in AndroidManifest.xml")

            app.removeAttributeNS(ANDROID_NS, "networkSecurityConfig")
            app.removeAttribute("android:networkSecurityConfig")
            app.setAttributeNS(ANDROID_NS, "android:usesCleartextTraffic", "true")

            for (actName in listOf(YTM_AUTH_ACTIVITY, YTM_PLAYLIST_ACTIVITY)) {
                if (!hasActivity(app, actName)) {
                    val activity = doc.createElement("activity").apply {
                        setAttributeNS(ANDROID_NS, "android:name", actName)
                        setAttributeNS(ANDROID_NS, "android:exported", "false")
                        setAttributeNS(ANDROID_NS, "android:theme", "@android:style/Theme.DeviceDefault.NoActionBar")
                    }
                    app.appendChild(activity)
                }
            }
        }
    }
}

@Suppress("unused")
val ytMusicHomePatch = bytecodePatch(
    name = "YouTube Music tab",
    description = "Adds a native YT Music tab next to Spotify with Google sign-in, personalized home feed, playlists, likes, link opening, and native playback.",
) {
    compatibleWith(
        Compatibility(
            name = "Samsung Music",
            packageName = STOCK_PACKAGE_NAME,
            targets = listOf(AppTarget(version = TARGET_VERSION)),
        ),
    )

    dependsOn(ytMusicResourcePatch)
    extendWith("extensions/extension.mpe")

    execute {
        // 1. Inject TAB_ID_YTM (65793 / 0x10101) into TabUtil.g(SharedPreferences)String
        val tabUtilClass = mutableClassDefBy("Lcom/samsung/android/app/music/util/l;")
        val getTabListMethod = tabUtilClass.methods.firstOrNull { method ->
            method.name == "g" &&
                method.parameterTypes.size == 1 &&
                method.parameterTypes[0].toString() == "Landroid/content/SharedPreferences;" &&
                method.returnType == "Ljava/lang/String;"
        } ?: throw PatchException("Could not find TabUtil.g(SharedPreferences)String")

        val retIdx = getTabListMethod.instructions.indexOfLast { it.opcode == Opcode.RETURN_OBJECT }
        if (retIdx < 0) throw PatchException("Could not find return-object in TabUtil.g")
        getTabListMethod.addInstructions(
            retIdx,
            """
            invoke-static { p0 }, $YTM_BRIDGE->injectTabListString(Ljava/lang/String;)Ljava/lang/String;
            move-result-object p0
            """.trimIndent(),
        )

        // 2. Return "YT Music" tab title in main/B.g(I)CharSequence
        val mainAdapterClass = mutableClassDefBy("Lcom/samsung/android/app/music/main/B;")
        val titleMethod = mainAdapterClass.methods.firstOrNull { method ->
            method.name == "g" &&
                method.parameterTypes.size == 1 &&
                method.parameterTypes[0].toString() == "I"
        } ?: throw PatchException("Could not find MainPagerAdapter B.g(I)CharSequence")

        titleMethod.addInstructions(
            0,
            """
            invoke-virtual { p0, p1 }, Lcom/samsung/android/app/music/main/B;->q(I)J
            move-result-wide v0
            long-to-int v0, v0
            const v1, 0x10101
            if-ne v0, v1, :cond_ytm_title_skip
            const-string v0, "YT Music"
            return-object v0
            :cond_ytm_title_skip
            nop
            """.trimIndent(),
        )

        // 3. Create tagged BaseFragment in Landroidx/work/impl/model/f;->z(...)
        val factoryClass = mutableClassDefBy("Landroidx/work/impl/model/f;")
        val createFragMethod = factoryClass.methods.firstOrNull { method ->
            method.name == "z" &&
                method.returnType == "Lcom/samsung/android/app/musiclibrary/ui/k;"
        } ?: throw PatchException("Could not find fragment factory f.z(...)")

        createFragMethod.addInstructions(
            0,
            """
            const v0, 0x10101
            if-ne p0, v0, :cond_ytm_frag_skip
            new-instance v0, Lcom/samsung/android/app/musiclibrary/ui/k;
            invoke-direct { v0 }, Lcom/samsung/android/app/musiclibrary/ui/k;-><init>()V
            new-instance v1, Landroid/os/Bundle;
            invoke-direct { v1 }, Landroid/os/Bundle;-><init>()V
            const-string v2, "samsungmusicx_ytm"
            const/4 v3, 0x1
            invoke-virtual { v1, v2, v3 }, Landroid/os/Bundle;->putBoolean(Ljava/lang/String;Z)V
            invoke-virtual { v0, v1 }, Landroidx/fragment/app/G;->setArguments(Landroid/os/Bundle;)V
            return-object v0
            :cond_ytm_frag_skip
            nop
            """.trimIndent(),
        )

        // 4. Make musiclibrary/ui/k concrete and intercept onCreateView to render YtmHomeView
        val baseFragClass = mutableClassDefBy("Lcom/samsung/android/app/musiclibrary/ui/k;")
        baseFragClass.accessFlags = baseFragClass.accessFlags and AccessFlags.ABSTRACT.value.inv()

        val onCreateViewMethod = baseFragClass.methods.firstOrNull { method ->
            method.name == "onCreateView" &&
                method.parameterTypes.size == 3
        } ?: throw PatchException("Could not find musiclibrary/ui/k.onCreateView")

        onCreateViewMethod.addInstructions(
            0,
            """
            invoke-virtual { p0 }, Landroidx/fragment/app/G;->getArguments()Landroid/os/Bundle;
            move-result-object v0
            invoke-static { v0, p1, p2 }, $YTM_BRIDGE->maybeCreateView(Landroid/os/Bundle;Landroid/view/LayoutInflater;Landroid/view/ViewGroup;)Landroid/view/View;
            move-result-object v0
            if-eqz v0, :cond_ytm_view_skip
            return-object v0
            :cond_ytm_view_skip
            nop
            """.trimIndent(),
        )

        // 5. Rewrite ytm://<videoId> URIs/paths to local HTTP proxy in MediaPlayer.setDataSource
        val mediaSourceClass = mutableClassDefBy("Lcom/samsung/android/app/music/repository/player/source/media/n;")
        val invokeSuspend = mediaSourceClass.methods.firstOrNull { it.name == "invokeSuspend" }
            ?: throw PatchException("Could not find n.invokeSuspend")

        val insns = invokeSuspend.instructions.toList()
        var hookedUri = false
        var hookedPath = false
        for (i in insns.indices.reversed()) {
            val insn = insns[i]
            if (insn.opcode != Opcode.INVOKE_VIRTUAL) continue
            val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
            if (ref.definingClass != "Landroid/media/MediaPlayer;" || ref.name != "setDataSource") continue
            val five = insn as? FiveRegisterInstruction ?: continue

            if (ref.parameterTypes.size == 2 &&
                ref.parameterTypes[0].toString() == "Landroid/content/Context;" &&
                ref.parameterTypes[1].toString() == "Landroid/net/Uri;"
            ) {
                val ctxReg = "v${five.registerD}"
                val uriReg = "v${five.registerE}"
                invokeSuspend.addInstructions(
                    i,
                    """
                    invoke-static { $ctxReg, $uriReg }, $YTM_BRIDGE->resolvePlaybackUri(Landroid/content/Context;Landroid/net/Uri;)Landroid/net/Uri;
                    move-result-object $uriReg
                    """.trimIndent(),
                )
                hookedUri = true
            } else if (ref.parameterTypes.size == 1 &&
                ref.parameterTypes[0].toString() == "Ljava/lang/String;"
            ) {
                val pathReg = "v${five.registerD}"
                invokeSuspend.addInstructions(
                    i,
                    """
                    invoke-static { $pathReg }, $YTM_BRIDGE->resolvePlaybackPath(Ljava/lang/String;)Ljava/lang/String;
                    move-result-object $pathReg
                    """.trimIndent(),
                )
                hookedPath = true
            }
        }
        if (!hookedUri || !hookedPath) {
            throw PatchException("Failed to hook MediaPlayer.setDataSource in n.invokeSuspend (uri=$hookedUri, path=$hookedPath)")
        }
    }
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
