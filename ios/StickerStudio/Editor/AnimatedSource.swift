import AVFoundation
import CoreTransferable
import ImageIO
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// A picked video or GIF, copied into the app's temporary folder.
struct AnimatedSource: Equatable {
    let url: URL
    let isGIF: Bool
    /// Total length in seconds.
    let duration: Double

    /// The upright frame at `time` seconds, at most 2048 px on the long side.
    func frame(at time: Double) async -> UIImage? {
        if isGIF {
            guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
                  let image = CGImageSourceCreateImageAtIndex(source, 0, nil) else { return nil }
            return UIImage(cgImage: image)
        }
        let generator = AVAssetImageGenerator(asset: AVURLAsset(url: url))
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = CGSize(width: 2048, height: 2048)
        generator.requestedTimeToleranceBefore = .zero
        generator.requestedTimeToleranceAfter = .zero
        guard let image = try? await generator.image(at: CMTime(seconds: time, preferredTimescale: 600)).image else { return nil }
        return UIImage(cgImage: image)
    }

    static func load(movie url: URL) async -> AnimatedSource? {
        guard let duration = try? await AVURLAsset(url: url).load(.duration) else { return nil }
        return AnimatedSource(url: url, isGIF: false, duration: duration.seconds)
    }

    static func load(gif url: URL) -> AnimatedSource? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let delays = (0..<CGImageSourceGetCount(source)).map { index -> Double in
            let properties = CGImageSourceCopyPropertiesAtIndex(source, index, nil) as? [CFString: Any]
            let gif = properties?[kCGImagePropertyGIFDictionary] as? [CFString: Any]
            return (gif?[kCGImagePropertyGIFUnclampedDelayTime] as? Double) ?? (gif?[kCGImagePropertyGIFDelayTime] as? Double) ?? 0.1
        }
        return AnimatedSource(url: url, isGIF: true, duration: delays.reduce(0, +))
    }
}

/// A movie from the photo library, copied to a temporary file we own.
struct PickedMovie: Transferable {
    let url: URL

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { SentTransferredFile($0.url) } importing: { received in
            let copy = URL.temporaryDirectory.appending(path: "\(UUID().uuidString).\(received.file.pathExtension)")
            try FileManager.default.copyItem(at: received.file, to: copy)
            return PickedMovie(url: copy)
        }
    }
}

/// Loops `range` of a movie, muted, with no controls.
struct LoopingVideo: UIViewRepresentable {
    let url: URL
    let range: ClosedRange<Double>

    func makeUIView(context: Context) -> PlayerView { PlayerView() }

    func updateUIView(_ view: PlayerView, context: Context) {
        view.play(url: url, range: range)
    }

    final class PlayerView: UIView {
        override static var layerClass: AnyClass { AVPlayerLayer.self }
        private let player = AVQueuePlayer()
        private var looper: AVPlayerLooper?
        private var current: (URL, ClosedRange<Double>)?

        override init(frame: CGRect) {
            super.init(frame: frame)
            (layer as? AVPlayerLayer)?.player = player
            (layer as? AVPlayerLayer)?.videoGravity = .resizeAspect
            player.isMuted = true
        }

        required init?(coder: NSCoder) { nil }

        func play(url: URL, range: ClosedRange<Double>) {
            if let current, current.0 == url, current.1 == range { return }
            current = (url, range)
            let timeRange = CMTimeRange(
                start: CMTime(seconds: range.lowerBound, preferredTimescale: 600),
                end: CMTime(seconds: range.upperBound, preferredTimescale: 600)
            )
            looper = AVPlayerLooper(player: player, templateItem: AVPlayerItem(url: url), timeRange: timeRange)
            player.play()
        }
    }
}
