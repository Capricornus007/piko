/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.twitter.misc.bringbacktwitter

import app.crimera.patches.twitter.utils.Constants.COMPATIBILITY_X
import app.crimera.utils.replaceStringsInFile
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patches.all.misc.resources.addAppResources
import app.morphe.patches.all.misc.resources.addResourcesPatch
import app.morphe.util.ResourceGroup
import app.morphe.util.asSequence
import app.morphe.util.copyResources
import app.morphe.util.findElementByAttributeValueOrThrow
import org.w3c.dom.Element

@Suppress("unused")
val bringBackTwitterPatch =
    patch(
        name = "Bring back twitter",
        description = "Bring back old twitter logo and name",
        default = false,
    ) {
        compatibleWith(COMPATIBILITY_X)
        category("Old patches")

        dependsOn(addResourcesPatch)

        execute {
            addAppResources("twitter-bring-back")

            // region Change app name

            document("AndroidManifest.xml").use { document ->
                val application = document.getElementsByTagName("application").item(0) as Element
                application.setAttribute("android:label", "Twitter")
            }

            // endregion

            // region Change app icons

            val mipmapIcons =
                arrayOf(
                    "ic_launcher_twitter.webp",
                    "ic_launcher_twitter_round.webp",
                    "ic_launcher_twitter_foreground.webp",
                )

            val drawableIcons =
                arrayOf(
                    "ic_vector_twitter.xml",
                    "ic_vector_x.xml",
                    "ic_vector_home.xml",
                    "ic_vector_twitter_white.xml",
                    "ic_vector_home_stroke.xml",
                    "splash_screen_icon.xml",
                )

            val sizes =
                arrayOf(
                    "xxxhdpi",
                    "xxhdpi",
                    "xhdpi",
                    "hdpi",
                    "mdpi",
                )

            // drawable icons
            sizes
                .map { "drawable-$it" }
                .plus("drawable")
                .map {
                    if (it == "drawable") {
                        ResourceGroup(it, *drawableIcons)
                    } else {
                        ResourceGroup(it, "ic_stat_twitter.webp")
                    }
                }.forEach {
                    copyResources("twitter/bringbacktwitter", it)
                }

            // mipmap icons
            sizes
                .map { "mipmap-$it" }
                .map {
                    if (it == "mipmap-xxhdpi") {
                        ResourceGroup(it, *mipmapIcons.plus("fg_launcher_twitter.webp"))
                    } else {
                        ResourceGroup(it, *mipmapIcons)
                    }
                }.forEach {
                    copyResources("twitter/bringbacktwitter", it)
                }

            // endregion

            // region Bring back twitter blue
            val twitterBlueColor = "@color/twitter_blue"
            // 2026-11-26：這兩個舊 layout 已從 12.46.1-prod 移除（#58 實錘
            // ocf_twitter_logo.xml FileNotFoundException）；tint 注入是錦上添花，
            // 資源不存在就跳過，不能拖累整個 Bring back twitter patch 及其依賴。
            // document() 拋裸 FileNotFoundException，catch Throwable 兜住所有包裝變體。
            for (_legacyLayout in listOf("res/layout/ocf_twitter_logo.xml", "res/layout/channels_toolbar_main.xml")) {
                try {
                    document(_legacyLayout).use {
                        val imageView = it.getElementsByTagName("ImageView").item(0) as Element
                        imageView.setAttribute("app:tint", twitterBlueColor)
                    }
                } catch (t: Throwable) {
                    println("Bring back twitter: $_legacyLayout tint 注入跳過：${t::class.simpleName}: ${t.message}")
                }
            }

            document("res/values/colors.xml").use {
                it
                    .getElementsByTagName("color")
                    .asSequence()
                    .find { color ->
                        (color as Element).getAttribute("name") == "ic_launcher_background"
                    }?.textContent = twitterBlueColor
            }

            // Splashscreen to blue
            // 12.46.1：舊的 Theme.LaunchScreen 已被移除，Manifest 的 MainActivity
            // 現在用 @style/Theme.X.SplashScreen（jadx res/values/styles.xml:5201 實錘，
            // 其 <item name="windowSplashScreenBackground">@color/appBackground</item>
            // 在 5205）；改寫該 style 才能把啟動畫面背景換成 twitter blue。
            document("res/values/styles.xml").use { document ->
                val styleElement =
                    document.childNodes.findElementByAttributeValueOrThrow(
                        "name",
                        "Theme.X.SplashScreen",
                    )

                val itemElement =
                    styleElement.childNodes.findElementByAttributeValueOrThrow(
                        "name",
                        "windowSplashScreenBackground",
                    )
                itemElement.textContent = twitterBlueColor
            }
            // endregion

            /*
             * Instead of defining strings in the map, replaces texts directly.
             * Reason: https://t.me/pikopatches/1/17339
             */
            replaceStringsInFile(
                ResourceGroup("values-ja", "strings.xml", "arrays.xml"),
                replacements =
                    mapOf(
                        "X" to "Twitter",
                        "ポスト" to "ツイート",
                    ),
            )

            // endregion
        }
    }
