import KODevUI
import StickerDomain
import SwiftUI
import UIKit

/// One sticker's metadata: its 1 to 3 emojis and, under "Avançado", the
/// optional accessibility text WhatsApp reads aloud.
struct StickerDetailView: View {
    let repository: PackRepository
    let packID: StickerPack.ID
    let stickerID: Sticker.ID
    var onDone: () -> Void

    @State private var pack: StickerPack?
    @State private var emojis: [String] = []
    @State private var accessibilityText = ""
    @State private var advanced = false

    private var index: Int? { pack?.stickers.firstIndex { $0.id == stickerID } }

    var body: some View {
        ScrollView {
            if let pack, let index {
                content(pack, pack.stickers[index], index)
            }
        }
        .background(KODevColors.bg)
        .safeAreaInset(edge: .bottom) {
            Button("Salvar", action: save)
                .buttonStyle(.kodev(.primary, block: true))
                .disabled(emojis.isEmpty || accessibilityError != nil)
                .padding(KODevSpace.space4)
                .background(KODevColors.bg)
        }
        .kodevAppBar(KODevAppBar("Figurinha \((index ?? 0) + 1)", leading: {
            KODevIconButton(KODevIcons.close, label: "Cancelar", action: onDone)
        }))
        .task {
            pack = await repository.packs().first { $0.id == packID }
            guard let sticker = pack?.stickers.first(where: { $0.id == stickerID }) else { return onDone() }
            emojis = sticker.emojis
            accessibilityText = sticker.accessibilityText ?? ""
            advanced = !accessibilityText.isEmpty
        }
    }

    private func content(_ pack: StickerPack, _ sticker: Sticker, _ index: Int) -> some View {
        VStack(alignment: .leading, spacing: KODevSpace.space6) {
            Group {
                if let url = StickerStorage.url(of: sticker.image, in: pack.id), let image = UIImage(contentsOfFile: url.path(percentEncoded: false)) {
                    Image(uiImage: image).resizable().scaledToFit()
                } else {
                    Text(sticker.emojis.first ?? "").font(.system(size: 64))
                }
            }
            .frame(width: 160, height: 160)
            .background(KODevColors.bgRaised)
            .frame(maxWidth: .infinity)
            .accessibilityLabel("Figurinha \(index + 1)")

            EmojiStep(selected: $emojis)

            VStack(alignment: .leading, spacing: KODevSpace.space2) {
                Button(advanced ? "Ocultar avançado" : "Avançado") { advanced.toggle() }
                    .buttonStyle(.kodev(.ghost, size: .sm))
                if advanced {
                    KODevTextField(
                        "Texto de acessibilidade", text: $accessibilityText,
                        hint: "Opcional. Descreve a figurinha para quem usa leitor de tela, de preferência em inglês. \(accessibilityText.utf16.count) de \(maxAccessibility(pack.kind)).",
                        error: accessibilityError, placeholder: "A cat laughing"
                    )
                }
            }
        }
        .padding(KODevSpace.space4)
    }

    private func maxAccessibility(_ kind: PackKind) -> Int { WhatsAppLimits.maxAccessibilityTextLength(kind) }

    private var accessibilityError: String? {
        guard let pack else { return nil }
        let max = maxAccessibility(pack.kind)
        let length = accessibilityText.utf16.count
        return length > max ? "Use até \(max) caracteres. Agora são \(length)." : nil
    }

    private func save() {
        guard var pack, let index else { return }
        pack.stickers[index].emojis = emojis
        let text = accessibilityText.trimmingCharacters(in: .whitespacesAndNewlines)
        pack.stickers[index].accessibilityText = text.isEmpty ? nil : text
        Task {
            await repository.save(pack)
            onDone()
        }
    }
}
