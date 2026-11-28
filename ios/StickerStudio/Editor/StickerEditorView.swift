import KODevUI
import PhotosUI
import StickerDomain
import StickerMedia
import SwiftUI
import UIKit

/// Creates a static sticker in steps: source, crop, background, text, emojis.
/// Going back keeps what was done. Saves through the core encoder (512x512 WebP).
struct StickerEditorView: View {
    let repository: PackRepository
    let packID: StickerPack.ID
    var onDone: () -> Void

    enum Step: Int, CaseIterable {
        case source, crop, background, text, emojis
        var title: String {
            switch self {
            case .source: "Escolher imagem"
            case .crop: "Recortar"
            case .background: "Fundo"
            case .text: "Texto"
            case .emojis: "Emojis"
            }
        }
    }

    @State private var step = Step.source
    @State private var image: UIImage?
    @State private var scale: CGFloat = 1
    @State private var offset = CGSize.zero
    @State private var cropSide: CGFloat = 1
    @State private var emojis: [String] = [EmojiStep.suggestions[0]]
    @State private var saving = false
    @State private var error: String?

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
                Button(step == .emojis ? (saving ? "Salvando..." : "Salvar figurinha") : "Próximo", action: next)
                    .buttonStyle(.kodev(.primary, block: true))
                    .disabled(saving || (step == .emojis && emojis.isEmpty))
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
        .kodevToast($error, tone: .danger)
    }

    @ViewBuilder private var content: some View {
        switch step {
        case .source:
            SourceStep { picked in
                image = picked
                scale = 1
                offset = .zero
                step = .crop
            }
        case .crop:
            if let image {
                CropStep(image: image, scale: $scale, offset: $offset, side: $cropSide)
                Text("Use dois dedos para ampliar e arraste para enquadrar.")
                    .kodevType(KODevType.caption.tracking(0))
                    .foregroundStyle(KODevColors.inkMuted)
            }
        case .background:
            preview
            ComingSoon(text: "A remoção automática do fundo, com borracha e pincel para corrigir, entra assim que o motor do app estiver pronto. Por enquanto a figurinha mantém o fundo.")
        case .text:
            preview
            ComingSoon(text: "Texto com fonte, cor e contorno, e o contorno branco da figurinha, entram assim que o motor do app estiver pronto.")
        case .emojis:
            preview
            EmojiStep(selected: $emojis)
        }
    }

    private var preview: some View {
        Group {
            if let cropped = croppedImage() {
                Image(uiImage: UIImage(cgImage: cropped))
                    .resizable()
                    .scaledToFit()
                    .frame(width: 160, height: 160)
                    .background(KODevColors.bgRaised)
                    .frame(maxWidth: .infinity)
                    .accessibilityLabel("Prévia da figurinha")
            }
        }
    }

    private func croppedImage() -> CGImage? {
        guard let image, let cgImage = image.cgImage else { return nil }
        let rect = CropStep.cropRect(imageSize: image.size, scale: scale, offset: offset, side: cropSide)
        let pixels = CGRect(x: rect.minX * image.scale, y: rect.minY * image.scale, width: rect.width * image.scale, height: rect.height * image.scale)
        return cgImage.cropping(to: pixels.integral)
    }

    private func next() {
        guard let nextStep = Step(rawValue: step.rawValue + 1) else { return save() }
        step = nextStep
    }

    private func save() {
        guard let cropped = croppedImage() else { return }
        saving = true
        Task {
            defer { saving = false }
            do {
                let url = try StickerStorage.folder(for: packID).appending(path: "\(UUID().uuidString).webp")
                let file = try await StaticStickerEncoder.encode(cropped, to: url)
                guard var pack = await repository.packs().first(where: { $0.id == packID }) else { return }
                pack.stickers.append(Sticker(image: file, emojis: emojis))
                await repository.save(pack)
                onDone()
            } catch StickerEncodingError.tooLarge {
                error = "A imagem ficou grande demais para uma figurinha. Tente recortar uma área menor."
            } catch {
                self.error = "Não deu para salvar a figurinha. Tente de novo."
            }
        }
    }
}

private struct ComingSoon: View {
    let text: String

    var body: some View {
        KODevCard {
            VStack(alignment: .leading, spacing: KODevSpace.space2) {
                KODevTag("Em breve")
                Text(text).kodevType(KODevType.body).foregroundStyle(KODevColors.inkMuted)
            }
        }
    }
}

/// Gallery or camera. The gallery needs no permission (PhotosPicker runs out of process).
private struct SourceStep: View {
    let onPick: (UIImage) -> Void
    @State private var item: PhotosPickerItem?
    @State private var camera = false

    var body: some View {
        VStack(alignment: .leading, spacing: KODevSpace.space4) {
            Text("De onde vem a figurinha?").kodevType(KODevType.headingSmall).foregroundStyle(KODevColors.inkAccent)
            PhotosPicker(selection: $item, matching: .images) {
                Text("Galeria").frame(maxWidth: .infinity)
            }
            .buttonStyle(.kodev(.primary, block: true))
            if UIImagePickerController.isSourceTypeAvailable(.camera) {
                Button("Câmera") { camera = true }.buttonStyle(.kodev(.secondary, block: true))
            }
        }
        .onChange(of: item) {
            guard let item else { return }
            Task {
                if let data = try? await item.loadTransferable(type: Data.self), let picked = UIImage(data: data) {
                    onPick(picked.normalized())
                }
                self.item = nil
            }
        }
        .fullScreenCover(isPresented: $camera) {
            CameraPicker { picked in
                camera = false
                if let picked { onPick(picked.normalized()) }
            }
            .ignoresSafeArea()
        }
    }
}

private struct CameraPicker: UIViewControllerRepresentable {
    let onFinish: (UIImage?) -> Void

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let picker = UIImagePickerController()
        picker.sourceType = .camera
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_: UIImagePickerController, context _: Context) {}
    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish) }

    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let onFinish: (UIImage?) -> Void
        init(onFinish: @escaping (UIImage?) -> Void) { self.onFinish = onFinish }

        func imagePickerController(_: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            onFinish(info[.originalImage] as? UIImage)
        }

        func imagePickerControllerDidCancel(_: UIImagePickerController) { onFinish(nil) }
    }
}

extension UIImage {
    /// Upright pixels (EXIF orientation applied) at most 2048 px on the long side,
    /// so cropping by pixel rect is right and memory stays bounded.
    func normalized(maxSide: CGFloat = 2048) -> UIImage {
        let factor = min(1, maxSide / max(size.width, size.height))
        let target = CGSize(width: (size.width * factor).rounded(), height: (size.height * factor).rounded())
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: target, format: format).image { _ in draw(in: CGRect(origin: .zero, size: target)) }
    }
}
