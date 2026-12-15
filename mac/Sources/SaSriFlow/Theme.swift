import SwiftUI
import AppKit

extension Color {
    init(hex: UInt32, _ a: Double = 1) { self.init(.sRGB, red: Double((hex >> 16) & 255) / 255, green: Double((hex >> 8) & 255) / 255, blue: Double(hex & 255) / 255, opacity: a) }
}

enum T {
    static let navy = Color(hex: 0x0C0F33), navy2 = Color(hex: 0x0B1236), deep = Color(hex: 0x170F44), panel = Color(hex: 0x121849)
    static let cyan = Color(hex: 0x22D3EE), blue = Color(hex: 0x3B82F6), cyanText = Color(hex: 0x5EEAF7)
    static let muted = Color(hex: 0xAEB7E0), soft = Color(hex: 0xDCE2FF), onCyan = Color(hex: 0x06122E)
    static let card = Color.white.opacity(0.045), border = Color(hex: 0x8CA0FF, 0.26)
    static let green = Color(hex: 0x34D399), mint = Color(hex: 0x6EE7B7), violet = Color(hex: 0xA78BFA), pink = Color(hex: 0xF0ABFC), red = Color(hex: 0xFB7185)
    static let grad = LinearGradient(colors: [cyan, blue], startPoint: .leading, endPoint: .trailing)

    static let logo: NSImage? = Bundle.main.url(forResource: "logo", withExtension: "png").flatMap { NSImage(contentsOf: $0) }
}

struct Backdrop: View {
    var body: some View {
        ZStack {
            LinearGradient(colors: [T.navy2, T.navy, T.deep], startPoint: .topLeading, endPoint: .bottomTrailing)
            RadialGradient(colors: [T.cyan.opacity(0.20), .clear], center: UnitPoint(x: 0.3, y: -0.1), startRadius: 0, endRadius: 600)
            RadialGradient(colors: [Color(hex: 0xC026D3, 0.32), .clear], center: UnitPoint(x: 1, y: 1), startRadius: 0, endRadius: 650)
        }.ignoresSafeArea()
    }
}

struct Glass: ViewModifier {
    var pad: CGFloat = 20; var radius: CGFloat = 18; var border: Color = T.border; var bg: Color = T.card
    func body(content: Content) -> some View {
        content.padding(pad).background(RoundedRectangle(cornerRadius: radius).fill(bg)).overlay(RoundedRectangle(cornerRadius: radius).stroke(border, lineWidth: 1))
    }
}
extension View {
    func glass(pad: CGFloat = 20, radius: CGFloat = 18, border: Color = T.border, bg: Color = T.card) -> some View { modifier(Glass(pad: pad, radius: radius, border: border, bg: bg)) }
}

struct GradButtonStyle: ButtonStyle {
    var height: CGFloat = 48
    @Environment(\.isEnabled) var enabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.system(size: 15, weight: .bold)).foregroundColor(enabled ? T.onCyan : T.muted)
            .padding(.horizontal, 22).frame(height: height)
            .background(RoundedRectangle(cornerRadius: 12).fill(enabled ? AnyShapeStyle(T.grad) : AnyShapeStyle(Color.white.opacity(0.12))))
            .scaleEffect(configuration.isPressed ? 0.96 : 1).animation(.spring(response: 0.25, dampingFraction: 1), value: configuration.isPressed)
            .contentShape(Rectangle())
    }
}

struct GhostButtonStyle: ButtonStyle {
    var color: Color = T.cyan
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.system(size: 13, weight: .semibold)).foregroundColor(.white).padding(.horizontal, 14).frame(height: 36)
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(color, lineWidth: 1.5)).opacity(configuration.isPressed ? 0.7 : 1).contentShape(Rectangle())
    }
}

struct Pill: View {
    var text: String; var selected = false; var dot: Color? = nil; var color: Color = T.soft
    var action: (() -> Void)? = nil
    var body: some View {
        let label = HStack(spacing: 7) {
            if let dot { Circle().fill(dot).frame(width: 8, height: 8) }
            Text(text).font(.system(size: 12.5, weight: selected ? .bold : .medium)).foregroundColor(selected ? T.onCyan : color).lineLimit(1)
        }
        .padding(.horizontal, 13).frame(height: 32)
        .background(Capsule().fill(selected ? T.cyan : Color.white.opacity(0.06)))
        .overlay(Capsule().stroke(selected ? T.cyan : Color(hex: 0x8CA0FF, 0.22), lineWidth: 1))
        if let action { Button(action: action) { label }.buttonStyle(.plain) } else { label }
    }
}

struct Bar: View {
    var value: Double
    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(Color.white.opacity(0.12))
                Capsule().fill(T.grad).frame(width: max(0, min(1, value)) * g.size.width)
            }
        }.frame(height: 6)
    }
}

struct Thumb: View {
    var kind: String
    var body: some View {
        let c: [Color] = {
            switch kind {
            case "video": return [Color(hex: 0xF59E0B), Color(hex: 0xEC4899), Color(hex: 0x6D28D9)]
            case "music": return [Color(hex: 0x0EA5E9), T.cyan, Color(hex: 0x10B981)]
            case "document": return [Color(hex: 0x334155), Color(hex: 0x1E293B)]
            case "app": return [T.green, Color(hex: 0x0E7490)]
            case "archive": return [Color(hex: 0x6D28D9), Color(hex: 0xC026D3)]
            case "image": return [Color(hex: 0x7DD3FC), Color(hex: 0xC7D2FE), Color(hex: 0xFBCFE8)]
            default: return [Color(hex: 0xEA580C), Color(hex: 0xF59E0B)]
            }
        }()
        RoundedRectangle(cornerRadius: 10).fill(LinearGradient(colors: c, startPoint: .topLeading, endPoint: .bottomTrailing))
    }
}

struct Eyebrow: View { var t: String; var body: some View { Text(t).font(.system(size: 12, weight: .bold)).tracking(1.8).foregroundColor(T.cyanText) } }

struct Switch: View {
    var label: String; var sub: String? = nil; @Binding var on: Bool
    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(label).font(.system(size: 14)).foregroundColor(T.soft)
                if let sub { Text(sub).font(.system(size: 12)).foregroundColor(T.muted) }
            }
            Spacer()
            Toggle("", isOn: $on).toggleStyle(.switch).tint(T.cyan).labelsHidden()
        }.padding(.vertical, 6)
    }
}
