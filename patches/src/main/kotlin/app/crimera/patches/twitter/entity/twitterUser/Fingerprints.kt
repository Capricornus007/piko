/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.entity.twitterUser

import app.crimera.patches.twitter.utils.Constants.ENTITY_DESCRIPTOR
import app.morphe.patcher.Fingerprint

private const val ENTITY_CLASS = "${ENTITY_DESCRIPTOR}TwitterUser;"
// 2026-12-01（X 12.48.0）：toString 欄位改名——fastfollowersCount→canMediaTag、
// favoritesCount→favouritesCount、articlesCount/lastUpdated 移除。
// 三個字串必須在同一個 toString 方法內：12.48 的新 TwitterUser.toString
// （classes5.dex）同時含 favouritesCount / statusesCount；mediaCount 在
// 另一個 dex 的無關 class，不可用。
val STRING_LIST =
    listOf(
        ", statusesCount=",
        ", favouritesCount=",
    )

internal object GetStatusCountExtension : Fingerprint(
    definingClass = ENTITY_CLASS,
    name = "getStatusCount",
)

internal object GetMediaCountExtension : Fingerprint(
    definingClass = ENTITY_CLASS,
    name = "getMediaCount",
)

internal object GetLikesCountExtension : Fingerprint(
    definingClass = ENTITY_CLASS,
    name = "getLikesCount",
)

internal object GetArticleCountExtension : Fingerprint(
    definingClass = ENTITY_CLASS,
    name = "getArticleCount",
)

internal object GetFastFollowersCountExtension : Fingerprint(
    definingClass = ENTITY_CLASS,
    name = "getFastFollowersCount",
)

internal object GetLastUpdatedAtExtension : Fingerprint(
    definingClass = ENTITY_CLASS,
    name = "getLastUpdatedAt",
)

object TwitterUserToStringFingerprint : Fingerprint(
    name = "toString",
    strings = STRING_LIST,
)
