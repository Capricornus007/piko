/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.premium.redirectBMNavBar

import app.crimera.patches.twitter.utils.Constants.PREF_DESCRIPTOR
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode

// Credits @Ouxyl
private object TabLayoutFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/material/tabs/TabLayout;",
    name = "q",
)

val redirectBMTab =
    patch(
        description = "Patch required to redirect bookmark folders to bookmark",
    ) {
        execute {
            // 12.57 起 Material TabLayout 的混淆方法名不再是 q；找不到就跳過本調整，
            // 不要讓依賴它的 settingsPatch 整批失敗。
            val method = runCatching { TabLayoutFingerprint.method }.getOrNull()
            if (method == null) {
                println("piko: 此 X 版本找不到 TabLayout.q，跳過 bookmark redirect 補丁")
                return@execute
            }
            val instructions = method.instructions

            val first_line = instructions.first { it.opcode == Opcode.IGET_OBJECT }

            val M = "invoke-static {p1}, ${PREF_DESCRIPTOR};->redirect(Lcom/google/android/material/tabs/TabLayout\$g;)Z"

            method.addInstructions(
                0,
                """
                $M
                move-result v0
                if-eqz v0, :cond_1212
                return-void
                """.trimIndent(),
                ExternalLabel("cond_1212", first_line),
            )

            // end
        }
    }
