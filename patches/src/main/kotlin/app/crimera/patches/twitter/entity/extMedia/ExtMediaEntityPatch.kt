/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.entity.extMedia

import app.crimera.utils.changeFirstString
import app.crimera.utils.changeStringAt
import app.crimera.utils.getFieldName
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.util.indexOfFirstInstruction
import com.android.tools.smali.dexlib2.Opcode

val extMediaEntityPatch =
    patch(
        description = "For extended media entity reflection",
    ) {
        execute {

            // 2026-11-30: X 12.46.1 把 com/twitter/... 改成 com/x/... 且 R8 混淆類名，
            // 舊指紋 (returnType Z + strings url/video_download) 再也匹配不到 → 整包紅，
            // 連坐 Native translator / Share Tweet as Image。改為容錯：
            //   1. 舊指紋還在 → 照原邏輯注入（向後兼容 12.45.x）
            //   2. 找不到 → 用 12.46.1 實測欄位：item 本身就是 MediaContentVideo(y4)，
            //      variants list 欄位為 "e"（見 extension getVideos() fallback）
            //      → 直接把 "fieldname" 設成自身（反射 item 自己）、"c" 設成 "e"。
            try {
                MediaOptionSheetMediaListVideoDownloaderImplDownloadMethodFingerprint.method.apply {
                    val firstIGetObjectIndex = indexOfFirstInstruction(Opcode.IGET_OBJECT)
                    val videoInfoFieldName =
                        MediaOptionSheetMediaListVideoDownloaderImplDownloadMethodFingerprint.getFieldName(
                            firstIGetObjectIndex,
                        )
                    ExtMediaGetVideosFingerprint.changeFirstString(videoInfoFieldName)

                    val secondIGetObjectIndex = indexOfFirstInstruction(firstIGetObjectIndex + 1, Opcode.IGET_OBJECT)
                    val videoVariantsFieldName =
                        MediaOptionSheetMediaListVideoDownloaderImplDownloadMethodFingerprint.getFieldName(
                            secondIGetObjectIndex,
                        )
                    ExtMediaGetVideosFingerprint.changeStringAt(1, videoVariantsFieldName)
                }
            } catch (e: Exception) {
                println("ExtMediaEntityPatch: 舊指紋在 12.46.1 失效，改用已知欄位 e（影片下載 fallback）")
                // extension getVideos() 的 "fieldname" 槽：12.46.1 改成反射自身欄位無意義，
                // 直接給一個必定存在的欄位名讓 changeFirstString 有東西可寫；
                // extension fallback 會忽略它並用 getField("e")。
                ExtMediaGetVideosFingerprint.changeFirstString("e")
                ExtMediaGetVideosFingerprint.changeStringAt(1, "e")
            }

            // ------------
            // 2026-12-01（X 12.48.0）：舊 JsonAppStoreData class 已物理移除，
            // 舊 finder 指紋 match 不到。仿 getVideos 的容錯： finder 還在就照舊
            // 抽欄位名；失效時用 12.48 實測欄位 c（v4/s4 的 imageUrl，見
            // extension fallback），讓圖片下載不因指紋失配整包紅。
            val imageFieldName =
                try {
                    ExtMediaGetImageMethodFinder.getFieldName(
                        ExtMediaGetImageMethodFinder.method
                            .instructions
                            .last { it.opcode == Opcode.IGET_OBJECT }.location.index,
                    )
                } catch (e: Exception) {
                    println("ExtMediaEntityPatch: 舊 image finder 在 12.48 失效，改用已知欄位 c")
                    "c"
                }
            ExtMediaGetImageFingerprint.changeFirstString(imageFieldName)
// ------------
            // 2026-12-01（X 12.48.0）：SensitiveMediaCategories / MediaResolutionToString
            // 兩個 com/twitter/* class 都已物理移除。仿前面兩段的容錯：舊 class 還在
            // 就照舊抽欄位名；失效時用 12.48 實測欄位 e（v4/s4 的 size 欄位，
            // com.x.media.layout.u 有 a/b=寬高，見 v4.java:201-203）。
            val mediaResolutionFieldName =
                try {
                    ExtMediaGetSensitiveMediaCategoriesFingerprint.classDef.fields
                        .first {
                            it.type == MediaResolutionToStringFingerprint.classDef.type
                        }.name
                } catch (e: Exception) {
                    println("ExtMediaEntityPatch: 舊 resolution class 在 12.48 失效，改用已知欄位 e")
                    "e"
                }

            ExtMediaHighResolutionFingerprint.changeFirstString(mediaResolutionFieldName)
        }
    }
