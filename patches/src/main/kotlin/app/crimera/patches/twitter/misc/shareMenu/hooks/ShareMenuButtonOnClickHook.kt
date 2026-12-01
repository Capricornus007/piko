/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.misc.shareMenu.hooks

import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.Constants.NATIVE_DESCRIPTOR
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel

internal const val EXTENSION_CLASS_NAME = "${NATIVE_DESCRIPTOR}/ButtonPressHandler;->"

internal object ShareMenuGHook : Fingerprint(
    definingClass = "Lcom/x/urt/items/post/options/z;",
    name = "g",
    returnType = "V",
    parameters =
        listOf(
            "Lcom/x/models/y5;",
            "Lkotlinx/coroutines/i0;",
        ),
)

@Suppress("unused")
val shareMenuButtonOnClickHook =
    patch(
        description = "Hook required to configure share menu onclick action",
    ) {
        compatibleWith(COMPATIBILITY_X)
        execute {
            val method = ShareMenuGHook.method
            // g(y5, coroutine)：v0=this(z), v1=y5 參數, v2=coroutine。
            // z.k = Context, z.b = post(l1)。
            // 在 switch 前攔截 piko 自訂動作（isButtonPressed 已比對所有動作名），
            // 呼叫 ButtonPressHandler.buttonPressAction 後直接 return。
            method.addInstructionsWithLabels(
                0,
                """
                invoke-static {v1}, ${EXTENSION_CLASS_NAME}isButtonPressed(Ljava/lang/Object;)Z
                move-result v35
                if-eqz v35, :piko_continue
                iget-object v36, v0, Lcom/x/urt/items/post/options/z;->k:Landroid/content/Context;
                iget-object v37, v0, Lcom/x/urt/items/post/options/z;->b:Lcom/x/models/timelines/items/l1;
                invoke-static {v36, v1, v37}, ${EXTENSION_CLASS_NAME}buttonPressAction(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/Object;)V
                return-void
                :piko_continue
                """.trimIndent(),
                ExternalLabel("piko_continue", method.getInstruction(0)),
            )
            println("SHAREMENU INJECT g(): handler inserted, instructions=${method.instructions.size}")
        }
    }
