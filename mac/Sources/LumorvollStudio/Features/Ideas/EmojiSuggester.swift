import Foundation
import NaturalLanguage
#if canImport(FoundationModels)
import FoundationModels
#endif

/// Suggests one emoji for an idea title, on the device only (no network).
/// 1. Apple's on-device language model (Foundation Models), when Apple Intelligence is on.
/// 2. Word embeddings (NaturalLanguage, German and English) against a table of emojis with keywords.
/// 3. Plain keyword match. Nothing found: 💡.
enum EmojiSuggester {
    enum Engine: String { case model = "Apple Intelligence", embedding = "word embeddings", keyword = "keywords", none = "default" }

    struct Suggestion: Equatable { let emoji: String; let engine: Engine }

    private static var cache: [String: Suggestion] = [:]
    private static let lock = NSLock()

    static func suggest(_ rawTitle: String) async -> Suggestion {
        let title = rawTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard title.count >= 3 else { return Suggestion(emoji: "💡", engine: .none) }
        if let hit = lock.withLock({ cache[title] }) { return hit }
        var result: Suggestion?
        if let e = await viaModel(title) { result = Suggestion(emoji: e, engine: .model) }
        if Task.isCancelled { return Suggestion(emoji: "💡", engine: .none) }
        if result == nil, let e = viaKeywords(title) { result = Suggestion(emoji: e, engine: .keyword) }
        if result == nil, let e = viaEmbedding(title) { result = Suggestion(emoji: e, engine: .embedding) }
        let final = result ?? Suggestion(emoji: "💡", engine: .none)
        lock.withLock { cache[title] = final }
        return final
    }

    // MARK: 1. On-device model

    static var modelAvailable: Bool {
        #if canImport(FoundationModels)
        if case .available = SystemLanguageModel.default.availability { return true }
        #endif
        return false
    }

    private static func viaModel(_ title: String) async -> String? {
        #if canImport(FoundationModels)
        guard modelAvailable else { return nil }
        let session = LanguageModelSession(instructions: """
            You pick an emoji for a video idea on a science communicator's content board. \
            Titles are mostly German, sometimes English. Reply with exactly one emoji that best \
            represents the topic of the title, and nothing else.
            """)
        do {
            let r = try await session.respond(to: "Title: \(title)",
                                              options: GenerationOptions(sampling: .greedy, maximumResponseTokens: 12))
            return firstEmoji(r.content)
        } catch {
            return nil
        }
        #else
        return nil
        #endif
    }

    /// The first emoji grapheme in a reply, if any.
    static func firstEmoji(_ s: String) -> String? {
        for ch in s where isEmoji(ch) { return String(ch) }
        return nil
    }

    static func isEmoji(_ ch: Character) -> Bool {
        guard let f = ch.unicodeScalars.first else { return false }
        if f.properties.isEmojiPresentation { return true }
        // Text-default emojis count when they carry a variation selector or are outside ASCII/symbols like ©.
        return f.properties.isEmoji && (ch.unicodeScalars.count > 1 || f.value > 0x238C)
    }

    // MARK: 2./3. Table

    /// Lowercased title words without filler words.
    static func words(_ title: String) -> [String] {
        let tok = NLTokenizer(unit: .word)
        tok.string = title
        var out: [String] = []
        tok.enumerateTokens(in: title.startIndex..<title.endIndex) { r, _ in
            let w = title[r].lowercased()
            if w.count >= 3, !stop.contains(w) { out.append(w) }
            return true
        }
        return out
    }

    /// Exact or prefix match of title words with table keywords ("klimawandel" matches "klima").
    static func viaKeywords(_ title: String) -> String? {
        let ws = words(title)
        var best: (emoji: String, len: Int)?
        for (emoji, keys) in table {
            for k in keys {
                for w in ws where w == k || (k.count >= 4 && (w.hasPrefix(k) || w.hasSuffix(k))) {
                    if best == nil || k.count > best!.len { best = (emoji, k.count) }
                }
            }
        }
        return best?.emoji
    }

    private static let embeddings: [NLEmbedding] =
        [NLEmbedding.wordEmbedding(for: .german), NLEmbedding.wordEmbedding(for: .english)].compactMap { $0 }

    /// Closest table keyword to any title word by word-embedding distance (cosine; lower is closer).
    static func viaEmbedding(_ title: String) -> String? {
        let ws = words(title)
        guard !ws.isEmpty, !embeddings.isEmpty else { return nil }
        var best: (emoji: String, d: Double)?
        for emb in embeddings {
            let known = ws.filter { emb.contains($0) }
            for (emoji, keys) in table {
                for k in keys where emb.contains(k) {
                    for w in known {
                        let d = emb.distance(between: w, and: k)
                        if d < (best?.d ?? 0.75) { best = (emoji, d) }
                    }
                }
            }
        }
        return best?.emoji
    }

    private static let stop: Set<String> = [
        "der", "die", "das", "den", "dem", "des", "und", "oder", "aber", "wie", "was", "wer", "wo", "warum", "wann",
        "ist", "sind", "war", "wird", "werden", "ein", "eine", "einer", "eines", "einem", "einen", "mit", "für", "von",
        "vom", "zum", "zur", "auf", "aus", "bei", "nach", "über", "unter", "nicht", "kein", "keine", "alles", "alle",
        "sich", "uns", "unsere", "unser", "ihr", "ihre", "sein", "seine", "dass", "wenn", "dann", "noch", "schon", "nur",
        "auch", "mehr", "hat", "haben", "kann", "können", "wirklich", "eigentlich", "heute", "immer", "the", "and",
        "for", "with", "what", "who", "why", "how", "are", "was", "this", "that", "your", "you", "our", "not", "all",
    ]

    /// Emoji → keywords (German and English, lowercase, one word each).
    static let table: [(String, [String])] = [
        ("🤖", ["ki", "ai", "roboter", "robot", "chatbot", "chatgpt", "llm", "algorithmus", "algorithm", "künstliche", "agent", "agenten", "maschine"]),
        ("🧠", ["gehirn", "brain", "denken", "psychologie", "psychology", "intelligenz", "kognition", "bewusstsein", "verstand"]),
        ("📱", ["handy", "smartphone", "app", "apps", "instagram", "tiktok", "whatsapp", "telefon", "phone"]),
        ("🌐", ["internet", "web", "online", "plattform", "plattformen", "platform", "netz", "netzwerk", "fediverse", "mastodon"]),
        ("💬", ["social", "kommentare", "comments", "chat", "diskurs", "debatte", "debate", "meinung", "echokammer", "echokammern", "filterblase"]),
        ("📰", ["nachrichten", "news", "zeitung", "journalismus", "journalism", "medien", "media", "presse"]),
        ("📺", ["fernsehen", "youtube", "video", "streaming", "netflix", "serie"]),
        ("🎮", ["spiel", "spiele", "gaming", "game", "games", "videospiel", "zocken"]),
        ("💻", ["computer", "software", "programmieren", "coding", "code", "programmierer", "laptop", "informatik", "hacker"]),
        ("🔒", ["datenschutz", "privacy", "verschlüsselung", "encryption", "passwort", "sicherheit", "security"]),
        ("🕵️", ["überwachung", "surveillance", "spionage", "geheimdienst", "tracking", "polizei", "detektiv"]),
        ("📍", ["standort", "location", "ortung", "gps", "wetter-app", "karte"]),
        ("🔬", ["wissenschaft", "science", "forschung", "research", "studie", "study", "labor", "experiment"]),
        ("🧪", ["chemie", "chemistry", "chemikalien", "reaktion", "gift"]),
        ("🧬", ["biologie", "biology", "gene", "genetik", "dna", "evolution", "crispr"]),
        ("⚛️", ["physik", "physics", "quanten", "quantum", "teilchen", "atom"]),
        ("☢️", ["nuklear", "nuclear", "radioaktiv", "radium", "strahlung", "strahlend", "atomkraft", "endlager", "nuklearsemiotik", "kernkraft"]),
        ("🔭", ["astronomie", "astronomy", "teleskop", "sterne", "stars", "galaxie", "universum", "universe"]),
        ("🚀", ["weltraum", "space", "rakete", "rocket", "mars", "raumfahrt", "nasa", "satellit"]),
        ("🌍", ["klima", "climate", "erde", "earth", "welt", "world", "global", "umwelt", "environment"]),
        ("🔥", ["feuer", "fire", "hitze", "brand", "waldbrand"]),
        ("🌱", ["natur", "nature", "pflanzen", "plants", "garten", "nachhaltig", "nachhaltigkeit", "bio"]),
        ("🌊", ["meer", "ozean", "ocean", "wasser", "water", "flut", "welle"]),
        ("⚡", ["energie", "energy", "strom", "electricity", "elektrisch", "batterie", "akku"]),
        ("🚗", ["auto", "autos", "car", "cars", "verkehr", "traffic", "mobilität", "fahren", "tesla"]),
        ("🚆", ["bahn", "zug", "train", "deutsche", "bahnhof", "öpnv"]),
        ("✈️", ["fliegen", "flugzeug", "plane", "flug", "reise", "travel", "urlaub"]),
        ("🏗️", ["bauen", "bau", "architektur", "architecture", "infrastruktur", "design", "stadt", "städte", "city", "planung"]),
        ("🏠", ["wohnen", "wohnung", "miete", "haus", "house", "home", "housing"]),
        ("💰", ["geld", "money", "reich", "rich", "vermögen", "milliardäre", "milliardär", "billionaire", "steuer", "steuern", "wirtschaft", "economy", "kapitalismus"]),
        ("💶", ["euro", "digitale", "bezahlen", "payment", "zahlung", "bargeld", "bank", "banken"]),
        ("🪙", ["krypto", "crypto", "bitcoin", "blockchain", "nft", "nfts", "token", "coin"]),
        ("📈", ["börse", "aktien", "stocks", "markt", "market", "wachstum", "growth", "prognose", "polymarket", "wetten"]),
        ("🎲", ["zufall", "chance", "wahrscheinlichkeit", "probability", "glücksspiel", "würfel", "risiko"]),
        ("📊", ["statistik", "statistics", "daten", "data", "zahlen", "umfrage", "survey", "grafik"]),
        ("🗳️", ["wahl", "wahlen", "election", "wählen", "afd", "partei", "parteien", "demokratie", "democracy", "abstimmung"]),
        ("🏛️", ["politik", "politics", "staat", "regierung", "government", "parlament", "bundestag", "verfassung"]),
        ("🇪🇺", ["eu", "europa", "europe", "europäisch", "europäischen", "brüssel", "eurosky"]),
        ("⚖️", ["recht", "gesetz", "law", "gericht", "court", "justiz", "urteil", "verbot", "regulierung", "regulation"]),
        ("🚧", ["schranke", "grenze", "barriere", "altersgrenze", "altersverifikation", "sperre", "zensur"]),
        ("🛡️", ["schutz", "verteidigung", "defense", "militär", "bundeswehr", "krieg", "war"]),
        ("🕊️", ["frieden", "peace", "diplomatie"]),
        ("🏭", ["industrie", "industry", "fabrik", "factory", "produktion", "arbeit", "work", "job", "jobs"]),
        ("🏥", ["gesundheit", "health", "krankenhaus", "hospital", "medizin", "medicine", "arzt", "doctor", "krankheit"]),
        ("💊", ["medikament", "medikamente", "pharma", "pille", "drogen", "drugs"]),
        ("🦠", ["virus", "viren", "pandemie", "pandemic", "corona", "covid", "bakterien", "impfung"]),
        ("🍔", ["essen", "food", "ernährung", "nutrition", "fleisch", "fastfood", "lebensmittel"]),
        ("☕", ["kaffee", "coffee", "koffein"]),
        ("🍺", ["bier", "beer", "alkohol", "alcohol"]),
        ("😴", ["schlaf", "sleep", "müde", "träume", "traum"]),
        ("❤️", ["liebe", "love", "beziehung", "relationship", "dating", "herz", "intimität"]),
        ("👪", ["familie", "family", "kinder", "kind", "eltern", "children", "jugend", "jugendliche"]),
        ("🎓", ["schule", "school", "uni", "universität", "university", "studium", "bildung", "education", "lernen"]),
        ("📚", ["buch", "bücher", "book", "books", "wissen", "knowledge", "lexikon", "wikipedia", "grokipedia", "enzyklopädie", "bibliothek"]),
        ("✍️", ["schreiben", "writing", "text", "autor", "sprache", "language", "wort", "wörter"]),
        ("🗣️", ["sprechen", "reden", "rhetorik", "rede", "vortrag", "talk"]),
        ("🎤", ["slam", "bühne", "stage", "auftritt", "mikrofon", "comedy", "kabarett", "show"]),
        ("🎭", ["theater", "satire", "maske", "rolle", "performance"]),
        ("😂", ["witz", "humor", "lustig", "funny", "lachen", "meme", "memes"]),
        ("🎵", ["musik", "music", "song", "lied", "spotify", "konzert"]),
        ("🎬", ["film", "kino", "movie", "cinema", "hollywood", "regie"]),
        ("📸", ["foto", "fotos", "photo", "kamera", "camera", "bild", "bilder"]),
        ("🎨", ["kunst", "art", "künstler", "malen", "kreativ"]),
        ("⚽", ["fußball", "football", "soccer", "sport", "sports", "olympia", "wm"]),
        ("🏛", ["geschichte", "history", "historisch", "antike", "römer", "mittelalter"]),
        ("⏳", ["zeit", "time", "zukunft", "future", "vergangenheit", "uhr", "zeitreise"]),
        ("🔮", ["vorhersage", "prediction", "orakel", "prophezeiung", "zukunftsbilder"]),
        ("🧩", ["rätsel", "puzzle", "problem", "lösung", "logik"]),
        ("🤔", ["frage", "question", "philosophie", "philosophy", "ethik", "ethics", "moral", "warum"]),
        ("🙏", ["religion", "glaube", "kirche", "gott", "god"]),
        ("👀", ["aufmerksamkeit", "attention", "sehen", "beobachten", "blick", "manipulation", "dark"]),
        ("🎯", ["werbung", "advertising", "marketing", "targeting", "influencer"]),
        ("🛒", ["einkaufen", "shopping", "konsum", "amazon", "handel", "kaufen"]),
        ("🐱", ["katze", "katzen", "cat", "cats", "tier", "tiere", "animal", "animals", "hund"]),
        ("🌧️", ["regen", "rain", "wetter", "weather", "sturm"]),
        ("❄️", ["winter", "kälte", "schnee", "eis"]),
        ("☀️", ["sonne", "sun", "sommer", "solar"]),
        ("🧹", ["hausmeister", "moderation", "moderator", "aufräumen", "putzen", "admin"]),
        ("🗑️", ["müll", "abfall", "trash", "spam", "recycling", "enshittification"]),
        ("🎙️", ["podcast", "interview", "radio"]),
        ("👩‍🔬", ["forscherin", "forscher", "wissenschaftler", "scientist"]),
        ("🏆", ["preis", "award", "gewinnen", "wettbewerb", "competition"]),
        ("🧑‍⚖️", ["richter", "anwalt", "lawyer", "prozess", "klage"]),
        ("🧾", ["bürokratie", "formular", "verwaltung", "behörde"]),
        ("🔋", ["e-auto", "elektroauto", "ladestation", "lithium"]),
        ("🛰️", ["starlink", "satelliten", "orbit"]),
        ("💡", ["idee", "idea", "erfindung", "invention", "innovation"]),
    ]
}
