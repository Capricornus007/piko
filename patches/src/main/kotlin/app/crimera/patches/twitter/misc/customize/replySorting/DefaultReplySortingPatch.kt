/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.misc.customize.replySorting

import app.crimera.patches.twitter.misc.settings.settingsPatch
import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.Constants.PREF_DESCRIPTOR
import app.crimera.patches.twitter.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

// 2026-12-01（X 12.48.0）：R8 重新指派混淆名——舊 VM com.x.postdetail.r 變成
// SuspendLambda；排序邏輯搬到 com.x.postdetail.t，enum com.x.models.ff 被
// TimelinePromotedMetadata 占用、真正排序 enum 改為 com.x.models.gf
// (Recency/Relevance/Likes，序列化名仍 com.x.models.TimelineRankingMode)。
// 預設值在 t.<init> 的 InstanceKeeper key "post_detail_reply_ranking_mode" 初始化
// 為 gf.Relevance（t.java:241-247）；使用者變更走 t.X(gf)（t.java:593）。
private object ReplySortingDefaultFinderFingerprint : Fingerprint(
    definingClass = "Lcom/x/postdetail/t;",
    name = "<init>",
    strings =
        listOf(
            "post_detail_reply_ranking_mode",
        ),
)

private object ReplySortingLastSelectedFinderFingerprint : Fingerprint(
    definingClass = "Lcom/x/postdetail/t;",
    name = "X",
    parameters =
        listOf(
            "Lcom/x/models/gf;",
        ),
    returnType = "V",
)

@Suppress("unused")
val defaultReplySortingPatch =
    patch(
        name = "Customize default reply sorting",
    ) {
        compatibleWith(COMPATIBILITY_X)
        category("Old patches")
        dependsOn(settingsPatch)

        execute {
            // 覆寫預設排序：t.<init> 中第一個讀取 gf enum 常數的 sget-object
            // （即 state flow 的預設值 gf.Relevance），改為由 piko 偏好設定提供。

            val defaultMethod = ReplySortingDefaultFinderFingerprint.method
            val defaultInstructions = defaultMethod.instructions
            val loc =
                defaultInstructions.first {
                    it.opcode == Opcode.SGET_OBJECT &&
                        (it.getReference<FieldReference>()?.definingClass == "Lcom/x/models/gf;")
                }.location.index
            val rClass = defaultMethod.getInstruction<ReferenceInstruction>(loc).reference as FieldReference
            val r0 = defaultMethod.getInstruction<OneRegisterInstruction>(loc).registerA
            defaultMethod.addInstructions(
                loc + 1,
                """
                invoke-static {}, $PREF_DESCRIPTOR;->defaultReplySortFilter()Ljava/lang/String;
                move-result-object v$r0
                invoke-static {v$r0}, ${rClass.definingClass}->valueOf(Ljava/lang/String;)${rClass.definingClass}
                move-result-object v$r0
                """.trimIndent(),
            )

            // 記錄使用者最後選擇：t.X(gf) 是排序變更的唯一入口，開頭把列舉名稱寫入 piko 偏好。
            val method2 = ReplySortingLastSelectedFinderFingerprint.method
            val ffParamRegister = method2.implementation!!.registerCount - 1
            method2.addInstructions(
                0,
                """
                invoke-virtual {v$ffParamRegister}, Lcom/x/models/gf;->name()Ljava/lang/String;
                move-result-object v0
                invoke-static {v0}, $PREF_DESCRIPTOR;->setReplySortFilter(Ljava/lang/String;)V
                """.trimIndent(),
            )
            enableSettings("defaultReplySortFilter")
        }
    }
