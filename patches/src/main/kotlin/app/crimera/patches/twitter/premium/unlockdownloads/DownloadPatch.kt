/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.premium.unlockdownloads

import app.crimera.patches.twitter.misc.settings.settingsPatch
import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.OpcodesFilter
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

// 2026-12-01（X 12.48.0）：n0 被掏空成純資料類（零方法），premium 閘門與
// download_video 字串搬到 com/x/video/tab/k0.i(o9)（k0.java:874/1216/1218）。
// 訂閱檢查 a0.g() 回傳從 Z 改成 Flow(Le0;)，boolean 檢查改走 a0.f()Z。
// 新閘門是反轉式 if(!a0.f()){upsell;return}，const true 覆寫 move-result
// 照樣強制走 premium 路徑。
private object DownloadPatchFingerprint : Fingerprint(
    definingClass = "Lcom/x/video/tab/k0;",
    name = "i",
    parameters = listOf("Lcom/x/video/tab/o9;"),
    returnType = "V",
    filters =
        listOf(
            methodCall(
                opcode = Opcode.INVOKE_VIRTUAL,
                definingClass = "Lcom/x/subscriptions/a0;",
                name = "f",
                returnType = "Z",
            ),
        ),
    strings = listOf("download_video"),
)

// 2026-12-01（X 12.48.0）：k8/l3 混淆名被重用（k8 現為 video clip trimmer、
// l3 現為 l3(String)）。immersive 可下載旗標建構點搬到 m8.invoke 內的
// new m3(Float, boolean, String, String)（m8.java:125），boolean = y4.j。
// 參數個數/順序不變，注入 const/4 1 機制照樣。
private object ImmersiveBottomSheetPatchFingerprint : Fingerprint(
    definingClass = "Lcom/x/android/main/helpers/m8;",
    filters =
        listOf(
            methodCall(
                opcode = Opcode.INVOKE_DIRECT,
                definingClass = "Lcom/x/video/tab/m3;",
                name = "<init>",
                parameters =
                    listOf(
                        "Ljava/lang/Float;",
                        "Z",
                        "Ljava/lang/String;",
                        "Ljava/lang/String;",
                    ),
                returnType = "V",
            ),
        ),
)

// 2026-12-01（X 12.48.0）：R8 把 serialization 殼與實體類混淆名對調——
// r4/u4 現在是空 serializer 殼，真正 isDownloadable getter 在 s4(GIF)/v4(圖片)，
// y4(video) 不變。統一對每個 h() 的 IGET_BOOLEAN 後補 const true。
private object MediaEntityFingerprint : Fingerprint(
    definingClass = "Lcom/x/models/y4;",
    name = "h",
    filters = OpcodesFilter.opcodesToFilters(Opcode.IGET_BOOLEAN),
)

private object GifMediaEntityFingerprint : Fingerprint(
    definingClass = "Lcom/x/models/s4;",
    name = "h",
    filters = OpcodesFilter.opcodesToFilters(Opcode.IGET_BOOLEAN),
)

private object AltMediaEntityFingerprint : Fingerprint(
    definingClass = "Lcom/x/models/v4;",
    name = "h",
    filters = OpcodesFilter.opcodesToFilters(Opcode.IGET_BOOLEAN),
)

// Credits to @iKirby
@Suppress("unused")
val downloadPatch =
    patch(
        name = "Download patch",
        description = "Unlocks the ability to download videos and gifs from Twitter/X",
    ) {
        compatibleWith(COMPATIBILITY_X)
        dependsOn(settingsPatch)

        execute {

            // 繞過 premium 閘門：a0.f() 的 move-result vY 之後 const 1，
            // 反轉式 if(!f()) 恆不進 upsell 分支。若指令順序與預期不符就大聲失敗，
            // 不靜默注入到錯誤位置。
            DownloadPatchFingerprint.method.apply {
                val gateIndex = DownloadPatchFingerprint.instructionMatches[0].index
                check(instructions[gateIndex + 1].opcode == Opcode.MOVE_RESULT) {
                    "DownloadGate: a0.f() 後非 MOVE_RESULT，指令順序已漂移，拒絕注入"
                }
                val reg = getInstruction<OneRegisterInstruction>(gateIndex + 1).registerA
                addInstruction(
                    gateIndex + 2,
                    """
                    const/4 v$reg, 0x1
                    """.trimIndent(),
                )
            }

            // 舊 mediaoptionssheet 大方法已隨 com.twitter.* 物理移除（12.46.1），
            // 其 premium 閘門已由上面 k0.i 的 a0.f() hook 覆蓋，可下載判斷由下面
            // y4/r4/u4 的 h() 覆蓋，immersive 選項由 k8 覆蓋——此段冗餘注入移除。

            // force downloadable：三個 s3.h() 實作（video/gif/其他）全部 const true
            listOf(MediaEntityFingerprint, GifMediaEntityFingerprint, AltMediaEntityFingerprint)
                .forEach { fp ->
                    val method3 = fp.method
                    val instructions3 = method3.instructions
                    val loc = instructions3.last { it.opcode == Opcode.IGET_BOOLEAN }.location.index
                    val r4 = method3.getInstruction<TwoRegisterInstruction>(loc).registerA

                    method3.addInstructions(
                        loc + 1,
                        """
                        const v$r4, true
                        """.trimIndent(),
                    )
                }

            // force add download option in immersive bottomsheet：
            // new l3(Float, Z, String, String) 的 boolean 參數（第 2 參）const 1。
            ImmersiveBottomSheetPatchFingerprint.method.apply {
                val ctorIndex = ImmersiveBottomSheetPatchFingerprint.instructionMatches[0].index
                val insn = getInstruction(ctorIndex)
                val boolReg =
                    when (insn) {
                        is FiveRegisterInstruction -> insn.registerE
                        is RegisterRangeInstruction -> insn.startRegister + 2
                        else -> throw IllegalStateException("l3 <init> 呼叫格式非預期")
                    }
                addInstruction(
                    ctorIndex,
                    """
                    const/4 v$boolReg, 0x1
                    """.trimIndent(),
                )
            }

            enableSettings("enableVidDownload")
        }
    }
