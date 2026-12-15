import SwiftUI

struct LinksScreen: View {
    var body: some View {
        DashScaffold(title: "Links") { d in
            LinksContent(d: d)
        }
    }
}

private struct LinksContent: View {
    let d: DashDashboard
    @Environment(\.openURL) private var openURL

    private let columns = [GridItem(.adaptive(minimum: 280, maximum: 420), spacing: 14)]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Platforms").font(.title2.weight(.semibold))
                if d.platforms.isEmpty {
                    ContentUnavailableView("No platforms yet", systemImage: "link")
                }
                LazyVGrid(columns: columns, spacing: 14) {
                    ForEach(d.platforms) { p in DashPlatformLinkCard(p: p, name: d.platformName(p.key)) }
                }
                if !d.links.isEmpty {
                    Text("Links").font(.title2.weight(.semibold)).padding(.top, 8)
                    LazyVGrid(columns: columns, spacing: 14) {
                        ForEach(d.links) { l in linkCard(l) }
                    }
                }
            }
            .padding(24)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
    }

    private func linkCard(_ l: DashLink) -> some View {
        Button { openURLString(l.url, with: openURL) } label: {
            HStack(spacing: 12) {
                Image(systemName: "link").font(.title2).foregroundStyle(Brand.tealText).frame(width: 28)
                VStack(alignment: .leading, spacing: 3) {
                    Text(l.label ?? l.url ?? "Link").font(.headline).lineLimit(1)
                    Text(l.url ?? "").font(.caption).foregroundStyle(Brand.tealText).lineLimit(1).truncationMode(.middle)
                }
                Spacer(minLength: 0)
            }
            .padding(16)
            .frame(maxWidth: .infinity, minHeight: 74, alignment: .leading)
            .background(.background.secondary, in: .rect(cornerRadius: 18))
            .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(.separator.opacity(0.6), lineWidth: 0.5))
            .contentShape(.rect(cornerRadius: 18))
        }
        .buttonStyle(.plain)
        .disabled(l.url == nil)
        .help(l.url ?? "")
    }
}

struct DashPlatformLinkCard: View {
    let p: DashPlatform
    let name: String
    @Environment(\.openURL) private var openURL

    private var studioURL: String? {
        if let s = p.studio, !s.isEmpty { return s }
        return Platform.studioURL(p.key)?.absoluteString
    }
    private var profileURL: String? { (p.profile?.isEmpty ?? true) ? nil : p.profile }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                PlatformGlyph(key: p.key, size: 34)
                VStack(alignment: .leading, spacing: 2) {
                    Text(name).font(.headline)
                    if let r = p.role, !r.isEmpty {
                        Text(r).font(.caption).foregroundStyle(.secondary).lineLimit(2)
                    }
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: 8) {
                Button { openURLString(studioURL, with: openURL) } label: {
                    Label("Studio", systemImage: "wrench.and.screwdriver")
                }
                .disabled(studioURL == nil)
                Button { openURLString(profileURL, with: openURL) } label: {
                    Label("Profile", systemImage: "person.crop.circle")
                }
                .disabled(profileURL == nil)
            }
            .buttonStyle(.bordered)
            .controlSize(.regular)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.background.secondary, in: .rect(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(Platform.color(p.key).opacity(0.35), lineWidth: 1))
    }
}
