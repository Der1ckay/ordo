/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.vault

import android.net.Uri
import coil.ImageLoader
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import me.zhanghai.android.files.coil.VideoFrameFetcher

/** A video thumbnail source backed by the vault's read-only, streaming-decrypted provider. */
data class VaultVideoThumbnail(val uri: Uri)

class VaultVideoThumbnailFetcher(
    private val data: VaultVideoThumbnail,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult =
        VideoFrameFetcher(options) {
            setDataSource(options.context, data.uri)
        }.fetch()

    class Factory : Fetcher.Factory<VaultVideoThumbnail> {
        override fun create(
            data: VaultVideoThumbnail,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = VaultVideoThumbnailFetcher(data, options)
    }
}
