/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.logging.responseLogging

import app.crimera.patches.twitter.misc.settings.settingsPatch
import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.Constants.PATCHES_DESCRIPTOR
import app.crimera.patches.twitter.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch

internal const val JACKSON_CLASS = "/fasterxml/jackson/core/"

internal object InputStreamFingerprint : Fingerprint(
    definingClass = JACKSON_CLASS,
    returnType = JACKSON_CLASS,
    parameters = listOf("Ljava/io/InputStream")
)

@Suppress("unused")
val responseLoggingPatch =
    patch(
        name = "Log server response",
        description = "Log json responses received from server",
        // Capricornus007 fork: 此舊補丁只針對 12.19.1（COMPATIBILITY_X），
        // 在 --force 修補新版時仍會被套用且 fingerprint 已失效（run 51645893676
        // 在 12.49.0-alpha.03 失敗：ERROR: Failed: Log server response）。
        // 預設改為停用，保留給明確需要它的 12.19.1 使用者手動啟用。
        default = false,
    ) {
        compatibleWith(COMPATIBILITY_X)
        category("Old patches")
        dependsOn(settingsPatch)

        execute {

            InputStreamFingerprint.method.addInstructions(
                0,
                """
                invoke-static {p1}, $PATCHES_DESCRIPTOR/loggers/ResponseLogger;->saveInputStream(Ljava/io/InputStream;)Ljava/io/InputStream;
                move-result-object p1
                """.trimIndent(),
            )
            enableSettings("serverResponseLogging")

            enableSettings("serverResponseLoggingOverwriteFile")
        }
    }
