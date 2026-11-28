import Foundation
import StickerDomain

/// Where sticker files live on disk: Application Support/Stickers/<pack id>/.
// ponytail: app-side folder until the core persistence (#3) owns file storage.
enum StickerStorage {
    static func folder(for packID: StickerPack.ID) throws -> URL {
        let url = URL.applicationSupportDirectory.appending(path: "Stickers/\(packID.uuidString)", directoryHint: .isDirectory)
        try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    static func url(of file: ImageFile, in packID: StickerPack.ID) -> URL? {
        try? folder(for: packID).appending(path: file.fileName)
    }
}
