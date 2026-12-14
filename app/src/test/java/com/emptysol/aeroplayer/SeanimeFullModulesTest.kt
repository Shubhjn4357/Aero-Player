package com.emptysol.aeroplayer

import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.manga.AeroMangaSourceMode
import com.emptysol.aeroplayer.manga.LocalCbzReaderEngine
import com.emptysol.aeroplayer.manga.SeanimeMangaParsers
import com.emptysol.aeroplayer.resolver.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeanimeFullModulesTest {

    private val seanimeConfig = SelfHostedServerConfig(
        id = "sea_test",
        displayName = "Aero Anime Server",
        serverType = SelfHostedServerType.SEANIME,
        baseUrl = "http://192.168.1.90:43211",
        accessToken = "sea_tok_123"
    )

    @Test
    fun parseMangaCollectionChaptersAndPages_extractsCompleteHierarchy() {
        val colJson = """
            {
              "data": {
                "lists": [
                  {
                    "status": "CURRENT",
                    "entries": [
                      {
                        "mediaId": 105778,
                        "listData": { "status": "CURRENT", "progress": 148 },
                        "media": {
                          "id": 105778,
                          "title": { "english": "Chainsaw Man" },
                          "coverImage": { "large": "https://cdn.example.com/csm.jpg" },
                          "chapters": 180,
                          "description": "<p>Devil hunter action.</p>"
                        }
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        val entries = SeanimeMangaParsers.parseMangaCollectionJson(seanimeConfig, colJson)
        assertEquals(1, entries.size)
        assertEquals(105778, entries[0].mediaId)
        assertEquals("Chainsaw Man", entries[0].title)
        assertEquals(148, entries[0].progressChapter)
        assertEquals(AeroMangaSourceMode.SERVER_MANGA, entries[0].sourceMode)

        val chJson = """
            {
              "data": {
                "chapters": [
                  { "id": "ch_150", "chapter": "150", "title": "Dream", "provider": "mangadex" },
                  { "id": "ch_149", "chapter": "149", "title": "Awakening", "provider": "mangadex" }
                ]
              }
            }
        """.trimIndent()
        val chapters = SeanimeMangaParsers.parseMangaChaptersJson(chJson)
        assertEquals(2, chapters.size)
        assertEquals("149", chapters[0].numberLabel)
        assertEquals("150", chapters[1].numberLabel)

        val pagesJson = """
            {
              "data": {
                "pages": [
                  { "index": 1, "url": "/api/v1/manga/img/2.webp" },
                  { "index": 0, "url": "/api/v1/manga/img/1.webp", "headers": { "Referer": "https://cdn.example.com" } }
                ]
              }
            }
        """.trimIndent()
        val pages = SeanimeMangaParsers.parseMangaPagesJson(
            rawJson = pagesJson,
            baseUrl = seanimeConfig.baseUrl,
            headers = mapOf("Authorization" to "Bearer sea_tok_123")
        )
        assertEquals(2, pages.size)
        assertEquals(0, pages[0].index)
        assertEquals("http://192.168.1.90:43211/api/v1/manga/img/1.webp", pages[0].imageUrl)
        assertEquals("https://cdn.example.com", pages[0].httpHeaders["Referer"])
    }

    @Test
    fun localCbzReaderEngine_sortsPagesNaturallyAndRejectsUnsafePaths() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            listOf(
                "page10.jpg" to "ten",
                "page2.jpg" to "two",
                "page1.png" to "one",
                "../secret.jpg" to "bad",
                "__MACOSX/._page1.png" to "junk",
                "notes.txt" to "ignore"
            ).forEach { (name, payload) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(payload.toByteArray())
                zos.closeEntry()
            }
        }
        val bytes = baos.toByteArray()
        val listed = LocalCbzReaderEngine.listImageEntries(ByteArrayInputStream(bytes))
        assertEquals(listOf("page1.png", "page2.jpg", "page10.jpg"), listed)

        val extracted = LocalCbzReaderEngine.readZipEntryBytes(ByteArrayInputStream(bytes), "page2.jpg")
        assertEquals("two", extracted?.toString(Charsets.UTF_8))
        assertNull(LocalCbzReaderEngine.readZipEntryBytes(ByteArrayInputStream(bytes), "../secret.jpg"))
    }

    @Test
    fun debridJsonParsers_parseRealDebridTorBoxAndAllDebridAccurately() {
        assertEquals(
            "aero_rd",
            DebridJsonParsers.parseRealDebridUserJson("""{"username":"aero_rd"}""")
        )
        val rdTorrents = DebridJsonParsers.parseRealDebridTorrentsJson(
            """[{"id":"RD99","filename":"Frieren.S01E12.1080p.mkv","status":"downloaded","bytes":1400000,"progress":100,"links":["https://real-debrid.com/d/XYZ123"]}]"""
        )
        assertEquals(1, rdTorrents.size)
        assertEquals("https://real-debrid.com/d/XYZ123", rdTorrents[0].files[0].linkOrUrl)
        assertEquals(
            "https://cdn.real-debrid.com/direct/frieren.mkv",
            DebridJsonParsers.parseRealDebridUnrestrictJson("""{"download":"https://cdn.real-debrid.com/direct/frieren.mkv"}""")
        )

        val tbTorrents = DebridJsonParsers.parseTorBoxTorrentsJson(
            """{"success":true,"data":[{"id":77,"name":"Dandadan.Batch","download_state":"cached","size":5000,"progress":1.0,"files":[{"id":4,"short_name":"Dandadan - 04.mkv","size":1200}]}]}"""
        )
        assertEquals(1, tbTorrents.size)
        assertEquals("4", tbTorrents[0].files[0].fileId)
        assertEquals(
            "https://dl.torbox.app/stream.mkv",
            DebridJsonParsers.parseTorBoxRequestDlJson("""{"success":true,"data":"https://dl.torbox.app/stream.mkv"}""")
        )

        val adMagnets = DebridJsonParsers.parseAllDebridMagnetsJson(
            """{"status":"success","data":{"magnets":[{"id":5,"filename":"Solo Leveling","status":"Ready","links":[{"link":"https://alldebrid.com/dl/abc","filename":"Solo.E01.mkv","size":900}]}]}}"""
        )
        assertEquals(1, adMagnets.size)
        assertEquals("Solo.E01.mkv", adMagnets[0].files[0].fileName)
        assertEquals(
            "https://cdn.alldebrid.com/file.mkv",
            DebridJsonParsers.parseAllDebridUnlockJson("""{"status":"success","data":{"link":"https://cdn.alldebrid.com/file.mkv"}}""")
        )
    }

    @Test
    fun jsonRepositoryIndexParser_importsPureJsonManifestsAndRejectsDclScripts() {
        val repoJson = """
            {
              "addons": [
                {
                  "id": "safe_json_provider",
                  "name": "Public Domain JSON Streams",
                  "manifestUrl": "https://streams.example.org/manifest.json",
                  "types": ["movie", "series"]
                },
                {
                  "id": "unsafe_js_extension",
                  "name": "Executable Script Extension",
                  "language": "javascript",
                  "payload": "console.log('dynamic code')",
                  "manifestUrl": "https://example.org/ext.js"
                },
                {
                  "id": "unsafe_jar_plugin",
                  "name": "Binary JAR Plugin",
                  "url": "https://example.org/plugin.jar"
                }
              ]
            }
        """.trimIndent()

        val result = JsonRepositoryIndexParser.parseDirectoryIndexJson(repoJson)
        assertEquals(1, result.acceptedEntries.size)
        assertEquals("Public Domain JSON Streams", result.acceptedEntries[0].name)
        assertEquals("https://streams.example.org/manifest.json", result.acceptedEntries[0].manifestUrl)
        assertEquals(2, result.rejectedScriptCount)
    }

    @Test
    fun debridStoreAndSeanimeContinuityRegistry_persistAndLookupCleanly() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = DebridAccountStore(ctx)
        store.upsertAccount(
            DebridAccountConfig(
                id = "deb_1",
                providerType = DebridProviderType.TORBOX,
                displayName = "My TorBox",
                apiToken = "tb_secret_tok",
                username = "aero@example.com"
            )
        )
        assertEquals(1, store.accounts.value.size)
        assertEquals(DebridProviderType.TORBOX, store.accounts.value[0].providerType)

        SeanimePlaybackSessionRegistry.clearAll()
        val url = "http://192.168.1.90:43211/api/v1/mediastream/direct?path=%2Fanime%2Fep5.mkv"
        SeanimePlaybackSessionRegistry.register(
            url,
            SeanimePlaybackContext(server = seanimeConfig, mediaId = 154587, episodeNumber = 5)
        )
        val found = SeanimePlaybackSessionRegistry.getForUrl(url)
        assertNotNull(found)
        assertEquals(154587, found?.mediaId)
        assertEquals(5, found?.episodeNumber)
    }
}
