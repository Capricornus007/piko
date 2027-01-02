/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.misc.roundOffNumbers

import app.crimera.patches.twitter.misc.settings.settingsPatch
import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.Constants.PREF_DESCRIPTOR
import app.crimera.patches.twitter.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel

// 12.57 (NewX) 的數字縮寫移到 com/x/main/largescreen/s.q(J,Integer,Z)String，
// 舊的 Lcom/twitter/... 與 abbr_number_* 資源字面指紋已不存在。
private object RoundOffNumbersFingerprint : Fingerprint(
    definingClass = "Lcom/x/main/largescreen/s;",
    name = "q",
    returnType = "Ljava/lang/String;",
    parameters =
        listOf(
            "J",
            "Ljava/lang/Integer;",
            "Z",
        ),
    strings = listOf("abbreviated0DecimalFormat"),
)

@Suppress("unused")
val roundOffNumbersPatch =
    patch(
        name = "Round off numbers",
        description = "Enable or disable rounding off numbers",
    ) {
        compatibleWith(COMPATIBILITY_X)
        category("Old patches")
        dependsOn(settingsPatch)

        execute {
            RoundOffNumbersFingerprint.method.apply {
                val first = instructions[0]

                addInstructions(
                    0,
                    """
                    sget-boolean v0, $PREF_DESCRIPTOR;->ROUND_OFF_NUMBERS:Z
                    if-eqz v0, :piko_round_off_off
                    sget-object v0, Lcom/x/main/largescreen/s;->c:Ljava/text/NumberFormat;
                    if-nez v0, :piko_round_off_off
                    invoke-virtual {v0, p0, p1}, Ljava/text/NumberFormat;->format(J)Ljava/lang/String;
                    move-result-object v0
                    return-object v0
                    """.trimIndent(),
                    ExternalLabel("piko_round_off_off", first),
                )

                enableSettings("roundOffNumbers")
            }
        }
    }
