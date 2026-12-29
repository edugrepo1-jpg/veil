package dev.veil.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure helpers of the Estante data layer (no Android/org.json needed). */
class WatchNowDataTest {
    private val br = """
        {
          "id": 550,
          "results": {
            "BR": {
              "link": "https://www.themoviedb.org/movie/550/watch?locale=BR",
              "flatrate": [
                {"logo_path": "/netflix.png", "provider_id": 8, "provider_name": "Netflix", "display_priority": 1},
                {"logo_path": "/disney.png", "provider_id": 337, "provider_name": "Disney Plus", "display_priority": 2},
                {"logo_path": "/netflix-dup.png", "provider_id": 8, "provider_name": "Netflix", "display_priority": 5}
              ],
              "rent": [
                {"logo_path": "/apple.png", "provider_id": 2, "provider_name": "Apple TV", "display_priority": 3},
                {"logo_path": "/google.png", "provider_id": 3, "provider_name": "Google Play Movies", "display_priority": 4}
              ],
              "buy": [
                {"logo_path": "/apple.png", "provider_id": 2, "provider_name": "Apple TV", "display_priority": 3}
              ],
              "free": [
                {"logo_path": "/globoplay.png", "provider_id": 307, "provider_name": "Globoplay", "display_priority": 0}
              ]
            },
            "US": {"link": "https://www.themoviedb.org/movie/550/watch?locale=US"}
          }
        }
    """.trimIndent()

    private fun providers(json: String = br, installed: Set<String>) =
        WatchNow.organize(WatchNow.parseOffers(json)!!, installed)

    @Test fun parsesRegionCategoriesAndLink() {
        val o = WatchNow.parseOffers(br)!!
        assertEquals("https://www.themoviedb.org/movie/550/watch?locale=BR", o.link)
        assertEquals(7, o.items.size)
        assertEquals(
            listOf(WatchNow.ProviderType.FLATRATE, WatchNow.ProviderType.FREE, WatchNow.ProviderType.RENT, WatchNow.ProviderType.BUY),
            o.items.map { it.type }.distinct(),
        )
        assertEquals(307, o.items.first { it.type == WatchNow.ProviderType.FREE }.providerId)
    }

    @Test fun installedStoreComesFirstAndEveryStoreIsActionable() {
        val a = providers(installed = setOf("com.netflix.ninja", "com.wbd.stream"))
        assertTrue(a.hasInstalled)
        assertEquals(WatchNow.ProviderType.FLATRATE, a.groups.first().type)
        val flat = a.groups.first().providers
        assertEquals(listOf("Netflix", "Disney+"), flat.map { it.name })
        // duplicate Netflix inside flatrate collapsed, lowest priority kept
        assertEquals("/netflix.png", flat[0].logoPath)
        assertEquals(1, flat[0].priority)
        assertEquals(setOf(WatchNow.ProviderType.FLATRATE), flat[0].types)
        assertEquals("com.netflix.ninja", flat[0].pkg)
        assertTrue(flat[0].installed)
        assertEquals("Você tem", flat[0].badge)
        assertEquals("https://image.tmdb.org/t/p/w92/netflix.png", flat[0].logo())
        assertEquals("com.disney.disneyplus", flat[1].pkg)
        assertFalse(flat[1].installed)
        assertNull(flat[1].badge)
        // groups: canonical order when only FLATRATE has an installed app
        assertEquals(
            listOf(WatchNow.ProviderType.FLATRATE, WatchNow.ProviderType.FREE, WatchNow.ProviderType.RENT, WatchNow.ProviderType.BUY),
            a.groups.map { it.type },
        )
        assertEquals(listOf("Globoplay"), a.groups[1].providers.map { it.name })
        assertEquals(listOf(8), a.installed.map { it.id })
        assertTrue(a.action(flat[0]) is WatchNow.ProviderAction.OpenApp)
        val open = a.action(flat[0]) as WatchNow.ProviderAction.OpenApp
        assertEquals("com.netflix.ninja", open.pkg)
        assertEquals(8, open.providerId)
        // not installed: still actionable, opens its Play Store page even though Netflix is installed
        assertEquals(WatchNow.ProviderAction.OpenStore("com.disney.disneyplus", 337), a.action(flat[1]))
        assertEquals(
            WatchNow.ProviderAction.OpenStore("com.apple.atve.androidtv.appletv", 2),
            a.action(a.providers.first { it.id == 2 }),
        )
    }

    @Test fun installedGroupIsLiftedAndDuplicateAcrossGroupsKept() {
        val a = providers(installed = setOf("com.apple.atve.androidtv.appletv"))
        assertEquals(
            listOf(WatchNow.ProviderType.RENT, WatchNow.ProviderType.BUY, WatchNow.ProviderType.FLATRATE, WatchNow.ProviderType.FREE),
            a.groups.map { it.type },
        )
        val rent = a.groups.first().providers
        assertEquals(listOf("Apple TV", "Google Play Movies"), rent.map { it.name })
        assertTrue(rent[0].installed)
        assertEquals(setOf(WatchNow.ProviderType.RENT, WatchNow.ProviderType.BUY), rent[0].types)
        assertFalse(rent[1].installed)
        assertNull(rent[1].pkg)
        // Apple TV appears in RENT and BUY, but counts once among the title's providers (5 distinct stores)
        assertEquals(5, a.providers.size)
        assertEquals(listOf(2), a.installed.map { it.id })
        assertEquals(WatchNow.ProviderAction.OpenStore("com.netflix.ninja", 8), a.action(a.providers.first { it.id == 8 }))
        // Google Play Movies has no known Android package: opens a Play Store search by name
        assertEquals(WatchNow.ProviderAction.OpenStoreSearch("Google Play Movies", 3), a.action(rent[1]))
    }

    @Test fun withNoInstalledStoreMappedProvidersOpenThePlayStore() {
        val a = providers(installed = emptySet())
        assertFalse(a.hasInstalled)
        assertEquals(
            listOf(WatchNow.ProviderType.FLATRATE, WatchNow.ProviderType.FREE, WatchNow.ProviderType.RENT, WatchNow.ProviderType.BUY),
            a.groups.map { it.type },
        )
        assertEquals(WatchNow.ProviderAction.OpenStore("com.netflix.ninja", 8), a.action(a.providers.first { it.id == 8 }))
        assertEquals(WatchNow.ProviderAction.OpenStore("com.apple.atve.androidtv.appletv", 2), a.action(a.providers.first { it.id == 2 }))
        // store with no known package: still actionable, opens a Play Store search by name
        assertEquals(WatchNow.ProviderAction.OpenStoreSearch("Google Play Movies", 3), a.action(a.providers.first { it.id == 3 }))
        assertEquals("market://details?id=com.netflix.ninja", WatchNow.storeUri("com.netflix.ninja"))
        assertEquals("https://play.google.com/store/apps/details?id=com.netflix.ninja", WatchNow.storeUrl("com.netflix.ninja"))
        assertEquals("market://search?q=Google%20Play%20Movies&c=apps", WatchNow.storeSearchUri("Google Play Movies"))
        assertEquals(
            "https://play.google.com/store/search?q=Google%20Play%20Movies&c=apps",
            WatchNow.storeSearchUrl("Google Play Movies"),
        )
    }

    @Test fun providerIdsMapToPackages() {
        assertEquals("com.netflix.ninja", WatchNow.resolvePackage(8, emptySet()))
        assertEquals("com.netflix.mediaclient", WatchNow.resolvePackage(8, setOf("com.netflix.mediaclient")))
        assertEquals("com.amazon.amazonvideo.livingroom", WatchNow.resolvePackage(119, emptySet()))
        assertEquals("com.disney.disneyplus", WatchNow.resolvePackage(337, emptySet()))
        assertEquals("com.wbd.stream", WatchNow.resolvePackage(1899, emptySet()))
        assertEquals("com.wbd.hbomax", WatchNow.resolvePackage(1899, setOf("com.wbd.hbomax")))
        assertEquals("com.wbd.stream", WatchNow.resolvePackage(384, emptySet()))
        assertEquals("com.globo.globotv", WatchNow.resolvePackage(307, emptySet()))
        assertEquals("com.apple.atve.androidtv.appletv", WatchNow.resolvePackage(350, emptySet()))
        assertEquals("com.cbs.ott", WatchNow.resolvePackage(531, emptySet()))
        assertEquals("com.crunchyroll.crunchyroid", WatchNow.resolvePackage(283, emptySet()))
        assertEquals("com.google.android.youtube.tv", WatchNow.resolvePackage(192, emptySet()))
        assertEquals("app.birdytv.android.youtube.tv", WatchNow.resolvePackage(235, setOf("app.birdytv.android.youtube.tv")))
        assertNull(WatchNow.resolvePackage(3, emptySet()))
        assertTrue(WatchNow.packagesFor(9999).isEmpty())
    }

    @Test fun actionRuleDirectly() {
        val p = WatchNow.Provider(8, "Netflix", pkg = "com.netflix.ninja", installed = false)
        // Not installed with a known package: Play Store page, regardless of any other installed store.
        assertEquals(WatchNow.ProviderAction.OpenStore("com.netflix.ninja", 8), WatchNow.actionFor(p))
        val i = p.copy(installed = true, deepLink = "nflx://title/1")
        assertEquals(WatchNow.ProviderAction.OpenApp("com.netflix.ninja", 8, "nflx://title/1"), WatchNow.actionFor(i))
        // No known package: Play Store search by the provider name (trimmed).
        assertEquals(
            WatchNow.ProviderAction.OpenStoreSearch("Looke", 3),
            WatchNow.actionFor(WatchNow.Provider(3, "  Looke  ", pkg = null, installed = false)),
        )
        assertEquals(
            WatchNow.ProviderAction.OpenStoreSearch("Claro tv+", 484),
            WatchNow.actionFor(WatchNow.Provider(484, "Claro tv+", pkg = null, installed = false)),
        )
        // A blank package is treated as unknown; installed=true without a package cannot open an app.
        assertEquals(
            WatchNow.ProviderAction.OpenStoreSearch("Telecine", 9999),
            WatchNow.actionFor(WatchNow.Provider(9999, "Telecine", pkg = "  ", installed = true)),
        )
        // Neither package nor usable name: nothing to open.
        assertEquals(WatchNow.ProviderAction.None, WatchNow.actionFor(WatchNow.Provider(4, "  ", pkg = null, installed = false)))
    }

    @Test fun offersParserEdgeCases() {
        assertNull(WatchNow.parseOffers("not json"))
        assertNull(WatchNow.parseOffers("""{"status_message":"Invalid API key","success":false}"""))
        assertEquals(WatchNow.Offers(null, emptyList()), WatchNow.parseOffers("""{"id":1,"results":{}}"""))
        assertEquals(WatchNow.Offers(null, emptyList()), WatchNow.parseOffers("""{"id":1,"results":{"US":{"link":"x"}}}"""))
        // append_to_response shape: the providers block sits under "watch/providers" and keeps the detail fields
        val appended = """
            {"id":550,"title":"Clube da Luta","watch/providers":{"results":{"BR":{
              "link":"https://www.themoviedb.org/movie/550/watch?locale=BR",
              "flatrate":[{"provider_id":8,"provider_name":"Netflix"},{"provider_name":"Sem id"},{"provider_id":99}]
            }}}}
        """.trimIndent()
        val o = WatchNow.parseOffers(appended)!!
        assertEquals(1, o.items.size)
        assertEquals("Netflix", o.items[0].name)
        assertNull(o.items[0].logoPath)
        assertEquals(Int.MAX_VALUE, o.items[0].priority)
        // detail reply without the providers block is not a providers reply
        assertNull(WatchNow.parseOffers("""{"id":550,"title":"Clube da Luta"}"""))
    }

    @Test fun parsesTitleListsAndSkipsPeople() {
        val json = """
            {"page":1,"results":[
              {"id":100,"media_type":"movie","title":"Duna","overview":"Deserto.","release_date":"2021-09-15","vote_average":7.8,"poster_path":"/duna.jpg","backdrop_path":"/duna-b.jpg","genre_ids":[878,12]},
              {"id":200,"media_type":"tv","name":"Round 6","overview":"Jogo.","first_air_date":"2021-09-17","vote_average":7.9,"poster_path":"/r6.jpg","genre_ids":[10759,9648]},
              {"id":300,"media_type":"person","name":"Alguém"},
              {"id":100,"media_type":"movie","title":"Duna (repetido)"},
              {"id":400,"media_type":"movie","release_date":"2020-01-01"},
              {"id":500,"media_type":"tv","name":"Sem nota","first_air_date":"2019","vote_average":0.0},
              {"id":600,"media_type":"movie","title":"\",\"title\":\"quebrado","overview":"linha\noutra \"aspas\"","release_date":"","vote_average":10.0}
            ]}
        """.trimIndent()
        val all = WatchNow.parseTitles(json, "all")
        assertEquals(listOf("Duna", "Round 6", "Sem nota", "\",\"title\":\"quebrado"), all.map { it.title })
        val duna = all[0]
        assertTrue(duna.isMovie)
        assertEquals("movie:100", duna.key)
        assertEquals("2021", duna.year)
        assertEquals(7.8, duna.rating!!, 0.0)
        assertEquals(listOf("Ficção científica", "Aventura"), duna.genres)
        assertEquals("https://image.tmdb.org/t/p/w342/duna.jpg", duna.poster())
        assertEquals("https://image.tmdb.org/t/p/w780/duna-b.jpg", duna.backdrop())
        assertEquals("https://image.tmdb.org/t/p/w185/duna.jpg", duna.poster(185))
        val show = all[1]
        assertFalse(show.isMovie)
        assertEquals("tv:200", show.key)
        assertEquals(listOf("Ação e aventura", "Mistério"), show.genres)
        assertNull(all[2].rating)
        assertEquals("2019", all[2].year) // a bare year still reads as the year
        assertNull(all[3].date)
        assertNull(all[3].year) // empty date: no year
        assertEquals(10.0, all[3].rating!!, 0.0)
        assertEquals("\",\"title\":\"quebrado", all[3].title)
        assertEquals("linha\noutra \"aspas\"", all[3].overview)
        // fixed type ignores/skips items that don't belong
        val moviesOnly = """{"results":[{"id":1,"title":"Só Filme","release_date":"2000-05-01"},{"id":2,"name":"Sem título de filme"}]}"""
        assertEquals(listOf("Só Filme"), WatchNow.parseTitles(moviesOnly, "movie").map { it.title })
        assertTrue(WatchNow.parseTitles("oops", "tv").isEmpty())
    }

    @Test fun detailMergesLogoAndProviders() {
        val base = WatchNow.Title(
            550, true, "Clube da Luta", overview = "antigo", date = "1999-10-15", rating = 8.0,
            posterPath = "/p.jpg", backdropPath = "/b.jpg", genreIds = listOf(18),
        )
        val json = """
            {
              "id": 550, "title": "Clube da Luta", "overview": "Um trabalhador insone.", "release_date": "1999-10-15",
              "vote_average": 8.4, "poster_path": "/p2.jpg", "backdrop_path": "/b.jpg",
              "genres": [{"id": 18, "name": "Drama"}, {"id": 53, "name": "Suspense"}],
              "images": {"logos": [
                {"file_path": "/logo-en.png", "iso_639_1": "en", "vote_average": 9.0, "vote_count": 50},
                {"file_path": "/logo-pt.svg", "iso_639_1": "pt", "vote_average": 9.9, "vote_count": 99},
                {"file_path": "/logo-pt.png", "iso_639_1": "pt", "vote_average": 5.0, "vote_count": 10}
              ]},
              "watch/providers": {"results": {"BR": {
                "link": "https://www.themoviedb.org/movie/550/watch?locale=BR",
                "flatrate": [{"logo_path": "/n.png", "provider_id": 8, "provider_name": "Netflix", "display_priority": 1}]
              }}}
            }
        """.trimIndent()
        val p = WatchNow.parseDetail(json, base)!!
        assertEquals("Clube da Luta", p.title.title)
        assertEquals("Um trabalhador insone.", p.title.overview)
        assertEquals(8.4, p.title.rating!!, 0.0)
        assertEquals("/p2.jpg", p.title.posterPath)
        assertEquals("/b.jpg", p.title.backdropPath)
        assertEquals(listOf(18, 53), p.title.genreIds)
        assertEquals(listOf("Drama", "Suspense"), p.title.genres)
        assertEquals("/logo-pt.png", p.title.logoPath)
        assertEquals("https://image.tmdb.org/t/p/w500/logo-pt.png", p.title.logo())
        val a = WatchNow.organize(p.offers!!, setOf("com.netflix.ninja"))
        assertEquals(listOf("Netflix"), a.groups.single().providers.map { it.name })
        assertTrue(a.hasInstalled)
        // wrong title / garbage is rejected
        assertNull(WatchNow.parseDetail("""{"id":551,"title":"Outro"}""", base))
        assertNull(WatchNow.parseDetail("{}", base))
        // reply without providers block: offers null, base fields kept
        val p2 = WatchNow.parseDetail("""{"id":550,"images":{"logos":[]}}""", base)!!
        assertNull(p2.offers)
        assertEquals("antigo", p2.title.overview)
        assertEquals(listOf(18), p2.title.genreIds)
        assertNull(p2.title.logoPath)
    }

    @Test fun logoChoicePrefersPngPortugueseThenEnglishThenAny() {
        fun logo(path: String, lang: String?, score: Double, votes: Int) =
            mapOf("file_path" to path, "iso_639_1" to lang, "vote_average" to score, "vote_count" to votes.toDouble())
        // no pt: English beats a higher-rated Japanese one; inside a language the best score wins
        assertEquals(
            "/en2.png",
            WatchNow.logoFrom(listOf(logo("/ja.png", "ja", 9.0, 10), logo("/en.png", "en", 5.0, 1), logo("/en2.png", "en", 7.0, 3))),
        )
        // no en: any language, best rated PNG, SVGs skipped
        assertEquals(
            "/de.png",
            WatchNow.logoFrom(listOf(logo("/sv.svg", "de", 9.0, 100), logo("/de.png", "de", 6.0, 1), logo("/fr.png", null, 6.0, 0))),
        )
        assertNull(WatchNow.logoFrom(listOf(logo("/only.svg", "pt", 9.0, 1))))
        assertNull(WatchNow.logoFrom(emptyList()))
        assertNull(WatchNow.logoFrom(null))
    }

    @Test fun savedRowsRoundTrip() {
        val rows = listOf(
            WatchNow.Row("trending", "Em alta", listOf(
                WatchNow.Title(1, true, "Duna", "Deserto \"árido\"\nlinha 2", "2021-09-15", 7.8, "/p.jpg", "/b.jpg", null, listOf(878, 12)),
                WatchNow.Title(2, false, "Round 6", "", "2021-09-17", null, null, null, "/logo.png", emptyList()),
            )),
            WatchNow.Row("movie", "Filmes populares", listOf(
                WatchNow.Title(3, true, "Sem Complicação", "ok", "2011-01-01", 6.0, "/x.jpg", null, null, listOf(35)),
            )),
        )
        val savedAt = 1_766_000_000_000L
        val text = WatchNow.writeRows(rows, savedAt)
        val back = WatchNow.readRows(text)!!
        assertEquals(savedAt, back.savedAt)
        assertEquals(rows, back.rows)
        assertNull(WatchNow.readRows("nope"))
        assertNull(WatchNow.readRows("""{"rows":[]}"""))
    }

    @Test fun attributionAndImageHelper() {
        assertEquals("Dados via JustWatch · TMDB", WatchNow.ATTRIBUTION)
        assertTrue(WatchNow.TMDB_NOTICE.contains("TMDB"))
        assertEquals("https://image.tmdb.org/t/p/w342/abc.jpg", WatchNow.image("/abc.jpg", "w342"))
        assertEquals("https://image.tmdb.org/t/p/w92/abc.jpg", WatchNow.image("abc.jpg", "w92"))
        assertNull(WatchNow.image(null, "w92"))
        assertNull(WatchNow.image("  ", "w92"))
        assertEquals("https://example.com/x.png", WatchNow.image("https://example.com/x.png", "w92"))
    }

    @Test fun providerPackageTableAndNameFallback() {
        assertEquals("com.netflix.ninja", WatchNow.providerPackage(8, "Netflix"))
        assertEquals("com.amazon.amazonvideo.livingroom", WatchNow.providerPackage(9, "Prime Video"))
        assertEquals("com.amazon.amazonvideo.livingroom", WatchNow.providerPackage(119, "Prime Video com anúncios"))
        assertEquals("com.disney.disneyplus", WatchNow.providerPackage(337, "Disney Plus"))
        assertEquals("com.wbd.stream", WatchNow.providerPackage(1899, "Max"))
        assertEquals("com.wbd.stream", WatchNow.providerPackage(384, "Max"))
        assertEquals("com.apple.atve.androidtv.appletv", WatchNow.providerPackage(2, "Apple TV"))
        assertEquals("com.apple.atve.androidtv.appletv", WatchNow.providerPackage(350, "Apple TV+"))
        assertEquals("com.cbs.ott", WatchNow.providerPackage(531, "Paramount Plus"))
        assertEquals("com.globo.globotv", WatchNow.providerPackage(307, "Globoplay"))
        assertEquals("com.crunchyroll.crunchyroid", WatchNow.providerPackage(283, "Crunchyroll"))
        assertEquals("com.google.android.youtube.tv", WatchNow.providerPackage(192, "YouTube"))
        assertEquals("com.google.android.youtube.tv", WatchNow.providerPackage(235, "YouTube"))
        // unknown ids fall back to the normalized name
        assertEquals("com.netflix.ninja", WatchNow.providerPackage(9999, "Netflix Standard with Ads"))
        assertEquals("com.wbd.stream", WatchNow.providerPackage(9999, "Max"))
        assertEquals("com.wbd.stream", WatchNow.providerPackage(9999, "HBO Max"))
        assertEquals("com.cbs.ott", WatchNow.providerPackage(9999, "Paramount+"))
        assertEquals("com.globo.globotv", WatchNow.providerPackage(9999, "Globo Play"))
        assertEquals("com.amazon.amazonvideo.livingroom", WatchNow.providerPackage(9999, "Amazon Video"))
        assertNull(WatchNow.providerPackage(3, "Google Play Movies"))
        assertNull(WatchNow.providerPackage(3, ""))
        // Looke is now mapped (its app exists on Google Play BR).
        assertEquals("br.com.encripta.looke", WatchNow.providerPackage(3, "Looke"))
    }

    @Test fun newBrazilianStoresMapToPackagesByIdOrName() {
        // Claro tv+ (TMDB id 484): table entry plus name fallbacks for unknown ids.
        assertEquals("br.com.claro.now.smarttvclient", WatchNow.providerPackage(484, "Claro tv+"))
        assertEquals("br.com.claro.now.smarttvclient", WatchNow.providerPackage(484, "qualquer nome"))
        assertEquals("br.com.claro.now.smarttvclient", WatchNow.providerPackage(9999, "Claro tv+"))
        assertEquals("br.com.claro.now.smarttvclient", WatchNow.providerPackage(9999, "Claro NOW"))
        assertEquals(listOf("br.com.claro.now.smarttvclient"), WatchNow.packagesFor(484, "Claro tv+"))
        assertEquals("br.com.claro.now.smarttvclient", WatchNow.resolvePackage(484, emptySet(), "Claro tv+"))
        // Other Claro apps are not Claro tv+.
        assertNull(WatchNow.providerPackage(9999, "Claro Música"))
        assertNull(WatchNow.providerPackage(9999, "Claro Video"))

        // Additional BR stores, matched by normalized name for any TMDB id (the ids were not available to verify).
        assertEquals("com.mercadolibre.android.mplay_tv", WatchNow.providerPackage(9999, "Mercado Play"))
        assertEquals("br.com.encripta.looke", WatchNow.providerPackage(9999, "Looke"))
        assertEquals("tv.pluto.android", WatchNow.providerPackage(9999, "Pluto TV"))
        assertEquals("tv.pluto.android", WatchNow.providerPackage(9999, "PlutoTV"))
        assertEquals("com.plexapp.android", WatchNow.providerPackage(9999, "Plex"))
        assertEquals("com.plexapp.android", WatchNow.providerPackage(9999, "Plex: Streaming de filmes e TV"))
        assertEquals("com.belasartesalacarte", WatchNow.providerPackage(9999, "Belas Artes à La Carte"))
        assertEquals("com.imovision", WatchNow.providerPackage(9999, "Reserva Imovision"))

        // Resold Amazon channels never take the parent store's package.
        assertNull(WatchNow.providerPackage(9999, "Looke Amazon Channel"))
        assertNull(WatchNow.providerPackage(9999, "Plex Amazon Channel"))
        assertNull(WatchNow.providerPackage(9999, "Belas Artes à La Carte Amazon Channel"))
        // "plex" only as its own word.
        assertNull(WatchNow.providerPackage(9999, "Cineplex"))
        // No uninstallable/third-party package is mapped for Telecine: it opens a Play Store search by name.
        assertNull(WatchNow.providerPackage(9999, "Telecine"))
        assertTrue(WatchNow.packagesFor(9999, "Telecine").isEmpty())
        assertNull(WatchNow.resolvePackage(9999, emptySet(), "Telecine"))
    }

    @Test fun playStoreSearchUrisEncodeNames() {
        // Spaces as %20, + and & and % escaped, accents in UTF-8, trimmed.
        assertEquals("market://search?q=Claro%20tv%2B&c=apps", WatchNow.storeSearchUri("Claro tv+"))
        assertEquals("https://play.google.com/store/search?q=Claro%20tv%2B&c=apps", WatchNow.storeSearchUrl("Claro tv+"))
        assertEquals("market://search?q=Mercado%20Play&c=apps", WatchNow.storeSearchUri("  Mercado Play  "))
        assertEquals("market://search?q=Belas%20Artes%20%C3%A0%20La%20Carte&c=apps", WatchNow.storeSearchUri("Belas Artes à La Carte"))
        assertEquals("market://search?q=A%26B&c=apps", WatchNow.storeSearchUri("A&B"))
        assertEquals("market://search?q=100%25%20Cinema&c=apps", WatchNow.storeSearchUri("100% Cinema"))
        assertEquals("https://play.google.com/store/search?q=Reserva%20Imovision&c=apps", WatchNow.storeSearchUrl("Reserva Imovision"))
        // Unreserved characters pass through untouched.
        assertEquals("Market-1_2.3~x", WatchNow.encodeQuery(" Market-1_2.3~x "))
        // storeUri/storeUrl for apps are unchanged.
        assertEquals("market://details?id=tv.pluto.android", WatchNow.storeUri("tv.pluto.android"))
        assertEquals("https://play.google.com/store/apps/details?id=com.plexapp.android", WatchNow.storeUrl("com.plexapp.android"))
    }

    @Test fun canonicalDisplayNames() {
        assertEquals("Disney+", WatchNow.displayName(337, "Disney Plus"))
        assertEquals("Prime Video", WatchNow.displayName(119, "Prime Video com anúncios"))
        assertEquals("Max", WatchNow.displayName(1899, "Max"))
        assertEquals("Apple TV", WatchNow.displayName(350, "Apple TV Plus"))
        assertEquals("Paramount+", WatchNow.displayName(531, "Paramount Plus"))
        assertEquals("YouTube", WatchNow.displayName(192, "YouTube"))
        assertEquals("Globoplay", WatchNow.displayName(307, "Globoplay"))
        assertEquals("Looke", WatchNow.displayName(9999, "  Looke  "))
        assertEquals("Loja #9999", WatchNow.displayName(9999, "   "))
    }

    @Test fun sameStorePlansCollapseIntoOneProvider() {
        val json = """
            {"id":1,"results":{"BR":{
              "flatrate":[
                {"provider_id":8,"provider_name":"Netflix","logo_path":"/n.png","display_priority":0},
                {"provider_id":1796,"provider_name":"Netflix Standard with Ads","logo_path":"/nads.png","display_priority":42},
                {"provider_id":9,"provider_name":"Prime Video","logo_path":"/p.png","display_priority":2},
                {"provider_id":2100,"provider_name":"Amazon Prime Video with Ads","logo_path":"/pads.png","display_priority":205},
                {"provider_id":1899,"provider_name":"HBO Max","logo_path":"/h.png","display_priority":10},
                {"provider_id":384,"provider_name":"Max","logo_path":"/m.png","display_priority":11}
              ],
              "rent":[
                {"provider_id":2,"provider_name":"Apple TV Store","display_priority":11},
                {"provider_id":350,"provider_name":"Apple TV+","display_priority":3}
              ]
            }}}
        """.trimIndent()
        val a = WatchNow.organize(WatchNow.parseOffers(json)!!, setOf("com.netflix.ninja", "com.amazon.amazonvideo.livingroom"))
        assertEquals(WatchNow.ProviderType.FLATRATE, a.groups.first().type)
        assertEquals(listOf("Netflix", "Prime Video", "Max"), a.groups.first().providers.map { it.name })
        assertEquals(listOf(8, 9), a.installed.map { it.id })
        // the ads/plan variant does not survive as a second Netflix / Prime Video icon
        assertTrue(a.providers.none { "Ads" in it.name || "anúncios" in it.name || "Standard" in it.name })
        assertEquals(listOf(8, 9, 1899), a.groups.first().providers.map { it.id })
        // Apple TV Store (2) and Apple TV+ (350) are the same app: a single entry
        assertEquals(
            listOf("Apple TV"),
            a.groups.first { it.type == WatchNow.ProviderType.RENT }.providers.map { it.name },
        )
        // 4 distinct stores: Netflix (8), Prime Video (9), Max (1899), Apple TV (2)
        assertEquals(4, a.providers.size)
        // unknown ids collapse by normalized name too
        assertEquals(8, WatchNow.canonicalStore(9999, "Netflix Standard with Ads"))
        assertEquals(9, WatchNow.canonicalStore(9999, "Amazon Prime Video with Ads"))
        assertEquals("Netflix", WatchNow.displayName(1796, "Netflix Standard with Ads"))
        assertEquals("Prime Video", WatchNow.displayName(2100, "Amazon Prime Video with Ads"))
        assertEquals("com.netflix.ninja", WatchNow.resolvePackage(1796, emptySet(), "Netflix Standard with Ads"))
        // resold Amazon Channel stores stay separate from the main store
        assertEquals(1825, WatchNow.canonicalStore(1825, "HBO Max Amazon Channel"))
        assertEquals(9998, WatchNow.canonicalStore(9998, "Looke Amazon Channel"))
    }

    @Test fun amazonChannelIsHiddenWhenParentStoreIsOfferedAndNeverLooksInstalled() {
        val json = """
            {"id":969681,"results":{"BR":{
              "flatrate":[
                {"provider_id":1899,"provider_name":"HBO Max","logo_path":"/h.png","display_priority":10},
                {"provider_id":484,"provider_name":"Claro tv+","logo_path":"/c.png","display_priority":20},
                {"provider_id":1825,"provider_name":"HBO Max Amazon Channel","logo_path":"/hc.png","display_priority":41}
              ],
              "buy":[
                {"provider_id":2,"provider_name":"Apple TV","display_priority":11},
                {"provider_id":10,"provider_name":"Amazon Video","display_priority":12}
              ]
            }}}
        """.trimIndent()
        val installed = setOf("com.amazon.amazonvideo.livingroom")
        val a = WatchNow.organize(WatchNow.parseOffers(json)!!, installed)
        val flat = a.groups.first { it.type == WatchNow.ProviderType.FLATRATE }
        // Max is offered directly: the resold "HBO Max Amazon Channel" does not show up beside it
        assertEquals(listOf(1899, 484), flat.providers.map { it.id })
        assertEquals(listOf("Max", "Claro tv+"), flat.providers.map { it.name })
        assertTrue(a.providers.none { "Channel" in it.name || "Amazon" in it.name })
        // Amazon Video (10) is Prime Video (9), so the buy row reads in pt-BR, no duplicate, installed first
        val buy = a.groups.first { it.type == WatchNow.ProviderType.BUY }
        assertEquals(listOf("Prime Video", "Apple TV"), buy.providers.map { it.name })
        assertEquals(listOf(9, 2), buy.providers.map { it.id })

        // Alone (no Max offer for the title), the channel stays as a separate informative store, in pt-BR,
        // and it never becomes "Você tem" just because Prime Video happens to be installed.
        val alone = WatchNow.organize(
            WatchNow.parseOffers("""
                {"id":1,"results":{"BR":{"flatrate":[
                  {"provider_id":1825,"provider_name":"HBO Max Amazon Channel","display_priority":41}
                ]}}}
            """.trimIndent())!!,
            installed,
        )
        val ch = alone.providers.single()
        assertEquals("Max (canal Amazon)", ch.name)
        assertNull(ch.pkg)
        assertFalse(ch.installed)
        assertTrue(WatchNow.packagesFor(1825, "HBO Max Amazon Channel").isEmpty())
        assertNull(WatchNow.providerPackage(1825, "HBO Max Amazon Channel"))
        assertEquals("Looke (canal Amazon)", WatchNow.displayName(9998, "Looke Amazon Channel"))
        // With no package of its own, the channel is still actionable: Play Store search by its display name.
        assertEquals(WatchNow.ProviderAction.OpenStoreSearch("Max (canal Amazon)", 1825), alone.action(ch))
    }

    @Test fun nonLatinLocalizedTitleFallsBackToLatinOriginal() {
        assertEquals("King", WatchNow.preferLatinTitle("किंग", "King"))
        assertEquals("Harry Potter", WatchNow.preferLatinTitle("Harry Potter", "Harry Potter"))
        assertEquals("서울의 봄", WatchNow.preferLatinTitle("서울의 봄", "서울의 봄"))
        assertEquals("Título", WatchNow.preferLatinTitle("Título", "Original"))
        assertEquals("1917", WatchNow.preferLatinTitle("1917", "1917"))
        assertNull(WatchNow.preferLatinTitle("  ", null))

        val list = WatchNow.parseTitles(
            """{"results":[{"id":1145110,"media_type":"movie","title":"किंग","original_title":"King","release_date":"2026-01-01"}]}""",
            "all",
        )
        assertEquals("King", list.single().title)

        val base = WatchNow.Title(1145110, true, "किंग")
        val d = WatchNow.parseDetail("""{"id":1145110,"title":"किंग","original_title":"King"}""", base)!!
        assertEquals("King", d.title.title)
    }

    @Test fun partitionProvidersDedupesInstallsFirstAndOrdersByCategory() {
        fun p(id: Int, type: WatchNow.ProviderType, installed: Boolean = false, pkg: String? = null) =
            WatchNow.Provider(id, "P$id", types = setOf(type), installed = installed, pkg = pkg)
        val raw = listOf(
            p(8, WatchNow.ProviderType.RENT),
            p(337, WatchNow.ProviderType.FLATRATE, installed = true, pkg = "com.disney.disneyplus"),
            p(8, WatchNow.ProviderType.FLATRATE),
            p(2, WatchNow.ProviderType.BUY, installed = true, pkg = "com.apple.atve.androidtv.appletv"),
            p(2, WatchNow.ProviderType.RENT),
            p(307, WatchNow.ProviderType.FREE),
            p(531, WatchNow.ProviderType.ADS),
        )
        val (installed, notInstalled) = WatchNow.partitionProviders(raw)
        assertEquals(listOf(337, 2), installed.map { it.id })
        assertEquals(listOf(8, 307, 531), notInstalled.map { it.id })
        // merged duplicate: union of types, installed wins, best category first
        val netflix = notInstalled.first { it.id == 8 }
        assertEquals(setOf(WatchNow.ProviderType.FLATRATE, WatchNow.ProviderType.RENT), netflix.types)
        assertEquals("flatrate", netflix.category)
        assertEquals(setOf(WatchNow.ProviderType.RENT, WatchNow.ProviderType.BUY), installed[1].types)
        // category order inside notInstalled: flatrate (8) > free (307) > ads (531)
        assertEquals("free", notInstalled[1].category)
        assertEquals("ads", notInstalled[2].category)
        // providerPackage/resolvePackage treats YouTube specially: installed BirdyTV wins over stock
        val ytInstalled = WatchNow.resolvePackage(192, setOf("app.birdytv.android.youtube.tv", "com.google.android.youtube.tv"))
        assertEquals("app.birdytv.android.youtube.tv", ytInstalled)
        assertEquals("com.google.android.youtube.tv", WatchNow.resolvePackage(192, setOf("com.google.android.youtube.tv")))
    }

    @Test fun providersDiskCacheRoundTrip() {
        val offers = WatchNow.Offers("https://www.themoviedb.org/movie/550/watch?locale=BR", listOf(
            WatchNow.Offer(8, "Netflix", "/n.png", WatchNow.ProviderType.FLATRATE, 1),
            WatchNow.Offer(307, "Globoplay", null, WatchNow.ProviderType.FREE, 4),
        ))
        val entries = linkedMapOf(
            "movie:550" to WatchNow.SavedOffers(1_766_000_000_000L, offers),
            "tv:200" to WatchNow.SavedOffers(1_765_999_000_000L, WatchNow.Offers(null, emptyList())),
        )
        val text = WatchNow.writeOffers(entries, 1_766_000_111_000L)
        val back = WatchNow.readOffers(text)!!
        assertEquals(entries, back)
        assertNull(WatchNow.readOffers("nope"))
        assertNull(WatchNow.readOffers("{}"))
    }

    @Test fun percentAndGenreNamesPreferTmdbNames() {
        val t = WatchNow.Title(1, true, "X", rating = 7.9, genreIds = listOf(878, 12))
        assertEquals(79, t.percent)
        assertEquals(listOf("Ficção científica", "Aventura"), t.genres) // map fallback when no TMDB names
        val named = t.copy(
            rating = 7.3, certification = "12",
            genreNames = listOf("Sci-Fi & Fantasy", "Action & Adventure"),
        )
        assertEquals(73, named.percent)
        assertEquals(listOf("Sci-Fi & Fantasy", "Action & Adventure"), named.genres)
        assertEquals(80, t.copy(rating = 7.96).percent)
        assertEquals(100, t.copy(rating = 10.0).percent)
        assertEquals(0, t.copy(rating = 0.0).percent)
        assertNull(t.copy(rating = null).percent)
        assertEquals("12", named.certification)
    }

    @Test fun detailFillsCertificationAndGenreNames() {
        val base = WatchNow.Title(671, true, "Harry Potter", date = "2001-11-16", rating = 7.9)
        val movie = """
            {"id":671,"title":"Harry Potter","genres":[{"id":12,"name":"Aventura"},{"id":14,"name":"Fantasia"}],
             "release_dates":{"results":[
               {"iso_3166_1":"US","release_dates":[{"certification":"PG","type":3}]},
               {"iso_3166_1":"BR","release_dates":[
                 {"certification":"10","type":4},{"certification":"  ","type":3},{"certification":"L","type":3}
               ]}
             ]}}
        """.trimIndent()
        val p = WatchNow.parseDetail(movie, base)!!
        assertEquals("L", p.title.certification) // BR, cinema (3) beats digital (4), blank skipped, TMDB order on ties
        assertEquals(listOf("Aventura", "Fantasia"), p.title.genreNames)
        assertEquals(listOf("Aventura", "Fantasia"), p.title.genres) // TMDB names, not the id map
        assertEquals(79, p.title.percent)

        // Show: content_ratings (BR first), genre names kept exactly as TMDB returns them (even in English).
        val showBase = WatchNow.Title(240, false, "Percy Jackson", rating = 7.3)
        val show = """
            {"id":240,"name":"Percy Jackson",
             "genres":[{"id":10759,"name":"Action & Adventure"},{"id":10765,"name":"Sci-Fi & Fantasy"}],
             "content_ratings":{"results":[
               {"iso_3166_1":"US","rating":"TV-PG"},
               {"iso_3166_1":"BR","rating":" "},
               {"iso_3166_1":"BR","rating":"12"}
             ]}}
        """.trimIndent()
        val s = WatchNow.parseDetail(show, showBase)!!
        assertEquals("12", s.title.certification)
        assertEquals(listOf("Action & Adventure", "Sci-Fi & Fantasy"), s.title.genres)
        assertEquals(73, s.title.percent)

        // Reply without ratings/genres keeps whatever the base title already had.
        val kept = WatchNow.parseDetail(
            """{"id":240,"name":"Percy Jackson"}""",
            showBase.copy(certification = "14", genreNames = listOf("Drama")),
        )!!
        assertEquals("14", kept.title.certification)
        assertEquals(listOf("Drama"), kept.title.genreNames)
    }

    @Test fun certificationRulesForMoviesAndShows() {
        @Suppress("UNCHECKED_CAST")
        fun root(json: String): Map<String, Any?> = MiniJson.parse(json) as Map<String, Any?>
        fun movie(json: String) = WatchNow.certificationFrom(root(json), isMovie = true)
        fun show(json: String) = WatchNow.certificationFrom(root(json), isMovie = false)

        // Release type priority: 3 > 2 > 1 > 4 > 5 > 6 > others; first in TMDB order on ties.
        assertEquals("12", movie("""{"release_dates":{"results":[{"iso_3166_1":"BR","release_dates":[
            {"certification":"10","type":6},{"certification":"L","type":8},{"certification":"12","type":3},
            {"certification":"14","type":2}
        ]}]}}"""))
        assertEquals("10", movie("""{"release_dates":{"results":[{"iso_3166_1":"BR","release_dates":[
            {"certification":"12","type":4},{"certification":"10","type":2},{"certification":"14","type":1}
        ]}]}}"""))
        assertEquals("10", movie("""{"release_dates":{"results":[{"iso_3166_1":"BR","release_dates":[
            {"certification":"","type":3},{"certification":"A","type":5},{"certification":"B","type":4},
            {"certification":"10","type":1}
        ]}]}}"""))
        // Ties keep TMDB order (L before 10, both cinema).
        assertEquals("L", movie("""{"release_dates":{"results":[{"iso_3166_1":"BR","release_dates":[
            {"certification":"L","type":3},{"certification":"10","type":3}
        ]}]}}"""))
        // BR without usable certification falls back to US; blank certifications never picked.
        assertEquals("PG-13", movie("""{"release_dates":{"results":[
            {"iso_3166_1":"BR","release_dates":[{"certification":"","type":3},{"certification":null,"type":4}]},
            {"iso_3166_1":"US","release_dates":[{"certification":"R","type":4},{"certification":"PG-13","type":3}]}
        ]}}"""))
        assertNull(movie("""{"release_dates":{"results":[{"iso_3166_1":"US","release_dates":[{"certification":"  ","type":3}]}]}}"""))
        assertNull(movie("""{}"""))

        // Shows: content_ratings, first non-blank BR, else US, else null.
        assertEquals("16", show("""{"content_ratings":{"results":[
            {"iso_3166_1":"US","rating":"TV-MA"},{"iso_3166_1":"BR","rating":"16"}
        ]}}"""))
        assertEquals("TV-14", show("""{"content_ratings":{"results":[
            {"iso_3166_1":"BR","rating":""},{"iso_3166_1":"US","rating":"TV-14"}
        ]}}"""))
        assertNull(show("""{"content_ratings":{"results":[{"iso_3166_1":"DE","rating":"16"}]}}"""))
        assertNull(show("""{}"""))
    }

    @Test fun nonLatinDetailFallsBackToEnglishReply() {
        // Real case: movie 1145110 in pt-BR has title and original_title in Devanagari; en-US has "King".
        val base = WatchNow.Title(1145110, true, "किंग")
        val ptBr = """
            {"id":1145110,"title":"किंग","original_title":"किंग","overview":"",
             "watch/providers":{"results":{"BR":{"link":"https://www.themoviedb.org/movie/1145110/watch?locale=BR",
               "flatrate":[{"provider_id":8,"provider_name":"Netflix","logo_path":"/n.png","display_priority":1}]}}}}
        """.trimIndent()
        val enUs = """{"id":1145110,"title":"King","original_title":"किंग","overview":"A king."}"""

        // Without the en-US reply the pt-BR title stays as TMDB sent it.
        val pt = WatchNow.parseDetail(ptBr, base)!!
        assertEquals("किंग", pt.title.title)
        // With the en-US reply the Latin title wins, while offers still come from the pt-BR reply (region BR).
        val fixed = WatchNow.parseDetail(ptBr, base, english = enUs)!!
        assertEquals("King", fixed.title.title)
        val fixedOffers = fixed.offers!!
        assertEquals("https://www.themoviedb.org/movie/1145110/watch?locale=BR", fixedOffers.link)
        assertEquals(listOf(8), fixedOffers.items.map { it.providerId })
        // An en-US reply without a usable Latin title leaves the pt-BR title untouched.
        val still = WatchNow.parseDetail(ptBr, base, english = """{"id":1145110,"title":"किंग"}""")!!
        assertEquals("किंग", still.title.title)
        // pt-BR titles that already have Latin letters ignore the en-US reply entirely.
        val latinBase = WatchNow.Title(550, true, "Clube da Luta")
        val latin = WatchNow.parseDetail(
            """{"id":550,"title":"Clube da Luta","original_title":"Fight Club"}""", latinBase,
            english = """{"id":550,"title":"Fight Club"}""",
        )!!
        assertEquals("Clube da Luta", latin.title.title)
        // Shows use name/original_name the same way.
        val showBase = WatchNow.Title(999, false, "서울의 봄")
        val show = WatchNow.parseDetail(
            """{"id":999,"name":"서울의 봄","original_name":"서울의 봄"}""", showBase,
            english = """{"id":999,"name":"Spring in Seoul","original_name":"서울의 봄"}""",
        )!!
        assertEquals("Spring in Seoul", show.title.title)

        // latinTitleFrom reads a standalone en-US detail reply.
        assertEquals("King", WatchNow.latinTitleFrom(enUs, isMovie = true))
        assertEquals("King", WatchNow.latinTitleFrom("""{"id":1,"title":"किंग","original_title":"King"}""", isMovie = true))
        assertEquals("King", WatchNow.latinTitleFrom("""{"id":2,"name":"King","original_name":"किंग"}""", isMovie = false))
        assertNull(WatchNow.latinTitleFrom("""{"id":1,"title":"किंग","original_title":"किंग"}""", isMovie = true))
        assertNull(WatchNow.latinTitleFrom("not json", isMovie = true))
        assertNull(WatchNow.latinTitleFrom("{}", isMovie = true))
    }

    @Test fun listRowsAskEnglishOnlyForNonLatinTitles() {
        val list = """
            {"results":[
              {"id":1,"media_type":"movie","title":"Duna","original_title":"Dune"},
              {"id":1145110,"media_type":"movie","title":"किंग","original_title":"किंग"},
              {"id":2,"media_type":"tv","name":"Round 6","original_name":"오징어 게임"},
              {"id":3,"media_type":"tv","name":"서울의 봄","original_name":"서울의 봄"},
              {"id":4,"media_type":"movie","title":"1917","original_title":"1917"}
            ]}
        """.trimIndent()
        val calls = ArrayList<String>()
        val titles = WatchNow.parseTitles(list, "all") { isMovie, id ->
            calls += (if (isMovie) "movie" else "tv") + ":" + id
            when (id) {
                1145110 -> """{"id":1145110,"title":"King","original_title":"किंग"}"""
                3 -> """{"id":3,"name":"Spring in Seoul","original_name":"서울의 봄"}"""
                else -> null
            }
        }
        assertEquals(listOf(1, 1145110, 2, 3, 4), titles.map { it.id })
        assertEquals(listOf("Duna", "King", "Round 6", "Spring in Seoul", "1917"), titles.map { it.title })
        // Only the two items with no Latin letters were looked up; Latin ("Duna", "Round 6") and digits only
        // ("1917") never trigger the extra en-US call.
        assertEquals(listOf("movie:1145110", "tv:3"), calls)

        // No resolver (e.g. reading the disk cache) keeps the pt-BR titles exactly as they are.
        assertEquals(
            listOf("Duna", "किंग", "Round 6", "서울의 봄", "1917"),
            WatchNow.parseTitles(list, "all").map { it.title },
        )
        // An en-US reply that still has no Latin title (or a resolver that throws) keeps the original title.
        val noAnswer = WatchNow.parseTitles(list, "all") { _, id ->
            if (id == 1145110) """{"id":1145110,"title":"किंग"}""" else error("no network")
        }
        assertEquals("किंग", noAnswer.first { it.id == 1145110 }.title)
        assertEquals("서울의 봄", noAnswer.first { it.id == 3 }.title)
    }

    @Test fun cacheVersionInvalidatesOldRowsWithoutVersion() {
        val rowJson = """{"key":"trending","label":"Em alta","titles":[{"id":1145110,"media_type":"movie","title":"किंग","release_date":"2026-01-01"}]}"""
        val savedAt = 1_766_000_000_000L
        // Cache written by the old build (no "v", with "किंग" saved): discarded so the catalogue is fetched again.
        assertNull(WatchNow.readRows("""{"savedAt":$savedAt,"rows":[$rowJson]}"""))
        // Any other version is discarded too; the current version is accepted.
        assertNull(WatchNow.readRows("""{"v":${WatchNow.CACHE_VERSION - 1},"savedAt":$savedAt,"rows":[$rowJson]}"""))
        assertNull(WatchNow.readRows("""{"v":${WatchNow.CACHE_VERSION + 1},"savedAt":$savedAt,"rows":[$rowJson]}"""))
        val current = WatchNow.readRows("""{"v":${WatchNow.CACHE_VERSION},"savedAt":$savedAt,"rows":[$rowJson]}""")
        assertNotNull(current)
        assertEquals(savedAt, current!!.savedAt)
        // readRows itself never hits the network: an already-versioned cache is read exactly as saved.
        assertEquals(listOf("किंग"), current.rows.single().titles.map { it.title })

        // Cache written now: stamped with the current version and round-trips with the Latin title.
        val rows = listOf(WatchNow.Row("trending", "Em alta", listOf(WatchNow.Title(1145110, true, "King", date = "2026-01-01"))))
        val text = WatchNow.writeRows(rows, savedAt)
        assertTrue(text.startsWith("{\"v\":${WatchNow.CACHE_VERSION},\"savedAt\":"))
        val back = WatchNow.readRows(text)!!
        assertEquals(savedAt, back.savedAt)
        assertEquals(rows, back.rows)
    }

    @Test fun onlyNonLatinLettersPredicate() {
        assertTrue(WatchNow.hasOnlyNonLatinLetters("किंग"))
        assertTrue(WatchNow.hasOnlyNonLatinLetters("서울의 봄"))
        assertTrue(WatchNow.hasOnlyNonLatinLetters("千と千尋の神隠し"))
        assertFalse(WatchNow.hasOnlyNonLatinLetters("King"))
        assertFalse(WatchNow.hasOnlyNonLatinLetters("Round 6"))
        assertFalse(WatchNow.hasOnlyNonLatinLetters("Título"))
        assertFalse(WatchNow.hasOnlyNonLatinLetters("King किंग")) // any Latin letter is enough
        assertFalse(WatchNow.hasOnlyNonLatinLetters("1917")) // digits/punctuation only: nothing to translate
        assertFalse(WatchNow.hasOnlyNonLatinLetters(""))
    }
}
