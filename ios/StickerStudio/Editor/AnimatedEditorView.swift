import KODevUI
import PhotosUI
import StickerDomain
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Creates an animated sticker in steps: source (video or GIF), trim (up to
/// 10 s), crop, text, emojis. Saving needs the core animated encoder (#6).
struct AnimatedEditorView: View {
    let repository: PackRepository
    let packID: StickerPack.ID
    var onDone: () -> Void

    enum Step: Int, CaseIterable {
        case source, trim, crop, text, emojis
        var title: String {
            switch self {
            case .source: "Escolher vídeo ou GIF"
            case .trim: "Cortar trecho"
            case .crop: "Recortar"
            case .text: "Texto"
            case .emojis: "Emojis"
            }
        }
    }

    private static let maxSeconds = Double(WhatsAppLimits.maxAnimationDurationMs) / 1000

    @State private var step = Step.source
    @State private var source: AnimatedSource?
    @State private var start = 0.0
    @State private var length = 3.0
    @State private var poster: UIImage?
    @State private var scale: CGFloat = 1
    @State private var offset = CGSize.zero
    @State private var cropSide: CGFloat = 1
    @State private var emojis: [String] = [EmojiStep.suggestions[0]]
    @State private var loading = false

    private var range: ClosedRange<Double> { start...min(start + length, source?.duration ?? 0) }

    var body: some View {
        VStack(alignment: .leading, spacing: KODevSpace.space6) {
            Text("PASSO \(step.rawValue + 1) DE \(Step.allCases.count)")
                .kodevType(KODevType.caption)
                .foregroundStyle(KODevColors.inkMuted)
            content
            Spacer(minLength: 0)
        }
        .padding(KODevSpace.space4)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(KODevColors.bg)
        .safeAreaInset(edge: .bottom) {
            if step != .source {
                VStack(alignment: .leading, spacing: KODevSpace.space2) {
                    Button(step == .emojis ? "Salvar figurinha" : "Próximo", action: next)
                        .buttonStyle(.kodev(.primary, block: true))
                        // ponytail: saving waits for the core animated encoder (#6).
                        .disabled(step == .emojis || loading)
                    if step == .emojis {
                        Text("Salvar figurinha animada chega com o conversor de animação do app.")
                            .kodevType(KODevType.caption.tracking(0))
                            .foregroundStyle(KODevColors.inkMuted)
                    }
                }
                .padding(KODevSpace.space4)
                .background(KODevColors.bg)
            }
        }
        .kodevAppBar(KODevAppBar(step.title, leading: {
            if step == .source {
                KODevIconButton(KODevIcons.close, label: "Cancelar", action: onDone)
            } else {
                KODevIconButton(KODevIcons.arrowLeft, label: "Voltar") { step = Step(rawValue: step.rawValue - 1) ?? .source }
            }
        }))
    }

    @ViewBuilder private var content: some View {
        switch step {
        case .source:
            AnimatedSourceStep { picked in
                source = picked
                start = 0
                length = min(picked.duration, 3)
                step = .trim
            }
        case .trim:
            if let source { trim(source) }
        case .crop:
            if let poster {
                CropStep(image: poster, scale: $scale, offset: $offset, side: $cropSide)
                Text("O recorte vale para o trecho todo. Use dois dedos para ampliar e arraste para enquadrar.")
                    .kodevType(KODevType.caption.tracking(0))
                    .foregroundStyle(KODevColors.inkMuted)
            }
        case .text:
            KODevCard {
                VStack(alignment: .leading, spacing: KODevSpace.space2) {
                    KODevTag("Em breve")
                    Text("Texto fixo por cima da animação entra assim que o motor do app estiver pronto.")
                        .kodevType(KODevType.body).foregroundStyle(KODevColors.inkMuted)
                }
            }
        case .emojis:
            EmojiStep(selected: $emojis)
        }
    }

    private func trim(_ source: AnimatedSource) -> some View {
        VStack(alignment: .leading, spacing: KODevSpace.space4) {
            Group {
                if source.isGIF {
                    // ponytail: GIFs preview as their first frame; animate when the core decoder (#6) lands.
                    if let poster { Image(uiImage: poster).resizable().scaledToFit() }
                } else {
                    LoopingVideo(url: source.url, range: range)
                }
            }
            .frame(maxWidth: .infinity)
            .aspectRatio(1, contentMode: .fit)
            .background(KODevColors.bgRaised)
            .accessibilityLabel("Prévia do trecho")

            Text("INÍCIO: \(format(start))").kodevType(KODevType.captionBold)
            Slider(value: $start, in: 0...max(0, source.duration - 0.5))
                .accessibilityLabel("Início do trecho")
            Text("DURAÇÃO: \(format(range.upperBound - range.lowerBound)) DE ATÉ \(format(Self.maxSeconds))").kodevType(KODevType.captionBold)
            Slider(value: $length, in: 0.5...min(Self.maxSeconds, max(0.5, source.duration)))
                .accessibilityLabel("Duração do trecho")
            Text("O WhatsApp aceita até 10 segundos e termina a animação no primeiro quadro, então comece num quadro que represente bem a figurinha.")
                .kodevType(KODevType.caption.tracking(0))
                .foregroundStyle(KODevColors.inkMuted)
        }
        .task(id: start) { poster = await source.frame(at: start) }
    }

    private func format(_ seconds: Double) -> String {
        String(format: "%.1f s", seconds)
    }

    /// The crop as a fraction of the frame, as the encoder expects it.
    var normalizedCrop: CGRect? {
        guard let poster else { return nil }
        let rect = CropStep.cropRect(imageSize: poster.size, scale: scale, offset: offset, side: cropSide)
        return CGRect(x: rect.minX / poster.size.width, y: rect.minY / poster.size.height,
                      width: rect.width / poster.size.width, height: rect.height / poster.size.height)
    }

    private func next() {
        if step == .trim { scale = 1; offset = .zero }
        step = Step(rawValue: step.rawValue + 1) ?? step
    }
}

/// Video or GIF from the photo library. Needs no permission.
private struct AnimatedSourceStep: View {
    let onPick: (AnimatedSource) -> Void
    @State private var item: PhotosPickerItem?
    @State private var loading = false
    @State private var error: String?

    var body: some View {
        VStack(alignment: .leading, spacing: KODevSpace.space4) {
            Text("Escolha um vídeo ou GIF").kodevType(KODevType.headingSmall).foregroundStyle(KODevColors.inkAccent)
            Text("Você corta um trecho de até 10 segundos no próximo passo.")
                .kodevType(KODevType.body).foregroundStyle(KODevColors.inkMuted)
            PhotosPicker(selection: $item, matching: .any(of: [.videos, .images])) {
                Text(loading ? "Carregando..." : "Galeria").frame(maxWidth: .infinity)
            }
            .buttonStyle(.kodev(.primary, block: true))
            .disabled(loading)
            if let error {
                Text(error).kodevType(KODevType.caption.tracking(0)).foregroundStyle(KODevColors.danger)
            }
        }
        .onChange(of: item) {
            guard let item else { return }
            loading = true
            error = nil
            Task {
                defer { loading = false; self.item = nil }
                if item.supportedContentTypes.contains(where: { $0.conforms(to: .gif) }),
                   let data = try? await item.loadTransferable(type: Data.self) {
                    let url = URL.temporaryDirectory.appending(path: "\(UUID().uuidString).gif")
                    if (try? data.write(to: url)) != nil, let source = AnimatedSource.load(gif: url) { return onPick(source) }
                } else if let movie = try? await item.loadTransferable(type: PickedMovie.self),
                          let source = await AnimatedSource.load(movie: movie.url) {
                    return onPick(source)
                }
                error = "Escolha um vídeo ou um GIF. Fotos comuns vão em packs estáticos."
            }
        }
    }
}
