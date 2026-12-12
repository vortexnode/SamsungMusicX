package dev.vortexnode.samsungmusicx.patches.ytmusic

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import dev.vortexnode.samsungmusicx.patches.shared.STOCK_PACKAGE_NAME
import dev.vortexnode.samsungmusicx.patches.shared.TARGET_VERSION
import org.w3c.dom.Element

private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
private const val YTM_BRIDGE = "Ldev/vortexnode/samsungmusicx/extension/YtmBridge;"
private const val YTM_AUTH_ACTIVITY = "dev.vortexnode.samsungmusicx.extension.YtmAuthActivity"
private const val YTM_PLAYLIST_ACTIVITY = "dev.vortexnode.samsungmusicx.extension.YtmPlaylistActivity"
private const val YTM_SETTINGS_ACTIVITY = "dev.vortexnode.samsungmusicx.extension.YtmSettingsActivity"
private const val YTM_SEARCH_ACTIVITY = "dev.vortexnode.samsungmusicx.extension.YtmSearchActivity"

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

            for (actName in listOf(YTM_AUTH_ACTIVITY, YTM_PLAYLIST_ACTIVITY, YTM_SETTINGS_ACTIVITY, YTM_SEARCH_ACTIVITY)) {
                if (!hasActivity(app, actName)) {
                    val activity = doc.createElement("activity").apply {
                        setAttributeNS(ANDROID_NS, "android:name", actName)
                        setAttributeNS(ANDROID_NS, "android:exported", "false")
                        setAttributeNS(
                            ANDROID_NS,
                            "android:theme",
                            "@style/Theme.AppCompat.DayNight.NoActionBar",
                        )
                        setAttributeNS(
                            ANDROID_NS,
                            "android:configChanges",
                            "orientation|screenSize|screenLayout|smallestScreenSize",
                        )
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

        // 6. Unhide Heart & Add-to-Playlist controls for YTM tracks without affecting DlnaImageUrl
        val favControllerClass = mutableClassDefBy("Lcom/samsung/android/app/music/player/v3/e;")
        val favCheckMethod = favControllerClass.methods.firstOrNull { method ->
            method.name == "e" &&
                method.parameterTypes.size == 1 &&
                method.parameterTypes[0].toString() == "Lcom/samsung/android/app/musiclibrary/core/service/v3/aidl/model/d;"
        } ?: throw PatchException("Could not find player/v3/e.e(d)")
        if (unhideDlnaControlsInMethod(favCheckMethod) == 0) {
            throw PatchException("Failed to hook Dlna check in player/v3/e.e")
        }

        val activityRunnableClass = mutableClassDefBy("Landroidx/activity/h;")
        val runMethod = activityRunnableClass.methods.firstOrNull { it.name == "run" && it.parameterTypes.isEmpty() }
            ?: throw PatchException("Could not find androidx/activity/h.run()")
        if (unhideDlnaControlsInMethod(runMethod) < 2) {
            throw PatchException("Failed to hook both Dlna UI checks in androidx/activity/h.run")
        }

        // 7. Forward active MediaMetadata and PlaybackState from session/i to YtmBridge for Mini-Player
        val sessionClass = mutableClassDefBy("Lcom/samsung/android/app/music/ui/player/service/session/i;")
        val sessionInit = sessionClass.methods.firstOrNull { it.name == "<init>" }
            ?: throw PatchException("Could not find session/i.<init>")
        sessionInit.addInstructions(
            0,
            """
            invoke-static { p1 }, $YTM_BRIDGE->initContext(Landroid/content/Context;)V
            """.trimIndent(),
        )

        var metadataHooks = 0
        var stateHooks = 0
        for (method in sessionClass.methods) {
            val mInsns = method.instructions.toList()
            for (i in mInsns.indices.reversed()) {
                val insn = mInsns[i]
                if (insn.opcode != Opcode.INVOKE_VIRTUAL) continue
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (ref.definingClass != "Landroid/support/v4/media/session/s;") continue
                val five = insn as? FiveRegisterInstruction ?: continue
                val argReg = "v${five.registerD}"
                if (ref.name == "P" &&
                    ref.parameterTypes.size == 1 &&
                    ref.parameterTypes[0].toString() == "Landroid/support/v4/media/MediaMetadataCompat;"
                ) {
                    method.addInstructions(
                        i,
                        """
                        invoke-static { $argReg }, $YTM_BRIDGE->onMediaMetadata(Ljava/lang/Object;)V
                        """.trimIndent(),
                    )
                    metadataHooks++
                } else if (ref.name == "Q" &&
                    ref.parameterTypes.size == 1 &&
                    ref.parameterTypes[0].toString() == "Landroid/support/v4/media/session/PlaybackStateCompat;"
                ) {
                    method.addInstructions(
                        i,
                        """
                        invoke-static { $argReg }, $YTM_BRIDGE->onPlaybackState(Ljava/lang/Object;)V
                        """.trimIndent(),
                    )
                    stateHooks++
                }
            }
        }
        if (metadataHooks == 0 || stateHooks == 0) {
            throw PatchException("Failed to hook session/i metadata=$metadataHooks state=$stateHooks")
        }

        // 7b. Override MediaSession ALBUM_ART Bitmap for Lockscreen, Notification, and Mini-Player
        var sessionMetaIdHooked = false
        var sessionArtHooked = false
        for (method in sessionClass.methods) {
            val insns = method.instructions.toList()
            for (i in insns.indices.reversed()) {
                val insn = insns[i]
                if (insn.opcode == Opcode.INVOKE_VIRTUAL) {
                    val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                    if (ref.definingClass == "Landroid/support/v4/media/e;" &&
                        ref.name == "a" &&
                        ref.parameterTypes.size == 2 &&
                        ref.parameterTypes[0].toString() == "Ljava/lang/String;" &&
                        ref.parameterTypes[1].toString() == "Landroid/graphics/Bitmap;"
                    ) {
                        val five = insn as? FiveRegisterInstruction ?: continue
                        val bmpReg = "v${five.registerE}"
                        method.addInstructions(
                            i,
                            """
                            invoke-static { $bmpReg }, $YTM_BRIDGE->resolveSessionArt(Landroid/graphics/Bitmap;)Landroid/graphics/Bitmap;
                            move-result-object $bmpReg
                            """.trimIndent(),
                        )
                        sessionArtHooked = true
                    } else if (ref.definingClass == "Lcom/samsung/android/app/music/repository/model/player/music/Music;" &&
                        ref.name == "getMediaId" &&
                        i + 1 < insns.size &&
                        insns[i + 1].opcode == Opcode.MOVE_RESULT_WIDE
                    ) {
                        val regA = (insns[i + 1] as OneRegisterInstruction).registerA
                        val regB = regA + 1
                        method.addInstructions(
                            i + 2,
                            """
                            invoke-static { v$regA, v$regB }, $YTM_BRIDGE->markSessionTrackId(J)V
                            """.trimIndent(),
                        )
                        sessionMetaIdHooked = true
                    }
                }
            }
        }
        if (!sessionMetaIdHooked || !sessionArtHooked) {
            throw PatchException("Failed to hook session/i artwork (id=$sessionMetaIdHooked, art=$sessionArtHooked)")
        }

        // 8. Return direct YouTube thumbnail URL in imageloader/a.d(IJJ)String (powers TintInfo gradient & loaders)
        val imageLoaderUtilClass = mutableClassDefBy("Lcom/samsung/android/app/musiclibrary/ui/imageloader/a;")
        val getArtUrlMethod = imageLoaderUtilClass.methods.firstOrNull { method ->
            method.name == "d" &&
                method.parameterTypes.size == 3 &&
                method.parameterTypes[0].toString() == "I" &&
                method.parameterTypes[1].toString() == "J" &&
                method.parameterTypes[2].toString() == "J" &&
                method.returnType == "Ljava/lang/String;"
        } ?: throw PatchException("Could not find imageloader/a.d(IJJ)String")
        getArtUrlMethod.addInstructions(
            0,
            """
            invoke-static { p3, p4 }, $YTM_BRIDGE->getTrackThumbUrl(J)Ljava/lang/String;
            move-result-object v0
            if-eqz v0, :cond_ytm_art_url_skip
            return-object v0
            :cond_ytm_art_url_skip
            nop
            """.trimIndent(),
        )

        // 9. Load direct YouTube thumbnail URL in Full Player AlbumView (c.d0 -> c.h0)
        val albumViewClass = mutableClassDefBy("Lcom/samsung/android/app/music/player/v3/fullplayer/albumview/k;")
        var albumArtHooked = false
        for (method in albumViewClass.methods) {
            val insns = method.instructions.toList()
            for (i in insns.indices.reversed()) {
                val insn = insns[i]
                if (insn.opcode != Opcode.INVOKE_STATIC) continue
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (ref.definingClass != "Lcom/samsung/android/app/music/repository/player/streaming/c;" ||
                    ref.name != "d0"
                ) {
                    continue
                }
                if (i + 1 >= insns.size || insns[i + 1].opcode != Opcode.MOVE_RESULT_OBJECT) continue
                val builderReg = "v${(insns[i + 1] as OneRegisterInstruction).registerA}"
                method.addInstructions(
                    i + 2,
                    """
                    invoke-static { v2, v3 }, $YTM_BRIDGE->getTrackThumbUrl(J)Ljava/lang/String;
                    move-result-object v4
                    if-eqz v4, :cond_ytm_album_skip
                    invoke-static { $builderReg, v4 }, Lcom/samsung/android/app/music/repository/player/streaming/c;->h0(Lcom/bumptech/glide/n;Ljava/lang/String;)Lcom/bumptech/glide/n;
                    move-result-object $builderReg
                    :cond_ytm_album_skip
                    nop
                    """.trimIndent(),
                )
                albumArtHooked = true
                break
            }
            if (albumArtHooked) break
        }
        if (!albumArtHooked) {
            throw PatchException("Failed to hook Full Player AlbumView art loader")
        }

        // 9b. Load direct YouTube thumbnail URL in Full Player ViewPager (androidx/room/O.invokeSuspend)
        val albumPagerClass = mutableClassDefBy("Landroidx/room/O;")
        var vpAlbumHooked = false
        for (method in albumPagerClass.methods) {
            if (method.name != "invokeSuspend") continue
            val insns = method.instructions.toList()
            for (i in insns.indices.reversed()) {
                val insn = insns[i]
                if (insn.opcode != Opcode.INVOKE_STATIC) continue
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (ref.definingClass != "Lcom/samsung/android/app/music/repository/player/streaming/c;" ||
                    ref.name != "d0"
                ) {
                    continue
                }
                if (i + 1 >= insns.size || insns[i + 1].opcode != Opcode.MOVE_RESULT_OBJECT) continue
                val five = insn as? FiveRegisterInstruction ?: continue
                val idLoReg = "v${five.registerE}"
                val idHiReg = "v${five.registerF}"
                val builderReg = "v${(insns[i + 1] as OneRegisterInstruction).registerA}"
                method.addInstructions(
                    i + 2,
                    """
                    invoke-static { $idLoReg, $idHiReg }, $YTM_BRIDGE->getTrackThumbUrl(J)Ljava/lang/String;
                    move-result-object v4
                    if-eqz v4, :cond_ytm_vp_album_skip
                    invoke-static { $builderReg, v4 }, Lcom/samsung/android/app/music/repository/player/streaming/c;->h0(Lcom/bumptech/glide/n;Ljava/lang/String;)Lcom/bumptech/glide/n;
                    move-result-object $builderReg
                    :cond_ytm_vp_album_skip
                    nop
                    """.trimIndent(),
                )
                vpAlbumHooked = true
                break
            }
            if (vpAlbumHooked) break
        }
        if (!vpAlbumHooked) {
            throw PatchException("Failed to hook Full Player ViewPager art loader")
        }

        // 9c. Load direct YouTube thumbnail URL in Lockscreen & ImageView helper (streaming/c.f0)
        val streamingHelperClass = mutableClassDefBy("Lcom/samsung/android/app/music/repository/player/streaming/c;")
        val f0Method = streamingHelperClass.methods.firstOrNull { method ->
            method.name == "f0" &&
                method.parameterTypes.size == 6 &&
                method.parameterTypes[0].toString() == "Landroid/widget/ImageView;"
        } ?: throw PatchException("Could not find streaming/c.f0(ImageView, ...)")
        val f0Insns = f0Method.instructions.toList()
        var f0Hooked = 0
        for (i in f0Insns.indices.reversed()) {
            val insn = f0Insns[i]
            if (insn.opcode != Opcode.INVOKE_STATIC) continue
            val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
            if (ref.definingClass != "Lcom/samsung/android/app/music/repository/player/streaming/c;" ||
                ref.name != "d0"
            ) {
                continue
            }
            if (i + 1 >= f0Insns.size || f0Insns[i + 1].opcode != Opcode.MOVE_RESULT_OBJECT) continue
            val builderReg = "v${(f0Insns[i + 1] as OneRegisterInstruction).registerA}"
            f0Method.addInstructions(
                i + 2,
                """
                invoke-static { p2, p3 }, $YTM_BRIDGE->getTrackThumbUrl(J)Ljava/lang/String;
                move-result-object v0
                if-eqz v0, :cond_ytm_f0_skip_$f0Hooked
                invoke-static { $builderReg, v0 }, Lcom/samsung/android/app/music/repository/player/streaming/c;->h0(Lcom/bumptech/glide/n;Ljava/lang/String;)Lcom/bumptech/glide/n;
                move-result-object $builderReg
                :cond_ytm_f0_skip_$f0Hooked
                nop
                """.trimIndent(),
            )
            f0Hooked++
        }
        if (f0Hooked == 0) {
            throw PatchException("Failed to hook streaming/c.f0 for Lockscreen artwork")
        }

        // 10. Load direct YouTube thumbnail URL in Mini-Player (player/miniplayer/h)
        val miniPlayerArtClass = mutableClassDefBy("Lcom/samsung/android/app/music/player/miniplayer/h;")
        var miniArtHooked = false
        for (method in miniPlayerArtClass.methods) {
            val insns = method.instructions.toList()
            for (i in insns.indices.reversed()) {
                val insn = insns[i]
                if (insn.opcode != Opcode.INVOKE_STATIC) continue
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (ref.definingClass != "Lcom/samsung/android/app/music/repository/player/streaming/c;" ||
                    ref.name != "h0"
                ) {
                    continue
                }
                val five = insn as? FiveRegisterInstruction ?: continue
                val urlReg = "v${five.registerD}"
                method.addInstructions(
                    i,
                    """
                    invoke-static { $urlReg, v4, v5 }, $YTM_BRIDGE->resolveArtUrl(Ljava/lang/String;J)Ljava/lang/String;
                    move-result-object $urlReg
                    """.trimIndent(),
                )
                miniArtHooked = true
                break
            }
            if (miniArtHooked) break
        }
        if (!miniArtHooked) {
            throw PatchException("Failed to hook Mini-Player art loader")
        }

        // 11. Return to active YtmPlaylistActivity when minimizing Full Player (player/w.h(Z))
        val slidePlayerClass = mutableClassDefBy("Lcom/samsung/android/app/music/player/w;")
        val toMiniPlayerMethod = slidePlayerClass.methods.firstOrNull { method ->
            method.name == "h" &&
                method.parameterTypes.size == 1 &&
                method.parameterTypes[0].toString() == "Z"
        } ?: throw PatchException("Could not find player/w.h(Z)")
        toMiniPlayerMethod.addInstructions(
            0,
            """
            iget-object v0, p0, Lcom/samsung/android/app/music/player/w;->a:Lcom/samsung/android/app/music/activity/j;
            invoke-static { v0 }, $YTM_BRIDGE->maybeReturnToPlaylist(Landroid/app/Activity;)V
            """.trimIndent(),
        )

        // 12. Mirror Full Player Heart button taps to YouTube Music Like/Unlike
        val favActionClass = mutableClassDefBy("Lcom/samsung/android/app/music/player/v3/b;")
        var favAddHooked = false
        var favDelHooked = false
        var favSyncHooked = 0
        for (method in favActionClass.methods) {
            val insns = method.instructions.toList()
            for (i in insns.indices.reversed()) {
                val insn = insns[i]
                if (insn.opcode != Opcode.INVOKE_VIRTUAL) continue
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (ref.definingClass == "Ljava/lang/Boolean;" &&
                    ref.name == "booleanValue" &&
                    i + 1 < insns.size &&
                    insns[i + 1].opcode == Opcode.MOVE_RESULT
                ) {
                    val boolReg = "v${(insns[i + 1] as OneRegisterInstruction).registerA}"
                    method.addInstructions(
                        i + 2,
                        """
                        invoke-static { $boolReg, v2, v3 }, $YTM_BRIDGE->resolveIsFavorite(ZJ)Z
                        move-result $boolReg
                        """.trimIndent(),
                    )
                    favSyncHooked++
                    continue
                }
                if (ref.definingClass != "Lcom/samsung/android/app/music/list/favorite/FavoriteTrackManager;") continue
                val five = insn as? FiveRegisterInstruction ?: continue
                val idsReg = "v${five.registerD}"
                if (ref.name == "addAsync") {
                    method.addInstructions(
                        i,
                        """
                        invoke-static { $idsReg }, $YTM_BRIDGE->onFavoriteAdded([J)V
                        """.trimIndent(),
                    )
                    favAddHooked = true
                } else if (ref.name == "deleteAsync") {
                    method.addInstructions(
                        i,
                        """
                        invoke-static { $idsReg }, $YTM_BRIDGE->onFavoriteRemoved([J)V
                        """.trimIndent(),
                    )
                    favDelHooked = true
                }
            }
        }
        if (!favAddHooked || !favDelHooked || favSyncHooked < 2) {
            throw PatchException("Failed to hook Full Player Heart action (add=$favAddHooked, del=$favDelHooked, sync=$favSyncHooked)")
        }

        // 13. Intercept Full Player Plus (+) button to show YouTube Music playlists + local option
        val plusActionClass = mutableClassDefBy("Lcom/samsung/android/app/music/melon/list/trackdetail/Q;")
        var plusHooked = false
        for (method in plusActionClass.methods) {
            val insns = method.instructions.toList()
            for (i in insns.indices.reversed()) {
                val insn = insns[i]
                if (insn.opcode != Opcode.INVOKE_STATIC) continue
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (ref.definingClass != "Lcom/google/firebase/a;" ||
                    ref.name != "J" ||
                    ref.parameterTypes.size != 3
                ) {
                    continue
                }
                val five = insn as? FiveRegisterInstruction ?: continue
                val actReg = "v${five.registerC}"
                val idsReg = "v${five.registerD}"
                val bundleReg = "v${five.registerE}"
                method.addInstructions(
                    i,
                    """
                    invoke-static { $actReg, $idsReg }, $YTM_BRIDGE->maybeHandleFullPlayerPlus(Landroid/app/Activity;[J)Z
                    move-result $bundleReg
                    if-nez $bundleReg, :cond_ytm_plus_done
                    const/4 $bundleReg, 0x0
                    invoke-static { $actReg, $idsReg, $bundleReg }, Lcom/google/firebase/a;->J(Landroid/app/Activity;[JLandroid/os/Bundle;)V
                    :cond_ytm_plus_done
                    nop
                    """.trimIndent(),
                )
                method.removeInstruction(i + 6)
                plusHooked = true
                break
            }
            if (plusHooked) break
        }
        if (!plusHooked) {
            throw PatchException("Failed to hook Full Player Plus (+) action")
        }

        // 14. Inject YouTube Music settings hub into Samsung Music Settings (settings/B)
        val settingsFragClass = mutableClassDefBy("Lcom/samsung/android/app/music/settings/B;")
        val settingsOnCreate = settingsFragClass.methods.firstOrNull { m ->
            m.name == "onCreate" &&
                m.parameterTypes.size == 1 &&
                m.parameterTypes[0].toString() == "Landroid/os/Bundle;"
        } ?: throw PatchException("Could not find settings/B.onCreate(Bundle)")

        var settingsInjected = false
        val scInsns = settingsOnCreate.instructions.toList()
        for (i in scInsns.indices.reversed()) {
            val insn = scInsns[i]
            if (insn.opcode != Opcode.INVOKE_STATIC) continue
            val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
            if (ref.definingClass == "Lcom/samsung/android/app/music/settings/B;" && ref.name == "w0") {
                settingsOnCreate.addInstructions(
                    i,
                    """
                    invoke-virtual { p0 }, Landroidx/fragment/app/G;->requireActivity()Landroidx/fragment/app/L;
                    move-result-object v1
                    invoke-static { p1, v1 }, $YTM_BRIDGE->injectYtmSettings(Ljava/lang/Object;Landroid/app/Activity;)V
                    const/4 v1, -0x1
                    """.trimIndent(),
                )
                settingsInjected = true
                break
            }
        }
        if (!settingsInjected) {
            throw PatchException("Failed to inject YouTube Music settings into settings/B.onCreate")
        }

        val settingsClick = settingsFragClass.methods.firstOrNull { m ->
            m.name == "s0" &&
                m.parameterTypes.size == 1 &&
                m.parameterTypes[0].toString() == "Landroidx/preference/Preference;" &&
                m.returnType == "Z"
        } ?: throw PatchException("Could not find settings/B.s0(Preference)")

        settingsClick.addInstructions(
            0,
            """
            invoke-virtual { p0 }, Landroidx/fragment/app/G;->requireActivity()Landroidx/fragment/app/L;
            move-result-object v0
            invoke-static { p1, v0 }, $YTM_BRIDGE->maybeHandleYtmSettingClick(Ljava/lang/Object;Landroid/app/Activity;)Z
            move-result v0
            if-eqz v0, :cond_ytm_setting_cont
            const/4 v0, 0x1
            return v0
            :cond_ytm_setting_cont
            nop
            """.trimIndent(),
        )

        // 15. Populate Full Player Toolbar overflow menu (⋮) with YouTube Music track actions
        val fullPlayerMenuClass = mutableClassDefBy("Lcom/samsung/android/app/music/player/fullplayer/e;")
        val fullMenuMethod = fullPlayerMenuClass.methods.firstOrNull { m ->
            m.name == "b" && m.parameterTypes.isEmpty() && m.returnType == "V"
        } ?: throw PatchException("Could not find fullplayer/e.b()V")

        val fmInsns = fullMenuMethod.instructions.toList()
        var fullMenuHooked = false
        for (i in fmInsns.indices.reversed()) {
            val insn = fmInsns[i]
            if (insn.opcode != Opcode.INVOKE_VIRTUAL) continue
            val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
            if (ref.definingClass == "Lcom/samsung/android/app/music/menu/t;" && ref.name == "b") {
                fullMenuMethod.addInstructions(
                    i + 1,
                    """
                    iget-object v1, p0, Lcom/samsung/android/app/music/player/fullplayer/e;->a:Lcom/samsung/android/app/music/activity/j;
                    invoke-static { v0, v1 }, $YTM_BRIDGE->populateFullPlayerMenu(Ljava/lang/Object;Landroid/app/Activity;)V
                    """.trimIndent(),
                )
                fullMenuHooked = true
                break
            }
        }
        if (!fullMenuHooked) {
            throw PatchException("Failed to hook fullplayer/e.b()V overflow menu")
        }

        // 16. Enable top toolbar Search (🔍) & Overflow (⋮) menu on YT Music tab (using list_spotify 0x7f100025)
        val baseOnCreate = baseFragClass.methods.firstOrNull { m ->
            m.name == "onCreate" &&
                m.parameterTypes.size == 1 &&
                m.parameterTypes[0].toString() == "Landroid/os/Bundle;"
        } ?: throw PatchException("Could not find musiclibrary/ui/k.onCreate(Bundle)")

        baseOnCreate.addInstructions(
            1,
            """
            invoke-virtual { p0 }, Landroidx/fragment/app/G;->getArguments()Landroid/os/Bundle;
            move-result-object v0
            invoke-static { v0 }, $YTM_BRIDGE->isYtmFragmentArgs(Landroid/os/Bundle;)Z
            move-result v0
            if-eqz v0, :cond_ytm_has_menu_skip
            const/4 v0, 0x1
            invoke-virtual { p0, v0 }, Landroidx/fragment/app/G;->setHasOptionsMenu(Z)V
            :cond_ytm_has_menu_skip
            nop
            """.trimIndent(),
        )

        val baseOnViewCreated = baseFragClass.methods.firstOrNull { m ->
            m.name == "onViewCreated" &&
                m.parameterTypes.size == 2 &&
                m.parameterTypes[0].toString() == "Landroid/view/View;" &&
                m.parameterTypes[1].toString() == "Landroid/os/Bundle;"
        } ?: throw PatchException("Could not find musiclibrary/ui/k.onViewCreated(View, Bundle)")

        val vcInsns = baseOnViewCreated.instructions.toList()
        val superVcIdx = vcInsns.indexOfFirst { insn ->
            insn.opcode == Opcode.INVOKE_SUPER &&
                ((insn as? ReferenceInstruction)?.reference as? MethodReference)?.name == "onViewCreated"
        }
        if (superVcIdx < 0) {
            throw PatchException("Could not find super.onViewCreated in musiclibrary/ui/k")
        }
        baseOnViewCreated.addInstructions(
            superVcIdx + 1,
            """
            invoke-virtual { p0 }, Landroidx/fragment/app/G;->getArguments()Landroid/os/Bundle;
            move-result-object v0
            invoke-static { v0 }, $YTM_BRIDGE->isYtmFragmentArgs(Landroid/os/Bundle;)Z
            move-result v0
            if-eqz v0, :cond_ytm_toolbar_menu_skip
            invoke-virtual { p0 }, Lcom/samsung/android/app/musiclibrary/ui/k;->t0()Lcom/samsung/android/app/musiclibrary/ui/menu/f;
            move-result-object v0
            const v1, 0x7f100025
            const/4 v2, 0x1
            invoke-static { v0, v1, v2 }, Lcom/google/firebase/a;->g(Lcom/samsung/android/app/musiclibrary/ui/menu/f;IZ)V
            :cond_ytm_toolbar_menu_skip
            nop
            """.trimIndent(),
        )

        val baseOnOptions = baseFragClass.methods.firstOrNull { m ->
            m.name == "onOptionsItemSelected" &&
                m.parameterTypes.size == 1 &&
                m.parameterTypes[0].toString() == "Landroid/view/MenuItem;" &&
                m.returnType == "Z"
        } ?: throw PatchException("Could not find musiclibrary/ui/k.onOptionsItemSelected(MenuItem)")

        baseOnOptions.addInstructions(
            0,
            """
            invoke-virtual { p0 }, Landroidx/fragment/app/G;->getArguments()Landroid/os/Bundle;
            move-result-object v0
            invoke-virtual { p0 }, Landroidx/fragment/app/G;->getActivity()Landroidx/fragment/app/L;
            move-result-object v1
            invoke-interface { p1 }, Landroid/view/MenuItem;->getItemId()I
            move-result v2
            invoke-static { v0, v1, v2 }, $YTM_BRIDGE->maybeHandleYtmMenuItem(Landroid/os/Bundle;Landroid/app/Activity;I)Z
            move-result v0
            if-eqz v0, :cond_ytm_menu_item_skip
            const/4 v0, 0x1
            return v0
            :cond_ytm_menu_item_skip
            nop
            """.trimIndent(),
        )
    }
}

private fun unhideDlnaControlsInMethod(method: MutableMethod): Int {
    val insns = method.instructions.toList()
    var count = 0
    for (i in insns.indices.reversed()) {
        val insn = insns[i]
        if (insn.opcode != Opcode.INVOKE_STATIC) continue
        val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
        if (ref.definingClass != "Lcom/bumptech/glide/e;" || ref.name != "S") continue
        if (i + 1 >= insns.size || insns[i + 1].opcode != Opcode.MOVE_RESULT) continue
        val resReg = "v${(insns[i + 1] as OneRegisterInstruction).registerA}"

        var getLongIdx = -1
        var metaReg = ""
        for (j in (i - 1) downTo maxOf(0, i - 8)) {
            val prev = insns[j]
            if (prev.opcode == Opcode.INVOKE_VIRTUAL) {
                val pRef = (prev as? ReferenceInstruction)?.reference as? MethodReference
                if (pRef?.definingClass == "Landroid/media/MediaMetadata;" && pRef.name == "getLong") {
                    val five = prev as? FiveRegisterInstruction ?: continue
                    getLongIdx = j
                    metaReg = "v${five.registerC}"
                    break
                }
            }
        }
        if (getLongIdx < 0) continue

        method.addInstructions(
            i + 2,
            """
            invoke-static { $resReg }, $YTM_BRIDGE->unhideIfMarkedYtm(Z)Z
            move-result $resReg
            """.trimIndent(),
        )
        method.addInstructions(
            getLongIdx,
            """
            invoke-static { $metaReg }, $YTM_BRIDGE->markIfYtmMediaMetadata(Landroid/media/MediaMetadata;)V
            """.trimIndent(),
        )
        count++
    }
    return count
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
