/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.timeline.live

import app.crimera.patches.twitter.misc.settings.settingsPatch
import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.patches.twitter.utils.Constants.PREF_DESCRIPTOR
import app.crimera.patches.twitter.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode

// 2026-11-27 覆核推翻先前 no-op 判斷（見 /tmp/recheck_livethreads.md）：
// Fleets/Live Threads 未被物理移除，而是改名搬遷為 Fleetline / Spaces bar。
// 舊 JsonFleetsTimelineResponse → com.x.http.spaces.FleetlineApiResponse(r0)，
// 渲染為 com.x.spaces.ui.home.o 的 Spaces bar 橫條；三方證據（jadx+dex+UI 入口）俱在。
//
// 2026-12-01（X 12.48.0）：q 被掏空成 ContinuationImpl，mapper 搬到
// com.x.spaces.bar.w.f(ApiFleetThread=com.x.http.spaces.i, Map, Map):e；
// 唯一呼叫端 w.java:183-186 仍有 if-null 守衛，回 null 即可清空 fetch/cache。
// 舊 clock.d.J 靜態 filter 已不復存在，改認 kotlin.text.l.g0（blank 檢查）。
private object SpacesBarThreadMapperFingerprint : Fingerprint(
    definingClass = "Lcom/x/spaces/bar/w;",
    name = "f",
    returnType = "Lcom/x/spaces/model/e;",
    parameters =
        listOf(
            "Lcom/x/http/spaces/i;",
            "Ljava/util/Map;",
            "Ljava/util/Map;",
        ),
    filters =
        listOf(
            methodCall(
                opcode = Opcode.INVOKE_INTERFACE,
                definingClass = "Ljava/util/Map;",
                name = "get",
            ),
            methodCall(
                opcode = Opcode.INVOKE_STATIC,
                definingClass = "Lkotlin/text/l;",
                name = "g0",
            ),
        ),
)

@Suppress("unused")
val hideLiveThreadsPatch =
    patch(
        name = "Hide Live Threads",
    ) {
        compatibleWith(COMPATIBILITY_X)
        category("Old patches")
        dependsOn(settingsPatch)

        execute {
            val method = SpacesBarThreadMapperFingerprint.method
            val first = method.instructions.first()

            // 方法開頭插入：開關開啟 → 直接回傳 null（呼叫端 w.java:183-186 的
            // if-null 守衛已有「略過此 item」語意）。v0 在原 idx 0 會被
            // 還原，故此處借用 v0 存 boolean 安全。
            method.addInstructionsWithLabels(
                0,
                """
                invoke-static {}, $PREF_DESCRIPTOR;->hideLiveThreads()Z
                move-result v0
                if-eqz v0, :piko_show
                const/4 v0, 0
                return-object v0
                """.trimIndent(),
                ExternalLabel("piko_show", first),
            )

            enableSettings("hideLiveThreads")
        }
    }
