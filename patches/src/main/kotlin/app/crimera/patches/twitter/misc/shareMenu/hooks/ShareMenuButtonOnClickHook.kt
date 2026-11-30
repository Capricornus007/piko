/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.misc.shareMenu.hooks

import app.crimera.patches.twitter.entity.decoder.TWEET_ITEM_CLASS_NAME
import app.crimera.patches.twitter.entity.decoder.decoderEntity
import app.crimera.patches.twitter.misc.shareMenu.fingerprints.ShareMenuButtonFuncCallFingerprint
import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.Constants.NATIVE_DESCRIPTOR
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.indexOfFirstInstruction
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

internal const val EXTENSION_CLASS_NAME = "${NATIVE_DESCRIPTOR}/ButtonPressHandler;->"

@Suppress("unused")
val shareMenuButtonOnClickHook =
    patch(
        description = "Hook required to configure share menu onclick action",
    ) {
        compatibleWith(COMPATIBILITY_X)
        dependsOn(decoderEntity)

        execute {
            // 2026-12-01（X 12.48.0）：舊 long-press share menu 子系統已由 URT
            // post options 取代，此 hook 的錨點消失（詳見 FuncCallFingerprint 註解）。
            // 讓它在 12.48 安全 no-op，避免連帶 externalDownloader / nativeDownloader
            // 等依赖它的 patch 全數失敗；功能在 12.48 由新版 URT 自帶。
            try {

                ShareMenuButtonFuncCallFingerprint.apply {

                    val isStaticMethod = AccessFlags.STATIC.isSet(method.accessFlags)

                    method.apply {
                        var tweetObjectParameter = parameters.indexOfFirst { it.type == TWEET_ITEM_CLASS_NAME }
                        // If it is not a static function, then we need to increase the parameter count by one.
                        if (!isStaticMethod) {
                            tweetObjectParameter += 1
                        }

                        val contextIfEqzIndex = indexOfFirstInstruction(Opcode.IF_EQZ)
                        val contextRegister = getInstruction(contextIfEqzIndex).registersUsed[0]

                        val buttonEnumPressCheckIndex = indexOfFirstInstruction(contextIfEqzIndex, Opcode.IF_NE)
                        val buttonPressedRegister = getInstruction(buttonEnumPressCheckIndex).registersUsed[0]

                        val nextInstructionIndex = contextIfEqzIndex + 1
                        val nextInstruction = getInstruction(nextInstructionIndex)
                        val freeRegister = nextInstruction.registersUsed[0]

                        addInstructionsWithLabels(
                            nextInstructionIndex,
                            """
                            invoke-static {v$buttonPressedRegister}, ${EXTENSION_CLASS_NAME}isButtonPressed(Ljava/lang/Object;)Z
                            move-result v$freeRegister
                            if-eqz v$freeRegister, :piko
                            move-object/from16 v$freeRegister, p$tweetObjectParameter
                            invoke-static {v$contextRegister,v$buttonPressedRegister,v$freeRegister}, ${EXTENSION_CLASS_NAME}buttonPressAction(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/Object;)V
                            return-void
                            """.trimIndent(),
                            ExternalLabel("piko", nextInstruction),
                        )
                    }
                }
            } catch (e: Exception) {
                println("ShareMenuButtonOnClickHook: 12.48 URT 架構，舊 share menu hook 略過: ${e.message}")
            }
        }
    }
