/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.link.handlemodernsharesheetlinks

import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.Constants.PATCHES_DESCRIPTOR
import app.crimera.patches.twitter.utils.is_11_40_or_greater
import app.crimera.patches.twitter.utils.versionCheckPatch
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.findFreeRegister
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import java.util.logging.Logger

internal object NewShareSheetLinkFingerprint : Fingerprint(
    // 2026-12-01（X 12.48.0）：l 被掏空成 ContinuationImpl，分享連結組裝邏輯
    // （status URL 字串、E 欄位、ShareTarget 載入）全搬到 m.<init>（m.java:122/182/210）。
    // ShareTarget 從 l0(enum) 改為 m0，真正的 ContextualPost 是 com.x.models.s1
    // （r1 現在只是 s1 的 Companion serializer）。鎖 class + 唯一 status 字串。
    definingClass = "Lcom/x/dms/components/sharesheet/m;",
    strings = listOf("https://x.com/i/status/"),
)

@Suppress("unused")
val handleModernShareSheetLinks =
    patch(
        description = "Hooks links on modern share sheet ( after 11.4x.xx )",
    ) {
        compatibleWith(COMPATIBILITY_X)
        category("Old patches")
        dependsOn(versionCheckPatch)

        execute {

            // Checks in case someone uses this patch pre-11.4x.xx
            if (is_11_40_or_greater) {
                NewShareSheetLinkFingerprint.method.apply {
                    // 12.48.0: 最終連結存進 m->E（m.java:210），緊接 o8.k 前綴接合後。
                    // ShareTarget 改成 m0，其 d 欄位存 com.x.models.s1（真正的
                    // ContextualPost，toString 仍說 "ContextualPost(canonicalPost=...)"）。
                    // extension 以反射解析作者，不在 dex 參考已消失的 ContextualPost class。
                    val linkStoreIndex =
                        instructions.indexOfFirst {
                            it.opcode == Opcode.IPUT_OBJECT &&
                                it.getReference<FieldReference>()?.let { ref ->
                                    ref.definingClass == "Lcom/x/dms/components/sharesheet/m;" && ref.name == "E"
                                } == true
                        }
                    require(linkStoreIndex >= 0) { "12.48.0: m->E link store not found" }

                    val postLoadIndex =
                        instructions.indexOfFirst {
                            it.opcode == Opcode.IGET_OBJECT &&
                                it.getReference<FieldReference>()?.let { ref ->
                                    ref.definingClass == "Lcom/x/dms/components/sharesheet/m0;" && ref.name == "d"
                                } == true
                        }
                    require(postLoadIndex >= 0) { "12.48.0: ShareTarget(m0).d post load not found" }

                    // IPUT_OBJECT registers: [source(value), destination(this)]
                    // IGET_OBJECT registers: [destination, source(object)]
                    val linkRegister = instructions[linkStoreIndex].registersUsed[0]
                    val shareTargetRegister = instructions[postLoadIndex].registersUsed[1]
                    val freeRegister =
                        findFreeRegister(linkStoreIndex, listOf(linkRegister, shareTargetRegister))

                    addInstructions(
                        linkStoreIndex,
                        """
                        iget-object v$freeRegister, v$shareTargetRegister, Lcom/x/dms/components/sharesheet/m0;->d:Lcom/x/models/s1;
                        invoke-static {v$freeRegister, v$linkRegister}, $PATCHES_DESCRIPTOR/links/Urls;->hookShareSheetLink(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/String;
                        move-result-object v$linkRegister
                        """.trimIndent(),
                    )
                }
            } else {
                return@execute Logger.getLogger(this::class.java.name).warning(
                    "The patch \"Hooks links on modern share sheet\" is force succeeded and does not work on any version below 11.40.\n",
                )
            }
        }
    }
