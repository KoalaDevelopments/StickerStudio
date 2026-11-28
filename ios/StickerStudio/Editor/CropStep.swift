import KODevUI
import SwiftUI
import UIKit

/// Square crop: pinch to zoom, drag to frame. The image always covers the square.
struct CropStep: View {
    let image: UIImage
    @Binding var scale: CGFloat
    @Binding var offset: CGSize
    /// The viewport's width in points, reported back for `cropRect`.
    @Binding var side: CGFloat

    @State private var startScale: CGFloat?
    @State private var startOffset: CGSize?

    var body: some View {
        GeometryReader { geo in
            let side = geo.size.width
            let base = side / min(image.size.width, image.size.height)
            let shown = CGSize(width: image.size.width * base * scale, height: image.size.height * base * scale)
            Image(uiImage: image)
                .resizable()
                .frame(width: shown.width, height: shown.height)
                .offset(offset)
                .frame(width: side, height: side)
                .clipped()
                .overlay { Rectangle().strokeBorder(KODevColors.borderStrong, lineWidth: 2) }
                .contentShape(Rectangle())
                .onAppear { self.side = geo.size.width }
                .onChange(of: geo.size.width) { self.side = geo.size.width }
                .gesture(
                    DragGesture()
                        .onChanged { value in
                            let start = startOffset ?? offset
                            startOffset = start
                            offset = Self.clamp(CGSize(width: start.width + value.translation.width, height: start.height + value.translation.height), shown: shown, side: side)
                        }
                        .onEnded { _ in startOffset = nil }
                        .simultaneously(with: MagnifyGesture()
                            .onChanged { value in
                                let start = startScale ?? scale
                                startScale = start
                                scale = min(max(start * value.magnification, 1), 5)
                            }
                            .onEnded { _ in
                                startScale = nil
                                let shown = CGSize(width: image.size.width * base * scale, height: image.size.height * base * scale)
                                offset = Self.clamp(offset, shown: shown, side: side)
                            })
                )
        }
        .aspectRatio(1, contentMode: .fit)
        .accessibilityLabel("Recorte da imagem. Use dois dedos para ampliar e arraste para enquadrar.")
    }

    static func clamp(_ offset: CGSize, shown: CGSize, side: CGFloat) -> CGSize {
        let maxX = max(0, (shown.width - side) / 2)
        let maxY = max(0, (shown.height - side) / 2)
        return CGSize(width: min(max(offset.width, -maxX), maxX), height: min(max(offset.height, -maxY), maxY))
    }

    /// The square the user framed, in the image's own pixels. `offset` is in
    /// points of a viewport `side` points wide.
    static func cropRect(imageSize: CGSize, scale: CGFloat, offset: CGSize, side: CGFloat) -> CGRect {
        let base = side / min(imageSize.width, imageSize.height) * scale
        let left = side / 2 + offset.width - imageSize.width * base / 2
        let top = side / 2 + offset.height - imageSize.height * base / 2
        return CGRect(x: -left / base, y: -top / base, width: side / base, height: side / base)
    }
}
