package app.mcpengu.patches.bitwarden

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.util.logging.Logger

private const val FLAG_SECURE = 0x2000
private const val WINDOW_CLASS = "Landroid/view/Window;"

private val windowFlagSecureFingerprint = Fingerprint(
    filters = listOf(
        literal(FLAG_SECURE.toLong()),
        methodCall(definingClass = WINDOW_CLASS),
    ),
)

private fun isRegisterLoadedWithFlagSecure(
    instructions: List<com.android.tools.smali.dexlib2.iface.instruction.Instruction>,
    invokeIndex: Int,
    targetRegister: Int,
): Boolean {
    val start = maxOf(0, invokeIndex - 20)
    for (i in invokeIndex - 1 downTo start) {
        val insn = instructions[i]
        if (insn is OneRegisterInstruction && insn.registerA == targetRegister) {
            return (insn as? NarrowLiteralInstruction)?.narrowLiteral == FLAG_SECURE
        }
        if (insn is TwoRegisterInstruction && insn.registerA == targetRegister && insn.opcode.setsRegister()) {
            return false
        }
    }
    return false
}

@Suppress("unused")
val bitwardenAllowScreenCapturePatch = bytecodePatch(
    name = "Allow screen capture",
    description =
        "Disables WindowManager.LayoutParams.FLAG_SECURE in Bitwarden so screen capture, " +
            "screenshots, and remote test viewers do not show a black screen.",
    default = false,
) {
    compatibleWith(BITWARDEN)

    execute {
        val logger = Logger.getLogger("BitwardenAllowScreenCapturePatch")
        var patchedWindowAddFlags = 0
        var patchedDialogSetFlags = 0

        val candidates = windowFlagSecureFingerprint.matchAllOrNull().orEmpty()
        for (match in candidates) {
            val method = match.originalMethod
            val impl = method.implementation ?: continue
            val instructions = impl.instructions.toList()
            val hasClearFlags = instructions.any { insn ->
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference
                ref?.definingClass == WINDOW_CLASS && ref.name == "clearFlags"
            }

            val replacements = mutableListOf<Pair<Int, String>>()
            for ((idx, insn) in instructions.withIndex()) {
                if (insn.opcode != Opcode.INVOKE_VIRTUAL && insn.opcode != Opcode.INVOKE_VIRTUAL_RANGE) continue
                val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference ?: continue
                if (ref.definingClass != WINDOW_CLASS) continue

                val (thisReg, arg1Reg, arg2Reg) = when (insn) {
                    is FiveRegisterInstruction -> Triple(insn.registerC, insn.registerD, insn.registerE)
                    is RegisterRangeInstruction -> Triple(insn.startRegister, insn.startRegister + 1, insn.startRegister + 2)
                    else -> continue
                }

                if (hasClearFlags &&
                    ref.name == "addFlags" &&
                    ref.parameterTypes == listOf("I") &&
                    thisReg < 16 && arg1Reg < 16 &&
                    isRegisterLoadedWithFlagSecure(instructions, idx, arg1Reg)
                ) {
                    replacements += idx to
                        "invoke-virtual { v$thisReg, v$arg1Reg }, $WINDOW_CLASS->clearFlags(I)V"
                    patchedWindowAddFlags++
                } else if (ref.name == "setFlags" &&
                    ref.parameterTypes == listOf("I", "I") &&
                    thisReg < 16 && arg2Reg < 16 &&
                    isRegisterLoadedWithFlagSecure(instructions, idx, arg2Reg)
                ) {
                    replacements += idx to
                        "invoke-virtual { v$thisReg, v$arg2Reg }, $WINDOW_CLASS->clearFlags(I)V"
                    patchedDialogSetFlags++
                }
            }

            if (replacements.isNotEmpty()) {
                val mutableMethod = match.method
                for ((idx, smali) in replacements) {
                    mutableMethod.replaceInstruction(idx, smali)
                }
            }
        }

        if (patchedWindowAddFlags == 0) {
            throw PatchException("Failed to locate Bitwarden Window.addFlags(FLAG_SECURE) call site.")
        }

        logger.info(
            "Patched Bitwarden FLAG_SECURE call sites: windowAddFlags=$patchedWindowAddFlags, dialogSetFlags=$patchedDialogSetFlags",
        )
    }
}
