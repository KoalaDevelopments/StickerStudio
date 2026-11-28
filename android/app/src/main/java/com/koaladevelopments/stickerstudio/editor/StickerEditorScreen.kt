package com.koaladevelopments.stickerstudio.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.koaladevelopments.kodevui.KODevAppBar
import com.koaladevelopments.kodevui.KODevButton
import com.koaladevelopments.kodevui.KODevButtonVariant
import com.koaladevelopments.kodevui.KODevCard
import com.koaladevelopments.kodevui.KODevIconButton
import com.koaladevelopments.kodevui.KODevIcons
import com.koaladevelopments.kodevui.KODevSpace
import com.koaladevelopments.kodevui.KODevTag
import com.koaladevelopments.kodevui.KODevTheme
import com.koaladevelopments.kodevui.KODevToast
import com.koaladevelopments.kodevui.KODevToastTone
import com.koaladevelopments.kodevui.KODevType
import com.koaladevelopments.stickerstudio.domain.Sticker
import com.koaladevelopments.stickerstudio.domain.WhatsAppLimits
import com.koaladevelopments.stickerstudio.media.StaticStickerEncoder
import com.koaladevelopments.stickerstudio.media.StickerTooLargeException
import com.koaladevelopments.stickerstudio.packs.PackRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Step(val title: String) {
    Source("Escolher imagem"), Crop("Recortar"), Background("Fundo"), Text("Texto"), Emojis("Emojis")
}

private val SUGGESTIONS = listOf(
    "😂", "❤️", "😍", "🥰", "😊", "😎", "🤔", "😢", "😭", "😡", "👍", "👏",
    "🙏", "🎉", "🔥", "💯", "😴", "🤯", "🥳", "😱", "🤣", "😘", "😅", "👀",
)

/**
 * Creates a static sticker in steps: source, crop, background, text, emojis.
 * Going back keeps what was done. Saves through the core encoder (512x512 WebP).
 */
@Composable
fun StickerEditorScreen(repository: PackRepository, packId: UUID, onDone: () -> Unit) {
    val c = KODevTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(Step.Source) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var crop by remember { mutableStateOf(CropState()) }
    val emojis = remember { mutableStateListOf(SUGGESTIONS[0]) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun picked(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            bitmap = withContext(Dispatchers.IO) { decode(context, uri) } ?: return@launch
            crop = CropState()
            step = Step.Crop
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), ::picked)
    val cameraFile = remember { File(context.cacheDir, "camera/photo.jpg").apply { parentFile?.mkdirs() } }
    val cameraUri = remember { FileProvider.getUriForFile(context, "${context.packageName}.camera", cameraFile) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) picked(cameraUri) }

    val back = { if (step == Step.Source) onDone() else step = Step.entries[step.ordinal - 1] }
    BackHandler(onBack = back)

    fun save() {
        val source = bitmap ?: return
        saving = true
        scope.launch {
            try {
                val cropped = crop(source, crop)
                val file = File(StickerStorage.folder(context, packId), "${UUID.randomUUID()}.webp")
                val image = StaticStickerEncoder.encode(cropped, file)
                val pack = repository.packs.value.firstOrNull { it.id == packId } ?: return@launch
                repository.save(pack.copy(stickers = pack.stickers + Sticker(image = image, emojis = emojis.toList())))
                onDone()
            } catch (_: StickerTooLargeException) {
                error = "A imagem ficou grande demais para uma figurinha. Tente recortar uma área menor."
            } catch (_: Exception) {
                error = "Não deu para salvar a figurinha. Tente de novo."
            } finally {
                saving = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize()) {
            KODevAppBar(step.title, leading = {
                if (step == Step.Source) KODevIconButton(KODevIcons.close, "Cancelar", onDone)
                else KODevIconButton(KODevIcons.arrowLeft, "Voltar", back)
            })
            Column(
                Modifier.weight(1f).padding(KODevSpace.space4),
                verticalArrangement = Arrangement.spacedBy(KODevSpace.space6),
            ) {
                Text("PASSO ${step.ordinal + 1} DE ${Step.entries.size}", style = KODevType.caption, color = c.inkMuted)
                when (step) {
                    Step.Source -> {
                        Text("De onde vem a figurinha?", style = KODevType.headingSmall, color = c.inkAccent)
                        KODevButton("Galeria", {
                            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }, block = true)
                        KODevButton("Câmera", { camera.launch(cameraUri) }, variant = KODevButtonVariant.Secondary, block = true)
                    }
                    Step.Crop -> bitmap?.let {
                        CropStep(it, crop) { crop = it }
                        Text(
                            "Use dois dedos para ampliar e arraste para enquadrar.",
                            style = KODevType.caption.copy(letterSpacing = 0.sp), color = c.inkMuted,
                        )
                    }
                    Step.Background -> {
                        Preview(bitmap, crop)
                        ComingSoon("A remoção automática do fundo, com borracha e pincel para corrigir, entra assim que o motor do app estiver pronto. Por enquanto a figurinha mantém o fundo.")
                    }
                    Step.Text -> {
                        Preview(bitmap, crop)
                        ComingSoon("Texto com fonte, cor e contorno, e o contorno branco da figurinha, entram assim que o motor do app estiver pronto.")
                    }
                    Step.Emojis -> {
                        Preview(bitmap, crop)
                        EmojiPicker(emojis)
                    }
                }
            }
            if (step != Step.Source) {
                KODevButton(
                    when {
                        step != Step.Emojis -> "Próximo"
                        saving -> "Salvando..."
                        else -> "Salvar figurinha"
                    },
                    onClick = { if (step == Step.Emojis) save() else step = Step.entries[step.ordinal + 1] },
                    block = true,
                    enabled = !saving && !(step == Step.Emojis && emojis.isEmpty()),
                    modifier = Modifier.padding(KODevSpace.space4),
                )
            }
        }
        error?.let { text ->
            androidx.compose.runtime.LaunchedEffect(text) {
                kotlinx.coroutines.delay(4000)
                error = null
            }
            KODevToast(text, Modifier.align(Alignment.BottomCenter).padding(KODevSpace.space4), tone = KODevToastTone.Danger)
        }
    }
}

@Composable
private fun Preview(bitmap: Bitmap?, state: CropState) {
    val cropped = remember(bitmap, state) { bitmap?.let { crop(it, state) }?.asImageBitmap() } ?: return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(cropped, "Prévia da figurinha", Modifier.size(160.dp).background(KODevTheme.colors.bgRaised))
    }
}

@Composable
private fun ComingSoon(text: String) {
    KODevCard {
        Column(verticalArrangement = Arrangement.spacedBy(KODevSpace.space2)) {
            KODevTag("Em breve")
            Text(text, style = KODevType.body, color = KODevTheme.colors.inkMuted)
        }
    }
}

/** 1 to 3 emojis for WhatsApp's sticker search. The first suggestion comes selected so the flow never stalls. */
@Composable
internal fun EmojiPicker(selected: MutableList<String>) {
    val c = KODevTheme.colors
    val max = WhatsAppLimits.EMOJIS_PER_STICKER.last
    Column(verticalArrangement = Arrangement.spacedBy(KODevSpace.space2)) {
        Text("EMOJIS (${selected.size} DE $max)", style = KODevType.caption.copy(fontWeight = FontWeight.Bold))
        Text("Ajudam a achar a figurinha na busca do WhatsApp.", style = KODevType.caption.copy(letterSpacing = 0.sp), color = c.inkMuted)
        // Plain rows, not a lazy grid: 24 cells, and callers may scroll.
        // Picked emojis outside the suggestions come first, so they can be unpicked.
        (selected.filterNot { it in SUGGESTIONS } + SUGGESTIONS).chunked(6).forEach { row ->
            Row {
                row.forEach { emoji ->
                    val on = emoji in selected
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .then(if (on) Modifier.background(c.bgRaised).border(2.dp, c.accent) else Modifier)
                            .toggleable(on, enabled = on || selected.size < max, role = Role.Checkbox) {
                                if (on) selected.remove(emoji) else selected.add(emoji)
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text(emoji, fontSize = 28.sp) }
                }
                repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Upright pixels at most 2048 px on the long side, so memory stays bounded. */
private fun decode(context: Context, uri: Uri): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val factor = minOf(1f, 2048f / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize((info.size.width * factor).toInt(), (info.size.height * factor).toInt())
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        // ponytail: API 26-27 skip EXIF rotation; add androidx.exifinterface if camera photos come out sideways there.
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) }
    }
}.getOrNull()
