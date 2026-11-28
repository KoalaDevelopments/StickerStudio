package com.koaladevelopments.stickerstudio.editor

import android.content.Context
import com.koaladevelopments.stickerstudio.domain.ImageFile
import java.io.File
import java.util.UUID

/** Where sticker files live on disk: filesDir/stickers/<pack id>/. */
// ponytail: app-side folder until the core persistence (#3) owns file storage.
object StickerStorage {
    fun folder(context: Context, packId: UUID) = File(context.filesDir, "stickers/$packId").apply { mkdirs() }

    fun file(context: Context, packId: UUID, image: ImageFile) = File(folder(context, packId), image.fileName)
}
