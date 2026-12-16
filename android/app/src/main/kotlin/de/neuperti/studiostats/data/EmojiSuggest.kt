package de.neuperti.studiostats.data

/**
 * On-device emoji suggestion for an idea title (Mac 2.52 keyword table, no network, no model): exact or prefix match of the title's
 * words against German + English keywords, filler words removed, 💡 when nothing matches. Pure Kotlin, so it is unit tested.
 */
object EmojiSuggest {
    const val FALLBACK = "💡"
    const val MIN_TITLE = 3

    /** emoji to space separated keywords (umlauts as written; they are folded when the table is read), most specific first. */
    val TABLE: List<Pair<String, String>> = listOf(
        "🧪" to "experiment labor test studie chemie wissenschaft science",
        "🔬" to "forschung forscher research mikroskop",
        "🤖" to "ki ai roboter robot chatbot gpt llm maschine",
        "🧠" to "gehirn brain denken neuro gedanke psychologie bewusstsein",
        "🌍" to "klima erde welt umwelt climate earth global planet",
        "🌡️" to "temperatur hitze erwaermung warming",
        "🌱" to "pflanze natur nachhaltig sustainable gruen plant",
        "♻️" to "recycling muell abfall waste",
        "⚡" to "strom energie energy elektro power",
        "🔋" to "akku batterie battery",
        "☀️" to "sonne solar sun",
        "💧" to "wasser water regen",
        "🔥" to "feuer fire brand",
        "🚀" to "rakete space raumfahrt weltraum start launch",
        "🛰️" to "satellit satellite orbit",
        "🌙" to "mond moon nacht",
        "⭐" to "stern star sterne",
        "🔭" to "teleskop astronomie universum",
        "💶" to "euro waehrung currency",
        "💰" to "geld money finanzen cash reichtum vermoegen",
        "📈" to "wachstum aktie boerse markt trend growth stock",
        "🏦" to "bank kredit zinsen inflation",
        "₿" to "bitcoin krypto crypto blockchain",
        "💳" to "bezahlen zahlung payment karte bezahlkumpel paypal",
        "🛒" to "einkaufen shopping handel kaufen amazon",
        "🔮" to "zukunft future prognose vorhersage prediction",
        "🎲" to "wette wetten zufall wahrscheinlichkeit gluecksspiel gamble betting",
        "🎰" to "casino lotterie lottery",
        "🔒" to "sicherheit security privacy passwort verschluesselung datenschutz",
        "🕵️" to "ueberwachung spion surveillance spy tracking",
        "📍" to "standort location gps ortung karte",
        "📱" to "handy smartphone app telefon phone",
        "💻" to "computer laptop software programm code programmieren",
        "🌐" to "internet web online netz",
        "📡" to "funk signal netzwerk 5g wlan",
        "#️⃣" to "hashtag",
        "📧" to "email mail postfach spam",
        "💬" to "chat nachricht message kommentar",
        "📣" to "werbung marketing ads",
        "📰" to "nachrichten news zeitung presse medien journalismus",
        "📺" to "fernsehen tv serie stream",
        "🎬" to "film kino movie video",
        "📷" to "foto fotografie kamera photo camera bild",
        "🎵" to "musik song lied music",
        "🎤" to "mikrofon podcast vortrag bühne slam rede stimme",
        "🎮" to "spiel game gaming videospiel konsole",
        "🧩" to "puzzle raetsel logik",
        "📚" to "buch buecher book lesen bibliothek",
        "🎓" to "uni universitaet studium bildung education lernen schule",
        "🏫" to "klasse lehrer unterricht",
        "🧮" to "mathe mathematik rechnen zahl zahlen",
        "🏛️" to "politik regierung parlament staat wahl democracy gesetz",
        "⚖️" to "recht gericht urteil law justice klage",
        "🗳️" to "abstimmung vote waehlen",
        "🌈" to "vielfalt diversity regenbogen",
        "❤️" to "liebe love herz beziehung dating",
        "👶" to "kind kinder baby familie",
        "👵" to "alter senioren rente alt",
        "🏥" to "krankenhaus arzt medizin gesundheit health pflege",
        "💊" to "medikament pille pharma tablette",
        "🧬" to "dna gen genetik evolution",
        "🦠" to "virus bakterien pandemie corona seuche",
        "🍎" to "essen ernaehrung food obst diaet",
        "🍕" to "pizza kochen rezept restaurant",
        "☕" to "kaffee coffee tee",
        "🍺" to "bier alkohol",
        "🏃" to "sport laufen fitness running training",
        "⚽" to "fussball football soccer",
        "🚗" to "auto car verkehr fahren mobilitaet",
        "🚆" to "bahn zug train",
        "✈️" to "flug flugzeug reise urlaub travel",
        "🏠" to "haus wohnen wohnung miete immobilien home",
        "🏙️" to "stadt city urban",
        "🏭" to "fabrik industrie produktion arbeit",
        "👷" to "baustelle bau job beruf karriere",
        "👔" to "chef unternehmen firma business startup",
        "🗣️" to "sprache language reden dialekt",
        "🌊" to "meer ozean ocean welle",
        "⛰️" to "berg berge mountain",
        "🐾" to "tier tiere animal hund katze",
        "🐝" to "biene insekt bee",
        "🦆" to "vogel voegel bird ente",
        "🕰️" to "zeit time uhr geschichte history vergangenheit",
        "🏺" to "antike archaeologie roemer",
        "👻" to "geist spuk mystery gruselig",
        "🛸" to "ufo alien ausserirdisch",
        "🎭" to "theater kultur kunst art satire",
        "🎨" to "malen design farbe kreativ",
        "🧵" to "mode kleidung fashion",
        "🔧" to "reparatur werkzeug technik repair",
        "🏗️" to "technologie innovation erfindung erfinden invention",
        "🧊" to "eis kaelte",
        "🌪️" to "sturm wetter unwetter weather",
        "⏳" to "geduld warten dauer",
        "🙈" to "tabu scham fehler peinlich",
        "🤝" to "zusammenarbeit vertrauen deal kooperation",
        "🧭" to "orientierung navigation richtung",
        "🎁" to "geschenk weihnachten gift",
        "🏆" to "sieg gewinnen preis award champion rekord",
    )

    /** Every emoji of the table, for the picker grid. */
    val EMOJIS: List<String> = TABLE.map { it.first } + FALLBACK

    private val FILLER = ("der die das den dem des ein eine einen einem einer eines und oder aber ist sind war wird werden wurde hat haben hatte wer wie was warum wieso weshalb wann wo " +
        "wen wem wessen mit von vom fuer auf im in an am zu zur zum bei nach ueber um aus als auch nicht kein keine deine dein deiner dir dich du wir ihr sie er es sich " +
        "mehr noch nur schon wenn dass weil the a an and or is are was were be to of for on at by with how why what who when where this that it its your you our we they not no " +
        "do does did can will vs es gibt man mal immer jetzt neue neuen neu wirklich eigentlich").split(' ').toSet()

    private val fillerFolded: Set<String> by lazy { FILLER.map(::fold).toSet() }

    private val keywords: List<Pair<String, List<String>>> = TABLE.map { (e, k) -> e to k.split(' ').filter { it.isNotBlank() }.map(::fold) }

    private val cache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 200
    }

    internal fun fold(s: String): String = s.lowercase().replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
        .replace("ae", "a").replace("oe", "o").replace("ue", "u")

    internal fun words(title: String): List<String> =
        fold(title).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in fillerFolded }

    /** The suggested emoji, or null for a title shorter than [MIN_TITLE] characters. Cached per (trimmed, lower-case) title. */
    fun suggest(title: String): String? {
        val t = title.trim()
        if (t.length < MIN_TITLE) return null
        val key = t.lowercase()
        synchronized(cache) { cache[key]?.let { return it } }
        val r = match(t)
        synchronized(cache) { cache[key] = r }
        return r
    }

    /** Table lookup without cache: highest score wins (exact word 3, prefix 2), ties go to the earlier table row. */
    fun match(title: String): String {
        val ws = words(title)
        if (ws.isEmpty()) return FALLBACK
        var best = FALLBACK; var bestScore = 0
        for ((e, ks) in keywords) {
            var score = 0
            for (w in ws) for (k in ks) {
                score += when {
                    w == k -> 3
                    w.length >= 4 && k.length >= 4 && (w.startsWith(k) || k.startsWith(w)) -> 2
                    else -> 0
                }
            }
            if (score > bestScore) { best = e; bestScore = score }
        }
        return best
    }
}
