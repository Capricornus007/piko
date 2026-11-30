/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.ads.timelineEntryHook

import app.crimera.patches.twitter.utils.Constants.PATCHES_DESCRIPTOR
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

// 2026-12-01（X 12.48.0）：ik1/gk1/fe1/ee1 混淆名全被重用成無關 data class，
// 真正的 Apollo 解析器搬到 dl1.c(entry→bl1) 與 af1.c(module item→ze1)，
// 皆 public static、類內唯一 c()。bl1 的 entryId 仍在欄位 c、ze1 在 a，
// 與既有 stub 一致。注入（return 前 checkEntry）機制不變。
private object TimelineEntryHookFingerprint : Fingerprint(
    definingClass = "Lcom/x/android/main/fragment/dl1;",
    name = "c",
    parameters =
        listOf(
            "Lcom/apollographql/apollo/api/json/f;",
            "Lcom/apollographql/apollo/api/a0;",
        ),
    returnType = "Lcom/x/android/main/fragment/bl1;",
)

private object TimelineModuleItemHookFingerprint : Fingerprint(
    definingClass = "Lcom/x/android/main/fragment/af1;",
    name = "c",
    parameters =
        listOf(
            "Lcom/apollographql/apollo/api/json/f;",
            "Lcom/apollographql/apollo/api/a0;",
        ),
    returnType = "Lcom/x/android/main/fragment/ze1;",
)

val timelineEntryHookPatch =
    patch(
        description = "Hooks timeline object",
    ) {
        execute {
            // 舊 LoganSquare parse 經 R8 重用參數暫存器，回傳值恰在 p1；
            // 新的 Apollo adapter 為 static 方法，回傳暫存器是獨立 local，
            // 故改為讀取 return-object 的實際暫存器再注入（語義不變：以
            // checkEntry 結果替換解析產物，null 即過濾該 entry）。
            var methods = TimelineEntryHookFingerprint.method
            var instructions = methods.instructions

            var returnObj = instructions.last { it.opcode == Opcode.RETURN_OBJECT }.location.index
            var returnReg = methods.getInstruction<OneRegisterInstruction>(returnObj).registerA

            methods.addInstructions(
                returnObj,
                """
                invoke-static {v$returnReg}, ${PATCHES_DESCRIPTOR}/TimelineEntry;->checkEntry(Lcom/twitter/model/json/timeline/urt/JsonTimelineEntry;)Lcom/twitter/model/json/timeline/urt/JsonTimelineEntry;
                move-result-object v$returnReg
                """.trimIndent(),
            )

            methods = TimelineModuleItemHookFingerprint.method
            instructions = methods.instructions

            returnObj = instructions.last { it.opcode == Opcode.RETURN_OBJECT }.location.index
            returnReg = methods.getInstruction<OneRegisterInstruction>(returnObj).registerA

            methods.addInstructions(
                returnObj,
                """
                invoke-static {v$returnReg}, ${PATCHES_DESCRIPTOR}/TimelineEntry;->checkEntry(Lcom/twitter/model/json/timeline/urt/JsonTimelineModuleItem;)Lcom/twitter/model/json/timeline/urt/JsonTimelineModuleItem;
                move-result-object v$returnReg
                """.trimIndent(),
            )
            // ends.
        }
    }
