package dev.vortexnode.samsungmusicx.patches.favorites

import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import dev.vortexnode.samsungmusicx.patches.shared.STOCK_PACKAGE_NAME
import dev.vortexnode.samsungmusicx.patches.shared.TARGET_VERSION

private const val ADD_INTERNAL_CLASS = "Lcom/samsung/android/app/music/list/favorite/FavoriteTrackManager\$addInternal\$2;"
private const val ORIGINAL_MAX_LIMIT = 0x2710

@Suppress("unused")
val unlimitedFavoritesPatch = bytecodePatch(
    name = "Unlimited favorite tracks",
    description = "Raises the 10,000 favorite tracks limit in FavoriteTrackManager so large libraries and synced playlists can be imported without truncation.",
) {
    compatibleWith(
        Compatibility(
            name = "Samsung Music",
            packageName = STOCK_PACKAGE_NAME,
            targets = listOf(AppTarget(version = TARGET_VERSION)),
        ),
    )

    execute {
        val targetClass = mutableClassDefBy(ADD_INTERNAL_CLASS)
        val method = targetClass.methods.firstOrNull { it.name == "invokeSuspend" }
            ?: throw PatchException("Could not find invokeSuspend in FavoriteTrackManager\$addInternal\$2")

        val match = method.instructions.withIndex().firstOrNull { (_, insn) ->
            insn.opcode == Opcode.RSUB_INT_LIT16 &&
                (insn as? NarrowLiteralInstruction)?.narrowLiteral == ORIGINAL_MAX_LIMIT
        } ?: throw PatchException("Could not find favorite tracks 10000 limit instruction")

        val destReg = (match.value as OneRegisterInstruction).registerA
        method.replaceInstruction(
            match.index,
            "const v$destReg, 0xf4240",
        )
    }
}
