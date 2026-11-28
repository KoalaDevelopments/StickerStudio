import KODevUI
import StickerDomain
import SwiftUI

/// 1 to 3 emojis that describe the sticker, used by WhatsApp's sticker search.
/// The first suggestion comes selected so the flow never stalls.
struct EmojiStep: View {
    @Binding var selected: [String]

    static let suggestions = ["😂", "❤️", "😍", "🥰", "😊", "😎", "🤔", "😢", "😭", "😡", "👍", "👏",
                              "🙏", "🎉", "🔥", "💯", "😴", "🤯", "🥳", "😱", "🤣", "😘", "😅", "👀"]

    var body: some View {
        let max = WhatsAppLimits.emojisPerSticker.upperBound
        VStack(alignment: .leading, spacing: KODevSpace.space2) {
            Text("EMOJIS (\(selected.count) DE \(max))").kodevType(KODevType.captionBold)
            Text("Ajudam a achar a figurinha na busca do WhatsApp.")
                .kodevType(KODevType.caption.tracking(0))
                .foregroundStyle(KODevColors.inkMuted)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: KODevSpace.space1), count: 6), spacing: KODevSpace.space1) {
                // Picked emojis outside the suggestions come first, so they can be unpicked.
                ForEach(selected.filter { !Self.suggestions.contains($0) } + Self.suggestions, id: \.self) { emoji in
                    let isOn = selected.contains(emoji)
                    Button {
                        if isOn { selected.removeAll { $0 == emoji } } else if selected.count < max { selected.append(emoji) }
                    } label: {
                        Text(emoji)
                            .font(.system(size: 28))
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .background(isOn ? KODevColors.bgRaised : .clear)
                            .overlay { if isOn { Rectangle().strokeBorder(KODevColors.accent, lineWidth: 2) } }
                    }
                    .buttonStyle(.plain)
                    .disabled(!isOn && selected.count >= max)
                    .accessibilityAddTraits(isOn ? [.isSelected] : [])
                }
            }
        }
    }
}
