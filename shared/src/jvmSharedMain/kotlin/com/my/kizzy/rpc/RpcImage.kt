/*
 *
 *  ******************************************************************
 *  *  * Copyright (C) 2022
 *  *  * RpcImage.kt is part of Kizzy
 *  *  *  and can not be copied and/or distributed without the express
 *  *  * permission of yzziK(Vaibhav)
 *  *  *****************************************************************
 *
 *
 */

package com.my.kizzy.rpc

/**
 * Modified by Zion Huang
 */
sealed class RpcImage {
    abstract suspend fun resolveImage(resolveExternalImage: suspend (String) -> String?): String?

    class DiscordImage(val image: String) : RpcImage() {
        override suspend fun resolveImage(resolveExternalImage: suspend (String) -> String?): String {
            return if (image.startsWith("http")) image else "mp:$image"
        }
    }

    class ExternalImage(
        val image: String,
        private val fallbackDiscordAsset: String? = null,
    ) : RpcImage() {
        override suspend fun resolveImage(resolveExternalImage: suspend (String) -> String?): String? {
            val asset = ArtworkCache.getOrFetch(image) { resolveExternalImage(image) }
            return when {
                asset != null -> if (asset.startsWith("http") || asset.startsWith("mp:")) asset else "mp:$asset"
                // A raw URL is not an asset key. Discord resolves keys only, and an
                // activity carrying one it cannot resolve is dropped whole: the log
                // says "presence sent" and no card ever appears. A card with the
                // application's own icon is the right answer to a cover that could
                // not be mirrored, so this returns null and the caller sends no
                // assets at all.
                else -> fallbackDiscordAsset
                    ?.takeIf { !it.startsWith("http") }
                    ?.let { if (it.startsWith("mp:")) it else "mp:$it" }
            }
        }
    }
}
