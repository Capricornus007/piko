/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.misc.customize.timelinetabs

import app.crimera.patches.twitter.misc.settings.settingsPatch
import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.Constants.PREF_DESCRIPTOR
import app.crimera.patches.twitter.utils.enableSettings
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.opcode
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

// 2026-12-01（X 12.48.0）：舊 u.invoke(Object,Object) 錨點消失（字串只剩在
// 零參數 callback 的 FunctionReference）、d1.a 從 IGET 變 static serializer、
// tab 單例 m/l 被重新指派為 o(ForYou)/n(Following)。新等價點是子元件工廠
// com.x.home.tabbed.t.<init> 直接 new f1(o.INSTANCE,...)/new f1(n.INSTANCE,...)
// （t.java:208-212）。攔 sget-object o/n 送進 timelineTab 做 o↔n 互換。
private object CustomiseTimelineTabsFingerprint : Fingerprint(
    definingClass = "Lcom/x/home/tabbed/t;",
    name = "<init>",
    // o.INSTANCE 的 sget 在 <init> 後段（t.java:208），不是開頭——
    // 用 fieldAccess 精確鎖 class/name；MatchFirst 永遠 match 不到。
    filters =
        listOf(
            fieldAccess(
                definingClass = "Lcom/x/home/o;",
                name = "INSTANCE",
                opcode = Opcode.SGET_OBJECT,
            ),
        ),
)

@Suppress("unused")
val customiseTimelineTabsPatch =
    patch(
        name = "Customize timeline top bar",
    ) {
        compatibleWith(COMPATIBILITY_X)
        category("Old patches")
        dependsOn(settingsPatch)

        execute {
            CustomiseTimelineTabsFingerprint.method.apply {
                // 攔 constructor 內 o(ForYou)/n(Following) 兩個單例的 sget，
                // 各自送進 timelineTab 做 o↔n 互換（舊 m↔l / 17↔34）。
                for (singleton in listOf("Lcom/x/home/o;->INSTANCE", "Lcom/x/home/n;->INSTANCE")) {
                    val sgetIndex =
                        instructions
                            .first {
                                it.opcode == Opcode.SGET_OBJECT &&
                                    (it as ReferenceInstruction).reference.toString().contains(singleton)
                            }
                            .location.index
                    val reg = getInstruction<OneRegisterInstruction>(sgetIndex).registerA

                    addInstructions(
                        sgetIndex + 1,
                        """
                        invoke-static {v$reg}, ${PREF_DESCRIPTOR};->timelineTab(Ljava/lang/Object;)Ljava/lang/Object;
                        move-result-object v$reg
                        """.trimIndent(),
                    )
                }

                enableSettings("timelineTabCustomisation")
            }
        }
    }
