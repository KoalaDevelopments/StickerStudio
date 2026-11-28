package com.koaladevelopments.stickerstudio.packs

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.koaladevelopments.kodevui.KODevAppBar
import com.koaladevelopments.kodevui.KODevButton
import com.koaladevelopments.kodevui.KODevButtonSize
import com.koaladevelopments.kodevui.KODevButtonVariant
import com.koaladevelopments.kodevui.KODevIconButton
import com.koaladevelopments.kodevui.KODevIcons
import com.koaladevelopments.kodevui.KODevSpace
import com.koaladevelopments.kodevui.KODevTextField
import com.koaladevelopments.kodevui.KODevTheme
import com.koaladevelopments.stickerstudio.domain.WhatsAppLimits
import com.koaladevelopments.stickerstudio.editor.EmojiPicker
import com.koaladevelopments.stickerstudio.editor.StickerStorage
import java.util.UUID
import kotlinx.coroutines.launch

/**
 * One sticker's metadata: its 1 to 3 emojis and, under "Avançado", the
 * optional accessibility text WhatsApp reads aloud.
 */
@Composable
fun StickerDetailScreen(repository: PackRepository, packId: UUID, stickerId: UUID, onDone: () -> Unit) {
    val c = KODevTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pack = remember { repository.packs.value.firstOrNull { it.id == packId } } ?: return onDone()
    val index = pack.stickers.indexOfFirst { it.id == stickerId }.takeIf { it >= 0 } ?: return onDone()
    val sticker = pack.stickers[index]
    val emojis = remember { mutableStateListOf(*sticker.emojis.toTypedArray()) }
    var accessibility by remember { mutableStateOf(sticker.accessibilityText ?: "") }
    var advanced by remember { mutableStateOf(accessibility.isNotEmpty()) }
    val max = WhatsAppLimits.maxAccessibilityTextLength(pack.kind)
    val error = if (accessibility.length > max) "Use até $max caracteres. Agora são ${accessibility.length}." else null
    val thumbnail = remember { BitmapFactory.decodeFile(StickerStorage.file(context, packId, sticker.image).path)?.asImageBitmap() }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        KODevAppBar("Figurinha ${index + 1}", leading = { KODevIconButton(KODevIcons.close, "Cancelar", onDone) })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(KODevSpace.space4),
            verticalArrangement = Arrangement.spacedBy(KODevSpace.space6),
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(160.dp).background(c.bgRaised), contentAlignment = Alignment.Center) {
                    if (thumbnail != null) Image(thumbnail, "Figurinha ${index + 1}", Modifier.fillMaxSize())
                    else Text(sticker.emojis.firstOrNull() ?: "", fontSize = 64.sp)
                }
            }
            EmojiPicker(emojis)
            Column(verticalArrangement = Arrangement.spacedBy(KODevSpace.space2)) {
                KODevButton(
                    if (advanced) "Ocultar avançado" else "Avançado", { advanced = !advanced },
                    variant = KODevButtonVariant.Ghost, size = KODevButtonSize.Sm,
                )
                if (advanced) {
                    KODevTextField(
                        "Texto de acessibilidade", accessibility, { accessibility = it },
                        hint = "Opcional. Descreve a figurinha para quem usa leitor de tela, de preferência em inglês. ${accessibility.length} de $max.",
                        error = error, placeholder = "A cat laughing",
                    )
                }
            }
        }
        KODevButton(
            "Salvar",
            onClick = {
                val text = accessibility.trim().ifEmpty { null }
                val updated = pack.stickers.toMutableList().apply {
                    this[index] = sticker.copy(emojis = emojis.toList(), accessibilityText = text)
                }
                scope.launch {
                    repository.save(pack.copy(stickers = updated))
                    onDone()
                }
            },
            block = true,
            enabled = emojis.isNotEmpty() && error == null,
            modifier = Modifier.padding(KODevSpace.space4),
        )
    }
}
