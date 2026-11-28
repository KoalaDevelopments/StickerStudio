package com.koaladevelopments.stickerstudio.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.koaladevelopments.kodevui.KODevAppBar
import com.koaladevelopments.kodevui.KODevButton
import com.koaladevelopments.kodevui.KODevCard
import com.koaladevelopments.kodevui.KODevIconButton
import com.koaladevelopments.kodevui.KODevIcons
import com.koaladevelopments.kodevui.KODevSpace
import com.koaladevelopments.kodevui.KODevTag
import com.koaladevelopments.kodevui.KODevTheme
import com.koaladevelopments.kodevui.KODevType
import com.koaladevelopments.stickerstudio.domain.WhatsAppLimits
import com.koaladevelopments.stickerstudio.packs.PackRepository
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AnimatedStep(val title: String) {
    Source("Escolher vídeo ou GIF"), Trim("Cortar trecho"), Crop("Recortar"), Text("Texto"), Emojis("Emojis")
}

/** A picked video or GIF and its length in milliseconds. */
private data class AnimatedSource(val uri: Uri, val isGif: Boolean, val durationMs: Long)

private const val MAX_MS = WhatsAppLimits.MAX_ANIMATION_DURATION_MS.toLong()

/**
 * Creates an animated sticker in steps: source (video or GIF), trim (up to 10 s),
 * crop, text, emojis. Saving needs the core animated encoder (#6).
 */
@Composable
fun AnimatedEditorScreen(repository: PackRepository, packId: UUID, onDone: () -> Unit) {
    val c = KODevTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(AnimatedStep.Source) }
    var source by remember { mutableStateOf<AnimatedSource?>(null) }
    var startMs by remember { mutableStateOf(0L) }
    var lengthMs by remember { mutableStateOf(3_000L) }
    var poster by remember { mutableStateOf<Bitmap?>(null) }
    var crop by remember { mutableStateOf(CropState()) }
    val emojis = remember { mutableStateListOf("😂") }
    var error by remember { mutableStateOf<String?>(null) }
    val endMs = minOf(startMs + lengthMs, source?.durationMs ?: 0)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val picked = withContext(Dispatchers.IO) { load(context, uri) }
            if (picked == null) {
                error = "Escolha um vídeo ou um GIF. Fotos comuns vão em packs estáticos."
                return@launch
            }
            source = picked
            startMs = 0
            lengthMs = minOf(picked.durationMs, 3_000)
            error = null
            step = AnimatedStep.Trim
        }
    }
    LaunchedEffect(source, startMs) {
        val current = source ?: return@LaunchedEffect
        poster = withContext(Dispatchers.IO) { frame(context, current, startMs) }
    }

    val back = { if (step == AnimatedStep.Source) onDone() else step = AnimatedStep.entries[step.ordinal - 1] }
    BackHandler(onBack = back)

    Column(Modifier.fillMaxSize().background(c.bg)) {
        KODevAppBar(step.title, leading = {
            if (step == AnimatedStep.Source) KODevIconButton(KODevIcons.close, "Cancelar", onDone)
            else KODevIconButton(KODevIcons.arrowLeft, "Voltar", back)
        })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(KODevSpace.space4),
            verticalArrangement = Arrangement.spacedBy(KODevSpace.space6),
        ) {
            Text("PASSO ${step.ordinal + 1} DE ${AnimatedStep.entries.size}", style = KODevType.caption, color = c.inkMuted)
            when (step) {
                AnimatedStep.Source -> {
                    Text("Escolha um vídeo ou GIF", style = KODevType.headingSmall, color = c.inkAccent)
                    Text("Você corta um trecho de até 10 segundos no próximo passo.", style = KODevType.body, color = c.inkMuted)
                    KODevButton("Galeria", {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    }, block = true)
                    error?.let { Text(it, style = KODevType.caption.copy(letterSpacing = 0.sp), color = c.danger) }
                }
                AnimatedStep.Trim -> source?.let { current ->
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(c.bgRaised).semantics { contentDescription = "Prévia do trecho" }) {
                        if (current.isGif) {
                            // ponytail: GIFs preview as their first frame; animate when the core decoder (#6) lands.
                            poster?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
                        } else {
                            LoopingVideo(current.uri, startMs, endMs)
                        }
                    }
                    val sliderColors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.border)
                    Text("INÍCIO: ${seconds(startMs)}", style = KODevType.caption.copy(fontWeight = FontWeight.Bold))
                    Slider(
                        startMs.toFloat(), { startMs = it.toLong() },
                        valueRange = 0f..maxOf(0f, current.durationMs - 500f), colors = sliderColors,
                        modifier = Modifier.semantics { contentDescription = "Início do trecho" },
                    )
                    Text("DURAÇÃO: ${seconds(endMs - startMs)} DE ATÉ ${seconds(MAX_MS)}", style = KODevType.caption.copy(fontWeight = FontWeight.Bold))
                    Slider(
                        lengthMs.toFloat(), { lengthMs = it.toLong() },
                        valueRange = 500f..maxOf(500f, minOf(MAX_MS, current.durationMs).toFloat()), colors = sliderColors,
                        modifier = Modifier.semantics { contentDescription = "Duração do trecho" },
                    )
                    Text(
                        "O WhatsApp aceita até 10 segundos e termina a animação no primeiro quadro, então comece num quadro que represente bem a figurinha.",
                        style = KODevType.caption.copy(letterSpacing = 0.sp), color = c.inkMuted,
                    )
                }
                AnimatedStep.Crop -> poster?.let {
                    CropStep(it, crop) { crop = it }
                    Text(
                        "O recorte vale para o trecho todo. Use dois dedos para ampliar e arraste para enquadrar.",
                        style = KODevType.caption.copy(letterSpacing = 0.sp), color = c.inkMuted,
                    )
                }
                AnimatedStep.Text -> KODevCard {
                    Column(verticalArrangement = Arrangement.spacedBy(KODevSpace.space2)) {
                        KODevTag("Em breve")
                        Text("Texto fixo por cima da animação entra assim que o motor do app estiver pronto.", style = KODevType.body, color = c.inkMuted)
                    }
                }
                AnimatedStep.Emojis -> EmojiPicker(emojis)
            }
        }
        if (step != AnimatedStep.Source) {
            Column(Modifier.padding(KODevSpace.space4), verticalArrangement = Arrangement.spacedBy(KODevSpace.space2)) {
                // ponytail: saving waits for the core animated encoder (#6).
                KODevButton(
                    if (step == AnimatedStep.Emojis) "Salvar figurinha" else "Próximo",
                    onClick = {
                        if (step == AnimatedStep.Trim) crop = CropState()
                        step = AnimatedStep.entries[step.ordinal + 1]
                    },
                    block = true,
                    enabled = step != AnimatedStep.Emojis,
                )
                if (step == AnimatedStep.Emojis) {
                    Text(
                        "Salvar figurinha animada chega com o conversor de animação do app.",
                        style = KODevType.caption.copy(letterSpacing = 0.sp), color = c.inkMuted,
                    )
                }
            }
        }
    }
}

/** Loops [startMs] to [endMs] of a video, muted, with no controls. */
@Composable
private fun LoopingVideo(uri: Uri, startMs: Long, endMs: Long) {
    var view by remember { mutableStateOf<VideoView?>(null) }
    AndroidView(
        factory = { context ->
            VideoView(context).apply {
                setOnPreparedListener { it.setVolume(0f, 0f); it.isLooping = false; start() }
                setVideoURI(uri)
                view = this
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
    LaunchedEffect(view, startMs, endMs) {
        val video = view ?: return@LaunchedEffect
        video.seekTo(startMs.toInt())
        video.start()
        while (true) {
            if (video.currentPosition >= endMs || !video.isPlaying) {
                video.seekTo(startMs.toInt())
                video.start()
            }
            delay(50)
        }
    }
}

private fun seconds(ms: Long) = String.format(Locale.ROOT, "%.1f s", ms / 1000.0)

private fun load(context: Context, uri: Uri): AnimatedSource? = runCatching {
    when (val type = context.contentResolver.getType(uri)) {
        "image/gif" -> {
            @Suppress("DEPRECATION") // Movie is the only stdlib API that reports a GIF's length.
            val movie = context.contentResolver.openInputStream(uri)?.use { Movie.decodeStream(it) }
            AnimatedSource(uri, isGif = true, durationMs = movie?.duration()?.toLong()?.takeIf { it > 0 } ?: 1_000)
        }
        else -> if (type?.startsWith("video/") == true) {
            retriever { retriever ->
                retriever.setDataSource(context, uri)
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: return null
                AnimatedSource(uri, isGif = false, durationMs = duration)
            }
        } else null
    }
}.getOrNull()

/** The upright frame at [timeMs], at most 2048 px on the long side. */
private fun frame(context: Context, source: AnimatedSource, timeMs: Long): Bitmap? = runCatching {
    if (source.isGif) {
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, source.uri)) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            context.contentResolver.openInputStream(source.uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
        }
    } else {
        retriever { retriever ->
            retriever.setDataSource(context, source.uri)
            val bitmap = retriever.getFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST) ?: return null
            val factor = minOf(1f, 2048f / maxOf(bitmap.width, bitmap.height))
            if (factor < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * factor).toInt(), (bitmap.height * factor).toInt(), true) else bitmap
        }
    }
}.getOrNull()

// MediaMetadataRetriever is AutoCloseable only from API 29; minSdk is 26.
private inline fun <T> retriever(block: (MediaMetadataRetriever) -> T): T {
    val retriever = MediaMetadataRetriever()
    try {
        return block(retriever)
    } finally {
        retriever.release()
    }
}
