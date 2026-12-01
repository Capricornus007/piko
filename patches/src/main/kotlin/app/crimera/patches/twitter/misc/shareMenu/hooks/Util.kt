/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.misc.shareMenu.hooks

import app.crimera.patches.twitter.utils.is_11_92_or_greater
import app.crimera.patches.twitter.misc.shareMenu.fingerprints.addAction
import app.crimera.patches.twitter.utils.enableSettings

fun shareMenuButtonInjection(
    actionName: String,
    prefFunctionName: String,
    stringId: String,
    iconId: String,
    statusFunctionName: String,
) {
    // Add action
    val buttonActionReference = addAction(actionName)

    // Register button
    registerButton(buttonActionReference, prefFunctionName)

    // X 12.48 URT 架構：舊 com.twitter.tweet/action/legacy 的 setText/icon fingerprint
    // 已消失；label 由 t0.d map / enum.toString() 提供，icon 走 default fallback。
    // 選項本身仍由 registerButton 注入 z.b()、點擊由 z.g() handler 處理，功能完整。
    if (!is_11_92_or_greater) {
        setButtonText(actionName, stringId)
        setButtonIcon(actionName, iconId)
    }

    enableSettings(statusFunctionName)
}
