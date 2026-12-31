package dev.veil.launcher.ui

import java.text.Normalizer
import java.util.Locale

/**
 * One real channel after cleaning UniTV's raw labels: quality tags (HD/UHD/4K…) stripped, `&amp;`
 * decoded and duplicate variants of the same channel merged into a single entry.
 *
 * Pure data — no Android/Compose imports — so every rule here is covered by JVM unit tests
 * (`LiveCatalogTest`). The spec these rules were ported from lives next to the design research notes.
 */
data class LiveChannel(
    /** Stable key derived from the display name; also what the "Recentes" list stores. */
    val id: String,
    /** Clean display name, e.g. `Globo SP`, `SporTV 2`, `A&E`. */
    val name: String,
    /** Wordmark shown big on the tile, e.g. `Globo` for `Globo SP`. Equals [name] when there is no variant. */
    val mark: String,
    /** Variant after the wordmark (`SP`, `2`, `News`), or null when the channel is just the brand. */
    val sub: String?,
    /**
     * Exact label from UniTV's own list. Pass this — never [name] — to `openUniTvChannel`, so the
     * launcher's channel cache matches it.
     */
    val openAs: String,
    val cat: LiveCat,
    /** Lowercase brand id used for the tile art and ordering (e.g. `globo`, `sportv`, `telecine`); empty if unknown. */
    val brand: String,
    /** Best quality tag found among the raw variants: HD, UHD, 4K, FHD or SD (HDTV counts as HD). Null if none. */
    val quality: String?,
)

/** The nine kinds of channel in the catalog, declared in the order they appear on screen. */
enum class LiveCat(val title: String) {
    ABERTOS("Abertos"),
    ESPORTES("Esportes"),
    FILMES("Filmes e séries"),
    NOTICIAS("Notícias"),
    INFANTIL("Infantil"),
    DOCS("Documentários"),
    VARIEDADES("Variedades"),
    REGIONAIS("Regionais"),
    INTERNACIONAIS("Internacionais"),
}

/** Tabs of the live screen: everything, recently opened, or one category. */
sealed interface LiveTab {
    val title: String

    data object All : LiveTab {
        override val title: String = "Todos"
    }

    data object Recent : LiveTab {
        override val title: String = "Recentes"
    }

    data class Category(val cat: LiveCat) : LiveTab {
        override val title: String get() = cat.title
    }
}

/** Rows of the "Todos" grid: section headers (full span) followed by their channels. */
sealed interface LiveRow {
    val key: String

    data class Header(val cat: LiveCat, val count: Int) : LiveRow {
        override val key: String get() = "h:" + cat.name
    }

    data class Channel(val channel: LiveChannel) : LiveRow {
        override val key: String get() = "c:" + channel.id
    }
}

// ---- Tables generated from the research spec (spec.py) - edit both together ----------------

private val ACRONYMS: Set<String> = setOf("a10", "abc", "amc", "axn", "ba", "bbc", "bh", "bis", "cbs", "ce", "cnbc", "cnn", "dazn", "df", "eptv", "es", "f1", "fox", "fs", "gnt", "go", "h2", "hbo", "hgtv", "id", "impd", "istv", "lnf", "mg", "nba", "nfl", "nhk", "nsc", "off", "pa", "pe", "pr", "pt", "rbatv", "rbi", "rbs", "ric", "rit", "rj", "rpc", "rs", "rtp", "sat", "sbt", "sc", "sp", "tcm", "tem", "tlc", "tnt", "tv", "tve", "tvi", "tvt", "ufc", "usa")

private val TOKEN_FIX: Map<String, String> = mapOf(
    "sportv" to "SporTV", "cazetv" to "CazéTV", "globoplay" to "Globoplay",
    "cinemax" to "CineMax", "dreamworks" to "DreamWorks", "nicktoons" to "NickToons",
    "agromais" to "AgroMais", "xsports" to "XSports", "goat" to "GOAT",
    "kpop" to "Kpop", "redetv!" to "RedeTV!", "pres." to "Pres.",
    "thathi" to "Thathi", "intertv" to "InterTV",
)

private val ACCENTS: Map<String, String> = mapOf(
    "brasilia" to "Brasília", "goiania" to "Goiânia", "belem" to "Belém",
    "sao" to "São", "luis" to "Luís", "ribeirao" to "Ribeirão",
    "vitoria" to "Vitória", "macapa" to "Macapá", "piaui" to "Piauí",
    "parana" to "Paraná", "chapeco" to "Chapecó", "florianopolis" to "Florianópolis",
    "cuiaba" to "Cuiabá", "goias" to "Goiás", "critica" to "Crítica",
    "educacao" to "Educação", "formula" to "Fórmula", "familia" to "Família",
    "amazonica" to "Amazônica", "diario" to "Diário", "america" to "América",
    "rondonia" to "Rondônia", "paraiba" to "Paraíba", "uberlandia" to "Uberlândia",
    "taubate" to "Taubaté", "jose" to "José", "series" to "Séries",
    "ceara" to "Ceará", "maranhao" to "Maranhão", "espirito" to "Espírito",
    "santo" to "Santo",
)

private val SPECIAL: Map<String, String> = mapOf(
    "e" to "E!", "a e" to "A&E",
    "sabor arte" to "Sabor & Arte", "film arts" to "Film & Arts",
    "discovery h h" to "Discovery H&H", "cn cartoon" to "Cartoon Network",
    "national geographic" to "Nat Geo", "nat geo wild" to "Nat Geo Wild",
    "tnt series" to "TNT Séries", "ra tim bum" to "Rá Tim Bum",
    "life time" to "Lifetime", "lifetime" to "Lifetime",
    "curta" to "Curta!", "the fast and the furious" to "Fast & Furious",
    "winners of oscar" to "Vencedores do Oscar", "top movies 2025" to "Top Filmes 2025",
    "abc news us" to "ABC News", "formula1 f1" to "Fórmula 1",
    "hbo dub" to "HBO Dub", "ge tv" to "ge tv",
    "tv a critica" to "TV A Crítica", "record news mg go" to "Record News MG/GO",
    "tv5 monde" to "TV5 Monde", "netflix eventos 2026" to "Netflix Eventos 2026",
    "rede tv" to "RedeTV!", "rede tv parana" to "RedeTV! Paraná",
    "th band litoral" to "TH+ Band Litoral", "sportv2" to "SporTV 2",
    "sportv3" to "SporTV 3", "veja tv" to "Veja+",
    "tve" to "TVE", "tv cine" to "TV Cine",
    "tve bahia" to "TVE Bahia", "rtp 1" to "RTP 1",
    "rai italia" to "Rai Italia", "canal 11" to "Canal 11",
    "porto canal" to "Porto Canal", "tvi" to "TVI",
    "tv cine emotion" to "TV Cine Emotion", "tv cine top" to "TV Cine Top",
    "tv cine action" to "TV Cine Action", "tv cine edition" to "TV Cine Edition",
    "red bull tv" to "Red Bull TV",
)

private class BrandRule(val id: String, val pattern: Regex, val wordmark: String)

private fun rule(id: String, regex: String, wordmark: String) = BrandRule(id, Regex(regex), wordmark)

private val BRANDS: List<BrandRule> = listOf(
    rule("globonews", "^globo news\\b", "Globo News"), rule("globoplay", "^globoplay\\b", "Globoplay"),
    rule("ge", "^ge tv\\b", "ge tv"), rule("sbtnews", "^sbt news\\b", "SBT News"),
    rule("recordnews", "^record news\\b", "Record News"), rule("bandnews", "^band news\\b", "Band News"),
    rule("bandsports", "^band sports\\b", "Band Sports"), rule("sportv", "^sportv\\b", "SporTV"),
    rule("premiere", "^premiere\\b", "Premiere"), rule("combate", "^combate\\b", "Combate"),
    rule("ufc", "^ufc\\b", "UFC"), rule("f1", "^formula ?1\\b", "Fórmula 1"),
    rule("cazetv", "^cazetv\\b", "CazéTV"), rule("goat", "^canal goat\\b", "Canal GOAT"),
    rule("dazn", "^dazn\\b", "DAZN"), rule("sporttv", "^sport tv\\b", "Sport TV"),
    rule("eurosport", "^eurosport\\b", "Eurosport"), rule("foxfs", "^fox fs\\b", "FOX FS"),
    rule("cbs", "^cbs sports\\b", "CBS Sports"), rule("nba", "^nba\\b", "NBA"),
    rule("nfl", "^nfl\\b", "NFL"), rule("golfchannel", "^golf channel\\b", "Golf Channel"),
    rule("redbull", "^red bull tv\\b", "Red Bull TV"), rule("sporting", "^sporting tv\\b", "Sporting TV"),
    rule("benfica", "^benfica tv\\b", "Benfica TV"), rule("lnf", "^lnf tv\\b", "LNF TV"),
    rule("xsports", "^xsports\\b", "XSports"), rule("esports", "^esports\\b", "Esports"),
    rule("copinha", "^copinha\\b", "Copinha"), rule("terceirona", "^terceirona\\b", "Terceirona"),
    rule("discoverykids", "^discovery kids\\b", "Discovery Kids"), rule("discovery", "^discovery\\b", "Discovery"),
    rule("history", "^history\\b", "History"), rule("h2", "^h2\\b", "H2"),
    rule("natgeo", "^nat geo\\b", "Nat Geo"), rule("animalplanet", "^animal planet\\b", "Animal Planet"),
    rule("tlc", "^tlc\\b", "TLC"), rule("id", "^id\\b", "ID"),
    rule("foodnetwork", "^food network\\b", "Food Network"), rule("hgtv", "^hgtv\\b", "HGTV"),
    rule("cartoonito", "^cartoonito\\b", "Cartoonito"), rule("cartoon", "^cartoon network\\b", "Cartoon Network"),
    rule("gloobinho", "^gloobinho\\b", "Gloobinho"), rule("gloob", "^gloob\\b", "Gloob"),
    rule("nicktoons", "^nicktoons\\b", "NickToons"), rule("dreamworks", "^dreamworks\\b", "DreamWorks"),
    rule("tooncast", "^tooncast\\b", "Tooncast"), rule("disney", "^disney\\b", "Disney"),
    rule("dragonball", "^dragon ball\\b", "Dragon Ball"), rule("raritimbum", "^ra tim bum\\b", "Rá Tim Bum"),
    rule("telecine", "^telecine\\b", "Telecine"), rule("hbomax", "^hbo max\\b", "HBO Max"),
    rule("hbo", "^hbo\\b", "HBO"), rule("tnt", "^tnt\\b", "TNT"),
    rule("megapix", "^megapix\\b", "Megapix"), rule("space", "^space\\b", "Space"),
    rule("axn", "^axn\\b", "AXN"), rule("warner", "^warner\\b", "Warner"),
    rule("sony", "^sony\\b", "Sony"), rule("studiouniversal", "^studio universal\\b", "Studio Universal"),
    rule("universal", "^universal\\b", "Universal"), rule("cinemax", "^cinemax\\b", "CineMax"),
    rule("paramount", "^paramount\\b", "Paramount+"), rule("primevideo", "^amazon prime video\\b", "Amazon Prime Video"),
    rule("netflix", "^netflix\\b", "Netflix"), rule("appletv", "^apple tv\\b", "Apple TV+"),
    rule("canalbrasil", "^canal brasil\\b", "Canal Brasil"), rule("amc", "^amc\\b", "AMC"),
    rule("tcm", "^tcm\\b", "TCM"), rule("curta", "^curta\\b", "Curta!"),
    rule("lifetime", "^lifetime\\b", "Lifetime"), rule("filmarts", "^film arts\\b", "Film & Arts"),
    rule("usa", "^usa network\\b", "USA Network"), rule("cnn", "^cnn\\b", "CNN"),
    rule("jovempan", "^jovem pan\\b", "Jovem Pan"), rule("bbc", "^bbc\\b", "BBC"),
    rule("bloomberg", "^bloomberg\\b", "Bloomberg"), rule("cnbc", "^cnbc\\b", "CNBC"),
    rule("timesbrasil", "^times brasil\\b", "Times Brasil"), rule("abc", "^abc news\\b", "ABC News"),
    rule("tvt", "^tvt news\\b", "TVT"), rule("veja", "^veja\\b", "Veja+"),
    rule("multishow", "^multishow\\b", "Multishow"), rule("gnt", "^gnt\\b", "GNT"),
    rule("bis", "^bis\\b", "BIS"), rule("off", "^off\\b", "OFF"),
    rule("woohoo", "^woohoo\\b", "Woohoo"), rule("dumdum", "^dum dum\\b", "Dum Dum"),
    rule("aande", "^a e\\b", "A&E"), rule("ee", "^e\\b", "E!"),
    rule("arte1", "^arte 1\\b", "Arte 1"), rule("saborarte", "^sabor arte\\b", "Sabor & Arte"),
    rule("canalrural", "^canal rural\\b", "Canal Rural"), rule("agromais", "^agromais\\b", "AgroMais"),
    rule("agro", "^agro\\b", "Agro"), rule("canaldoboi", "^canal do boi\\b", "Canal do Boi"),
    rule("terraviva", "^terra viva\\b", "Terra Viva"), rule("fish", "^fish tv\\b", "Fish TV"),
    rule("climatempo", "^tv climatempo\\b", "TV Climatempo"), rule("modoviagem", "^modo viagem\\b", "Modo Viagem"),
    rule("travelbox", "^travel box\\b", "Travel Box"), rule("primebox", "^prime box\\b", "Prime Box"),
    rule("musicbox", "^music box\\b", "Music Box"), rule("kpop", "^kpop tv\\b", "Kpop TV"),
    rule("fashion", "^fashion tv\\b", "Fashion TV"), rule("playtv", "^play tv\\b", "Play TV"),
    rule("dog", "^dog\\b", "Dog"), rule("destaque", "^destaque\\b", "Destaque"),
    rule("markket", "^markket\\b", "Markket"), rule("rbi", "^rbi\\b", "RBI"),
    rule("globo", "^globo\\b", "Globo"), rule("sbt", "^sbt\\b", "SBT"),
    rule("record", "^record\\b", "Record"), rule("band", "^band\\b", "Band"),
    rule("redetv", "^rede ?tv\\b", "RedeTV!"), rule("cultura", "^tv cultura\\b", "TV Cultura"),
    rule("tvbrasil", "^tv brasil\\b", "TV Brasil"), rule("tvcine", "^tv cine\\b", "TV Cine"),
    rule("rtp", "^rtp\\b", "RTP"), rule("tvi", "^tvi\\b", "TVI"),
    rule("nhk", "^nhk\\b", "NHK"), rule("tv5", "^tv5\\b", "TV5"),
    rule("canal11", "^canal 11\\b", "Canal 11"), rule("porto", "^porto canal\\b", "Porto Canal"),
    rule("rai", "^rai\\b", "Rai"), rule("eptv", "^eptv\\b", "EPTV"),
    rule("rpc", "^rpc\\b", "RPC"), rule("nsc", "^nsc\\b", "NSC"),
    rule("intertv", "^intertv\\b", "InterTV"), rule("amazonica", "^rede amazonica\\b", "Rede Amazônica"),
    rule("tvtem", "^tv tem\\b", "TV TEM"), rule("tvmorena", "^tv morena\\b", "TV Morena"),
    rule("tvcentroamerica", "^tv centro america\\b", "TV Centro América"), rule("tvanhanguera", "^tv anhanguera\\b", "TV Anhanguera"),
    rule("tvliberal", "^tv liberal\\b", "TV Liberal"), rule("tvalterosa", "^tv alterosa\\b", "TV Alterosa"),
    rule("tvasabranca", "^tv asa branca\\b", "TV Asa Branca"), rule("tvclube", "^tv clube\\b", "TV Clube"),
    rule("tvverdesmares", "^tv verdes mares\\b", "TV Verdes Mares"), rule("tvbahia", "^tv bahia\\b", "TV Bahia"),
    rule("tve", "^tve\\b", "TVE"), rule("rbs", "^rbs\\b", "RBS"),
    rule("tvdiario", "^tv diario\\b", "TV Diário"), rule("redeminas", "^rede minas\\b", "Rede Minas"),
    rule("redesuper", "^rede super\\b", "Rede Super"), rule("redemassa", "^rede massa\\b", "Rede Massa"),
    rule("rbatv", "^rbatv\\b", "RBATV"), rule("thband", "^th band\\b", "TH+ Band"),
    rule("thathi", "^tv thathi\\b", "TV Thathi"), rule("tvcarioca", "^tv carioca\\b", "TV Carioca.net"),
)

private val REGIONAL_RE = Regex(
    "^(eptv|rpc|nsc|inter ?tv|rede amazonica|rbs|tve|rede minas|rede super|rede massa|rbatv|gazeta|tv bahia|tv carioca|tv sergipe|tv ponta negra|tv tropical|tv aratu|tv cabo branco|tv vanguarda|tv guararapes|tv serra dourada|tv jangadeiro|tv santa cruz|tv sudoeste|tv cidade verde|tv a critica|tv mirante|tv clube|tv thathi|th band|tv tem|tv morena|tv centro america|tv anhanguera|tv liberal|tv alterosa|tv asa branca|tv verdes mares|tv diario)\\b|\\bglobo (sorocaba|natal|pernambuco|eptv|rede amazonica|tv verdes mares|tv gazeta|tv tribuna|tv anhanguera|tv oeste)\\b|\\brecord (tv|bahia|belem|bh|campinas|franca|guararapes|litoral|manaus|minas|multi|paraiba|paulista|piaui|rondonia|uberlandia|atalaia|brasilia|cidade|goias|itapoan|ric|rio|rs|sp)\\b|^band (bahia|brasilia|campinas|ce|manaus|mg|natal|parana|porto alegre|pres|rj|rs|sat|taubate|tv tribuna|litoral)\\b|^sbt (belem|brasilia|campinas|interior|nordeste|ponta verde|rj|rs|tv|goias|para|pernambuco|alagoas|ceara|minas|sergipe)\\b|^rede ?tv parana\\b"
)

private val RULES: List<Pair<LiveCat, Regex>> = listOf(
    LiveCat.ESPORTES to Regex("\\b(sportv\\d*|sport tv|premiere|combate|ufc|formula1|f1|copinha|terceirona|band sports|fox fs|esports|dazn|cazetv|xsports|eurosport|sporting tv|benfica tv|nba|nfl|cbs sports|golf channel|red bull tv|ge tv|lnf tv|canal goat|espn)\\b"),
    LiveCat.NOTICIAS to Regex("\\b(cnn|globo news|band news|record news|sbt news|bbc|bloomberg|cnbc|jovem pan news|abc news|tvt news|veja|times brasil)\\b"),
    LiveCat.FILMES to Regex("\\b(telecine|hbo|cinemax|megapix|tnt|axn|space|warner|sony|universal|studio universal|amc|tcm|film arts|canal brasil|curta|life time|lifetime|usa network|paramount|amazon prime video|netflix|apple tv|globoplay novelas|007|resident evil|game of thrones|velozes furiosos|vikings|harry potter|the fast and the furious|todas as flores|dom|senhor dos aneis|winners of oscar|top movies|vencedores do oscar|top filmes)\\b"),
    LiveCat.INFANTIL to Regex("\\b(cartoonito|cartoon network|cn cartoon|gloob|gloobinho|discovery kids|adult swim|dragon ball|ursos sem curso|nicktoons|tooncast|anime tv|dreamworks|simpsons|ra tim bum|disney|retro cartoon)\\b"),
    LiveCat.DOCS to Regex("\\b(discovery|history|h2|animal planet|nat geo|national geographic|tlc|investigacao|food network|hgtv)\\b|^id\\b"),
    LiveCat.REGIONAIS to Regex("^(eptv|rpc|nsc|inter ?tv|rede amazonica|rbs|tve|rede minas|rede super|rede massa|rbatv|gazeta|tv bahia|tv carioca|tv sergipe|tv ponta negra|tv tropical|tv aratu|tv cabo branco|tv vanguarda|tv guararapes|tv serra dourada|tv jangadeiro|tv santa cruz|tv sudoeste|tv cidade verde|tv a critica|tv mirante|tv clube|tv thathi|th band|tv tem|tv morena|tv centro america|tv anhanguera|tv liberal|tv alterosa|tv asa branca|tv verdes mares|tv diario)\\b|\\bglobo (sorocaba|natal|pernambuco|eptv|rede amazonica|tv verdes mares|tv gazeta|tv tribuna|tv anhanguera|tv oeste)\\b|\\brecord (tv|bahia|belem|bh|campinas|franca|guararapes|litoral|manaus|minas|multi|paraiba|paulista|piaui|rondonia|uberlandia|atalaia|brasilia|cidade|goias|itapoan|ric|rio|rs|sp)\\b|^band (bahia|brasilia|campinas|ce|manaus|mg|natal|parana|porto alegre|pres|rj|rs|sat|taubate|tv tribuna|litoral)\\b|^sbt (belem|brasilia|campinas|interior|nordeste|ponta verde|rj|rs|tv|goias|para|pernambuco|alagoas|ceara|minas|sergipe)\\b|^rede ?tv parana\\b"),
    LiveCat.INTERNACIONAIS to Regex("\\b(rtp|canal 11|porto canal|tvi|rai|tv5|nhk|tv cine)\\b"),
    LiveCat.ABERTOS to Regex("\\b(globo|sbt|record|band|rede ?tv|cultura|tv brasil|rede vida|rede familia|tv pai eterno|novo tempo|evangelizar|rede gospel|rede brasil|futura|canal educacao|canal gov|tve|tv aparecida|rit|istv|impd)\\b"),
    LiveCat.VARIEDADES to Regex("\\b(multishow|bis|off|gnt|woohoo|dum dum|canal rural|agro|agromais|canal do boi|terra viva|climatempo|fish tv|modo viagem|travel box|prime box|sabor arte|fashion tv|music box|kpop|play tv|arte 1|dog|rbi|destaque|markket)\\b|(^| )e\$|(^| )a e\$"),
)

private val BRAND_RANK: Map<LiveCat, Map<String, Int>> = mapOf(
    LiveCat.ABERTOS to mapOf("globo" to 0, "sbt" to 1, "record" to 2, "band" to 3, "redetv" to 4, "cultura" to 5, "tvbrasil" to 6),
    LiveCat.ESPORTES to mapOf("sportv" to 0, "premiere" to 1, "combate" to 2, "ufc" to 3, "cazetv" to 4, "bandsports" to 5, "f1" to 6, "dazn" to 7, "sporttv" to 8, "eurosport" to 9, "foxfs" to 10, "goat" to 11, "nba" to 12, "nfl" to 13, "cbs" to 14, "golfchannel" to 15, "redbull" to 16, "sporting" to 17, "benfica" to 18, "lnf" to 19, "xsports" to 20, "esports" to 21, "ge" to 22, "copinha" to 23, "terceirona" to 24),
    LiveCat.FILMES to mapOf("telecine" to 0, "hbomax" to 1, "hbo" to 2, "tnt" to 3, "megapix" to 4, "space" to 5, "axn" to 6, "warner" to 7, "sony" to 8, "universal" to 9, "studiouniversal" to 10, "cinemax" to 11, "paramount" to 12, "primevideo" to 13, "netflix" to 14, "appletv" to 15, "globoplay" to 16, "canalbrasil" to 17, "amc" to 18, "tcm" to 19, "curta" to 20, "lifetime" to 21, "filmarts" to 22, "usa" to 23),
    LiveCat.NOTICIAS to mapOf("globonews" to 0, "cnn" to 1, "bandnews" to 2, "recordnews" to 3, "sbtnews" to 4, "jovempan" to 5, "bbc" to 6, "bloomberg" to 7, "cnbc" to 8, "timesbrasil" to 9, "abc" to 10, "tvt" to 11, "veja" to 12),
    LiveCat.INFANTIL to mapOf("cartoon" to 0, "cartoonito" to 1, "discoverykids" to 2, "gloob" to 3, "gloobinho" to 4, "nicktoons" to 5, "dreamworks" to 6, "tooncast" to 7, "disney" to 8, "dragonball" to 9, "raritimbum" to 10),
    LiveCat.DOCS to mapOf("discovery" to 0, "history" to 1, "h2" to 2, "natgeo" to 3, "animalplanet" to 4, "tlc" to 5, "id" to 6, "foodnetwork" to 7, "hgtv" to 8),
    LiveCat.VARIEDADES to mapOf("multishow" to 0, "gnt" to 1, "bis" to 2, "off" to 3, "woohoo" to 4, "dumdum" to 5, "ee" to 6, "aande" to 7, "arte1" to 8, "saborarte" to 9, "modoviagem" to 10, "fish" to 11, "canalrural" to 12, "agromais" to 13, "agro" to 14, "canaldoboi" to 15, "terraviva" to 16, "climatempo" to 17, "travelbox" to 18, "primebox" to 19, "musicbox" to 20, "kpop" to 21, "fashion" to 22, "playtv" to 23, "dog" to 24),
    LiveCat.REGIONAIS to mapOf("globo" to 0, "eptv" to 1, "rpc" to 2, "nsc" to 3, "intertv" to 4, "amazonica" to 5, "tvtem" to 6, "tvmorena" to 7, "tvcentroamerica" to 8, "tvanhanguera" to 9, "tvliberal" to 10, "tvalterosa" to 11, "tvasabranca" to 12, "tvclube" to 13, "tvverdesmares" to 14, "rbs" to 15, "tvbahia" to 16, "tve" to 17, "record" to 18, "band" to 19, "sbt" to 20, "redetv" to 21),
    LiveCat.INTERNACIONAIS to mapOf("rtp" to 0, "canal11" to 1, "porto" to 2, "rai" to 3, "tv5" to 4, "nhk" to 5, "tvi" to 6, "tvcine" to 7),
)

private val SUB_ORDER: Map<String, List<String>> = mapOf(
    "globo" to listOf("SP", "RJ", "Minas", "Brasília", "PR", "RS", "Recife", "Nordeste"),
    "globo-regionais" to listOf("Sorocaba", "Natal", "Pernambuco", "EPTV Campinas", "EPTV Varginha", "Rede Amazônica Manaus", "TV Verdes Mares Fortaleza", "TV Gazeta Vitória", "TV Tribuna Santos", "TV Anhanguera Goiânia", "TV Oeste"),
    "hbo" to listOf("2", "Plus", "Signature", "Family", "Mundi", "Pop", "Xtreme", "Dub"),
    "telecine" to listOf("Premium", "Action", "Pipoca", "Touch", "Cult", "Fun"),
    "tnt" to listOf("Séries", "Novelas"),
    "discovery" to listOf("Turbo", "Science", "H&H", "Theater", "World"),
    "dragonball" to listOf("Z", "Super"),
    "cnn" to listOf("Brasil", "International", "Money"),
    "tvcine" to listOf("Top", "Action", "Emotion", "Edition"),
    "premiere" to listOf("Clubes 1"),
)

// ---- Quality tags ------------------------------------------------------------------------------

private val QTOKENS: Set<String> = setOf("hd", "hd+", "uhd", "4k", "hdtv", "fhd", "sd")
private val QNORM: Map<String, String> = mapOf(
    "HD" to "HD", "HD+" to "HD", "HDTV" to "HD", "FHD" to "FHD", "SD" to "SD", "UHD" to "UHD", "4K" to "4K",
)
private const val QRANK_NONE = 3

// ---- Text helpers ------------------------------------------------------------------------------

private val WS = Regex("\\s+")
private val NON_KEY = Regex("[^a-z0-9]+")
private val NON_CORE = Regex("[^a-z0-9]")
private val NON_WORD = Regex("[^A-Za-zÀ-ÿ0-9]")
private val LETTERS = Regex("[A-Za-zÀ-ÿ]+")
private val SMALL = setOf(
    "de", "da", "do", "das", "dos", "e", "o", "os", "as", "no", "na", "nos", "nas", "em",
    "of", "the", "and", "to", "for", "a", "an",
)

/** Lowercase, accent-free form of [s] (NFD with combining marks dropped). */
internal fun asciiFold(s: String): String {
    if (s.all { it.code < 128 }) return s.lowercase(Locale.ROOT)
    val nfd = Normalizer.normalize(s, Normalizer.Form.NFD)
    val sb = StringBuilder(nfd.length)
    for (c in nfd) {
        val t = Character.getType(c)
        if (t != Character.NON_SPACING_MARK.toInt() &&
            t != Character.COMBINING_SPACING_MARK.toInt() &&
            t != Character.ENCLOSING_MARK.toInt()
        ) sb.append(c)
    }
    return sb.toString().lowercase(Locale.ROOT)
}

/** Normalised key: lowercase ASCII words separated by single spaces. */
internal fun keyOf(s: String): String = NON_KEY.replace(asciiFold(s), " ").trim()

private fun tokens(s: String): List<String> {
    val t = s.replace('\u00A0', ' ').trim()
    return if (t.isEmpty()) emptyList() else t.split(WS)
}

/** Splits a raw UniTV label into the base name and the quality tags that were removed from it. */
internal fun splitQuality(raw: String): Pair<String, List<String>> {
    val s = raw.replace("&amp;", "&")
    val kept = ArrayList<String>()
    val quals = ArrayList<String>()
    for (t in tokens(s)) {
        val tl = asciiFold(t).trim('.', ',')
        if (tl in QTOKENS) {
            quals.add(QNORM.getValue(tl.uppercase(Locale.ROOT)))
        } else {
            kept.add(t)
        }
    }
    return kept.joinToString(" ") to quals
}

private fun caseToken(tok: String, first: Boolean): String {
    val folded = asciiFold(tok)
    val low = folded.trim('.', ',')
    if (low in TOKEN_FIX && folded == low) return TOKEN_FIX.getValue(low)
    ACCENTS[low]?.let { return it }
    val core = NON_CORE.replace(folded, "")
    if (core in ACRONYMS && core.length <= 5 && core.isNotEmpty()) {
        return if (!NON_WORD.containsMatchIn(tok)) tok.uppercase(Locale.ROOT)
        else LETTERS.replace(tok) { it.value.uppercase(Locale.ROOT) }
    }
    if (!first && low in SMALL) return low
    if (tok.none { it.isLetter() }) return tok
    return tok.substring(0, 1).uppercase(Locale.ROOT) + tok.substring(1).lowercase(Locale.ROOT)
}

/** Turns a base name like `GLOBO SP` or `TNT SERIES` into its display form (`Globo SP`, `TNT Séries`). */
internal fun displayName(base: String): String {
    val k = keyOf(base)
    SPECIAL[k]?.let { return it }
    var toks = tokens(base)
    if (toks.size > 1 && asciiFold(toks.last()) == "pt") toks = toks.dropLast(1)
    val kl = toks.map { keyOf(it) }
    toks = when {
        kl.size >= 2 && kl[0] == "tv" && kl[1] == "globo" -> toks.drop(1)
        kl.size >= 2 && kl[0] == "tv" && kl[1] == "record" -> listOf("Record") + toks.drop(2)
        kl.size >= 2 && kl[0] == "record" && kl[1] == "tv" -> listOf("Record") + toks.drop(2)
        kl.size == 3 && kl[0] == "tv" && kl[1] == "rede" && kl[2] == "gospel" -> listOf("Rede", "Gospel")
        else -> toks
    }
    val merged = ArrayList<String>(toks.size)
    var i = 0
    while (i < toks.size) {
        val a = asciiFold(toks[i])
        if (a == "intertv" || (a == "inter" && i + 1 < toks.size && asciiFold(toks[i + 1]) == "tv")) {
            merged.add("InterTV")
            i += if (a == "inter") 2 else 1
        } else {
            merged.add(toks[i])
            i += 1
        }
    }
    return merged.mapIndexed { idx, t -> caseToken(t, idx == 0) }.joinToString(" ")
}

// ---- Brands, lockup, categories ----------------------------------------------------------------

private fun brandOf(display: String): BrandRule? {
    val k = keyOf(display)
    return BRANDS.firstOrNull { it.pattern.containsMatchIn(k) }
}

/** Splits a display name into the brand wordmark and its variant (`Globo` + `SP`). */
private fun lockup(display: String, wordmark: String): Pair<String, String?> {
    if (wordmark.isEmpty()) return display to null
    if (display == wordmark) return wordmark to null
    if (display.startsWith("$wordmark ")) return wordmark to display.substring(wordmark.length + 1)
    return display to null
}

/** Classifies from the raw UniTV key first (keeps `record tv sp`, `formula1 f1`, `the fast and the furious`). */
private fun classify(rawKey: String, fallbackKey: String): LiveCat {
    for (src in listOf(rawKey, fallbackKey)) {
        for ((cat, rx) in RULES) if (rx.containsMatchIn(src)) return cat
    }
    return LiveCat.VARIEDADES
}

// ---- Ordering ----------------------------------------------------------------------------------

private data class SubKey(val group: Int, val index: Int, val number: Int, val text: String)

private fun subKey(cat: LiveCat, brand: String, sub: String?): SubKey {
    if (sub == null) return SubKey(0, 0, 0, "")
    val order = if (cat == LiveCat.REGIONAIS && brand == "globo") SUB_ORDER["globo-regionais"]
    else SUB_ORDER[brand]
    val idx = order?.indexOf(sub) ?: -1
    if (idx >= 0) return SubKey(1, idx, 0, "")
    val n = sub.toIntOrNull()
    if (n != null) return SubKey(2, 0, n, "")
    return SubKey(3, 0, 0, keyOf(sub))
}

private fun qRank(q: String): Int = when (q) {
    "HD" -> 0
    "HD+" -> 1
    "UHD" -> 2
    "4K" -> 4
    "FHD" -> 5
    "SD" -> 6
    else -> QRANK_NONE
}

// ---- Public catalog API ------------------------------------------------------------------------

private class Group(val display: String) {
    val labels = ArrayList<Pair<String, List<String>>>()
    val rawKeys = ArrayList<String>()
}

internal fun liveChannelId(raw: String): String = keyOf(displayName(splitQuality(raw.trim()).first))

/**
 * Builds the live catalog from UniTV's raw channel labels:
 * cleans names, merges quality variants of the same channel (keeping the best raw label as [LiveChannel.openAs]),
 * attaches brand/category and sorts by category, curated brand rank and variant order.
 */
fun buildLiveCatalog(raw: List<String>): List<LiveChannel> {
    val groups = LinkedHashMap<String, Group>()
    for (line in raw) {
        val label = line.trim()
        if (label.isEmpty()) continue
        val (base, quals) = splitQuality(label)
        if (base.isBlank()) continue
        val disp = displayName(base)
        val dk = keyOf(disp)
        if (dk.isEmpty()) continue
        val g = groups.getOrPut(dk) { Group(disp) }
        g.labels.add(label to quals)
        g.rawKeys.add(keyOf(base))
    }
    class Entry(val channel: LiveChannel, val catOrder: Int, val rank: Int, val subKey: SubKey, val nameKey: String)

    val entries = ArrayList<Entry>(groups.size)
    for ((dk, g) in groups) {
        val best = g.labels.minWithOrNull(
            compareBy<Pair<String, List<String>>>(
                { if (it.second.isEmpty()) QRANK_NONE else it.second.minOf { q -> qRank(q) } },
                { it.first },
            ),
        )!!
        val quality = if (best.second.isEmpty()) null else best.second.minByOrNull { qRank(it) }
        val rule = brandOf(g.display)
        val brand = rule?.id ?: ""
        val wordmark = rule?.wordmark ?: ""
        val (mark, sub) = lockup(g.display, wordmark)
        val cat = classify(g.rawKeys[0], dk)
        val ch = LiveChannel(
            id = dk, name = g.display, mark = mark, sub = sub, openAs = best.first,
            cat = cat, brand = brand, quality = quality,
        )
        val rank = BRAND_RANK[cat]?.get(brand) ?: 50
        val sk = if (rank < 50) subKey(cat, brand, sub) else SubKey(0, 0, 0, "")
        entries.add(Entry(ch, cat.ordinal, rank, sk, keyOf(ch.name)))
    }
    entries.sortWith(
        compareBy<Entry> { it.catOrder }
            .thenBy { it.rank }
            .thenBy { it.subKey.group }
            .thenBy { it.subKey.index }
            .thenBy { it.subKey.number }
            .thenBy { it.subKey.text }
            .thenBy { it.nameKey },
    )
    return entries.map { it.channel }
}

internal class PreparedLiveCatalog(
    val channels: List<LiveChannel>,
    val categories: Map<LiveCat, List<LiveChannel>>,
    val rows: List<LiveRow>,
)

internal fun prepareLiveCatalog(live: List<String>, cached24: List<String>): PreparedLiveCatalog {
    val channels = buildLiveCatalog(live).ifEmpty { buildLiveCatalog(cached24) }
    return PreparedLiveCatalog(channels, channels.groupBy { it.cat }, liveAllRows(channels))
}

const val MAX_RECENTS = 24

/** Moves [id] to the front of the recent list (deduplicated, capped at [max]). */
fun touchRecent(ids: List<String>, id: String, max: Int = MAX_RECENTS): List<String> {
    if (max <= 0) return emptyList()
    val rest = ids.filter { it.isNotBlank() && it != id }.distinct()
    val out = if (id.isBlank()) rest else listOf(id) + rest
    return out.take(max)
}

/** Maps stored recent ids back to channels, keeping order and silently dropping ids that no longer exist. */
fun resolveRecent(ids: List<String>, catalog: List<LiveChannel>): List<LiveChannel> {
    if (ids.isEmpty() || catalog.isEmpty()) return emptyList()
    val byId = catalog.associateBy { it.id }
    val seen = HashSet<String>()
    val out = ArrayList<LiveChannel>(minOf(ids.size, MAX_RECENTS))
    for (id in ids) if (seen.add(id)) byId[id]?.let { out.add(it) }
    return out
}

/** Channels shown by a tab: the whole catalog, the resolved recents, or one category (already in curated order). */
fun liveTabChannels(tab: LiveTab, catalog: List<LiveChannel>, recents: List<LiveChannel>): List<LiveChannel> = when (tab) {
    LiveTab.All -> catalog
    LiveTab.Recent -> recents
    is LiveTab.Category -> catalog.filter { it.cat == tab.cat }
}

fun liveTabCount(tab: LiveTab, catalog: List<LiveChannel>, recents: List<LiveChannel>): Int = when (tab) {
    LiveTab.All -> catalog.size
    LiveTab.Recent -> recents.size
    is LiveTab.Category -> catalog.count { it.cat == tab.cat }
}

/** Flattens the "Todos" tab into full-span section headers plus channel rows, in catalog order. */
fun liveAllRows(catalog: List<LiveChannel>): List<LiveRow> {
    if (catalog.isEmpty()) return emptyList()
    val out = ArrayList<LiveRow>(catalog.size + LiveCat.values().size)
    var i = 0
    while (i < catalog.size) {
        val cat = catalog[i].cat
        var j = i
        while (j < catalog.size && catalog[j].cat == cat) j++
        out.add(LiveRow.Header(cat, j - i))
        for (k in i until j) out.add(LiveRow.Channel(catalog[k]))
        i = j
    }
    return out
}

// ---- Recently opened (persisted by LiveScreen in SharedPreferences "veil_live") ----------------

/** Serialises recent channel ids for SharedPreferences (ids are lowercase words and numbers; no commas). */
fun encodeRecents(ids: List<String>): String =
    ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_RECENTS).joinToString(",")

/** Parses the stored recent ids back; tolerant of null, blanks, duplicates and legacy over-long lists. */
fun decodeRecents(raw: String?): List<String> =
    if (raw.isNullOrBlank()) emptyList()
    else raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_RECENTS)

// ---- Presentation helpers (wordmark sizes per surface, short category kicker) -------------------

/**
 * Wordmark size (sp) inside the 136 dp-wide channel tile: short marks get display type, long marks shrink
 * and may wrap into two lines (the variant tag, when present, sits right below the wordmark).
 */
fun liveTileMarkSp(mark: String): Float = when (mark.trim().length) {
    0 -> 20f
    in 1..3 -> 29f
    4 -> 26f
    5 -> 23f
    6 -> 21f
    in 7..8 -> 18f
    in 9..10 -> 15.5f
    in 11..12 -> 14f
    in 13..15 -> 12.5f
    else -> 11.5f
}

/** Wordmark size (sp) in the 260 dp spotlight card (224 dp of inner width), up to two lines. */
fun liveSpotlightMarkSp(mark: String): Float = when (mark.trim().length) {
    0 -> 32f
    in 1..3 -> 56f
    4 -> 48f
    5 -> 44f
    6 -> 38f
    in 7..8 -> 32f
    in 9..10 -> 28f
    in 11..12 -> 25f
    in 13..15 -> 22f
    in 16..19 -> 19.5f
    else -> 17f
}

/** Short category label for the tile kicker in mixed lists ("Filmes e séries" → "Filmes"). */
fun liveCatKicker(cat: LiveCat): String = when (cat) {
    LiveCat.ABERTOS -> "Abertos"
    LiveCat.ESPORTES -> "Esportes"
    LiveCat.FILMES -> "Filmes"
    LiveCat.NOTICIAS -> "Notícias"
    LiveCat.INFANTIL -> "Infantil"
    LiveCat.DOCS -> "Docs"
    LiveCat.VARIEDADES -> "Variedades"
    LiveCat.REGIONAIS -> "Regionais"
    LiveCat.INTERNACIONAIS -> "Internacional"
}
