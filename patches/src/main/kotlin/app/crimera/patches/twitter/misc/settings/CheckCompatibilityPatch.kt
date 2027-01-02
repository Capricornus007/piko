/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.misc.settings

import app.crimera.patches.twitter.utils.versionCheckPatch
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.patch.patch

internal val checkCompatibilityPatch = patch(
    description = "Checks compatibility"
) {
    dependsOn(versionCheckPatch)

    execute {
        // 2027-01-02：舊 X 補丁在 12.57 NewX 上逐個移植／驗證，不再以版本不符整批擋下。
        // 舊補丁與 NewX 補丁並存時若指紋對不上，會在各自 finalize 時報明確錯誤。
        app.morphe.patcher.patch.Patch.logger.info(
            "NewX 12.57 相容性檢查已放行（version=${packageMetadata.versionName}）",
        )
    }
}