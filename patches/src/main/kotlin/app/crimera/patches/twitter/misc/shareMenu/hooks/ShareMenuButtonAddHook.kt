/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.misc.shareMenu.hooks

import app.crimera.utils.instructionToString
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c

internal object ShareMenuButtonAddHook : Fingerprint(
    definingClass = "Lcom/x/urt/items/post/options/z;",
    name = "b",
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Landroidx/compose/runtime/Composer;", "I"),
)

/**
 * 在新版 URT post options 的 z.b() 裡，仿造既有
 * `arrayList7.add(new s0(CollectionsKt.listOf(y5.X)))` 序列加入自訂動作。
 * 注入點選在第一個 "new s0(...SendToGrokBot...)" 的 ArrayList.add 之後，
 * 避開 limitedactions 的 ::b() 過濾（該過濾只作用于既有 group）。
 */
fun registerButton(
    buttonActionReference: String,
    functionName: String,
) {
    val method = ShareMenuButtonAddHook.method
    val insns = method.instructions

    // 找第一個 SGET_OBJECT y5.* 後接 listOf 的 s0 group（SendToGrokBot 那段）
    val sgetIdx =
        insns.indexOfFirst { ins ->
            ins.opcode == Opcode.SGET_OBJECT &&
                (ins as? Instruction21c)?.reference?.toString()?.contains("Lcom/x/models/y5;->") == true
        }
    if (sgetIdx < 0) throw IllegalStateException("ShareMenuButtonAddHook: 找不到 y5 SGET_OBJECT")

    // 找緊跟其後的 ArrayList.add
    val addIdx =
        (sgetIdx until minOf(sgetIdx + 12, insns.size)).firstOrNull { i ->
            insns[i].opcode == Opcode.INVOKE_VIRTUAL &&
                insns[i].registersUsed.isNotEmpty()
        } ?: throw IllegalStateException("ShareMenuButtonAddHook: 找不到 arrayList7.add")

    val enumRef = (insns[sgetIdx] as Instruction21c).reference.toString()
    val listReg = insns[sgetIdx].registersUsed.first()
    val addRegs = insns[addIdx].registersUsed
    val arrayReg = addRegs.first()
    val s0Reg = insns[sgetIdx - 1].registersUsed.firstOrNull() ?: listReg

    val inject =
        """
        new-instance v$s0Reg, Lcom/x/urt/items/post/options/s0;
        sget-object v$listReg, $buttonActionReference
        invoke-static {v$listReg}, Lkotlin/collections/CollectionsKt;->listOf(Ljava/lang/Object;)Ljava/util/List;
        move-result-object v$listReg
        invoke-direct {v$s0Reg, v$listReg}, Lcom/x/urt/items/post/options/s0;-><init>(Ljava/util/List;)V
        invoke-virtual {v$arrayReg, v$s0Reg}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
        """.trimIndent()
    method.addInstructions(addIdx + 1, inject)
    println("SHAREMENU INJECT b(): $buttonActionReference after b[$addIdx] (enum was $enumRef)")
}
