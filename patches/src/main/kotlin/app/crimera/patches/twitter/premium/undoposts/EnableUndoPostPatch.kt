/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.premium.undoposts

import app.crimera.patches.twitter.misc.settings.settingsPatch
import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.Constants.PREF_DESCRIPTOR
import app.crimera.patches.twitter.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.StringReference

// 12.57 (NewX) 的 undo post 開關讀的是 com/x/settings/premium/undopost/d.<init>
// 裡的 allow_undo_tweet / allow_undo_replies 兩個 boolean，不再是舊版的三個
// subscriptions_feature_1003 指紋。
private object UndoPost1Fingerprint : Fingerprint(
    definingClass = "Lcom/x/settings/premium/undopost/d;",
    name = "<init>",
    strings =
        listOf(
            "allow_undo_tweet",
            "allow_undo_replies",
        ),
)

@Suppress("unused")
val enableUndoPostPatch =
    patch(
        name = "Enable Undo Posts",
        description = "Enables ability to undo posts before posting",
    ) {
        compatibleWith(COMPATIBILITY_X)
        category("Old patches")
        dependsOn(settingsPatch)

        execute {
            val PREF = "invoke-static {}, $PREF_DESCRIPTOR;->enableUndoPosts()Z"

            UndoPost1Fingerprint.method.apply {
                val insns = instructions

                fun resultIndexAfter(key: String): Int {
                    val constIdx =
                        insns.indexOfFirst { it.getReference<StringReference>()?.string == key }
                    check(constIdx >= 0) { "Missing $key in undo post constructor" }
                    return (constIdx + 1 until insns.size).first {
                        insns[it].opcode == Opcode.MOVE_RESULT
                    }
                }

                val tweetResult = resultIndexAfter("allow_undo_tweet")
                val repliesResult = resultIndexAfter("allow_undo_replies")

                // 先插後面的，避免前面的插入造成索引位移。
                addInstructions(
                    repliesResult + 1,
                    """
                    $PREF
                    move-result v2
                    if-eqz v2, :piko_undo_replies_keep
                    const/4 v0, 0x1
                    """.trimIndent(),
                    ExternalLabel("piko_undo_replies_keep", insns[repliesResult + 1]),
                )
                addInstructions(
                    tweetResult + 1,
                    """
                    $PREF
                    move-result v2
                    if-eqz v2, :piko_undo_tweet_keep
                    const/4 p3, 0x1
                    """.trimIndent(),
                    ExternalLabel("piko_undo_tweet_keep", insns[tweetResult + 1]),
                )

                enableSettings("enableUndoPosts")
            }
        }
    }
