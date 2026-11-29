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
            val imageFieldName =
                ExtMediaGetImageMethodFinder.getFieldName(
                    ExtMediaGetImageMethodFinder.method
                        .instructions
                        .last {
                            it.opcode ==
                                Opcode.IGET_OBJECT
                        }.location.index,
                )
            ExtMediaGetImageFingerprint.changeFirstString(imageFieldName)
// ------------
            val mediaResolutionFieldName =
                ExtMediaGetSensitiveMediaCategoriesFingerprint.classDef.fields
                    .first {
                        it.type ==
                            MediaResolutionToStringFingerprint.classDef.type
                    }.name

            ExtMediaHighResolutionFingerprint.changeFirstString(mediaResolutionFieldName)
        }
    }
