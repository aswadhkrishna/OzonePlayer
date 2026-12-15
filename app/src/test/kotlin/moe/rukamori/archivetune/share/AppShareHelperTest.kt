/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.share

import android.content.Intent
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

class AppShareHelperTest {
    @Test
    fun officialDownloadUrl_isBrandedEndpointAndNotRepoOrVersionedApk() {
        val url = AppShareHelper.OFFICIAL_DOWNLOAD_URL
        assertEquals("https://aswadhkrishna.github.io/OzonePlayer/download/", url)
        assertFalse(url.contains("github.com/aswadhkrishna/OzonePlayer"))
        assertFalse(url.endsWith(".apk"))
        assertFalse(url.contains("releases/download"))
    }

    @Test
    fun buildSharePayload_containsExactPromotionalCopyAndBrandedUrl() {
        val spec = AppShareHelper.buildSharePayload(chooserTitle = "Share OzonePlayer")

        assertEquals(Intent.ACTION_SEND, spec.action)
        assertEquals("text/plain", spec.mimeType)
        assertEquals("Share OzonePlayer", spec.chooserTitle)

        val expectedText =
            """
            Discover Ozone Player!

            Enjoy audiophile-grade music with:

            - Bit-perfect Lossless FLAC
            - YouTube Music catalogue
            - Dual Play split audio
            - Beautiful synchronized lyrics
            - Free and Open Source

            Download Ozone Player:
            https://aswadhkrishna.github.io/OzonePlayer/download/
            """.trimIndent()

        assertEquals(expectedText, spec.text)
        assertTrue(spec.text.contains(AppShareHelper.OFFICIAL_DOWNLOAD_URL))
        assertFalse(spec.text.contains("github.com/aswadhkrishna/OzonePlayer"))
        assertFalse(spec.text.contains(".apk"))
    }

    @Test
    fun createChooserIntent_configuresActionSendPlainTextAndWrapsInChooser() {
        val spec = AppShareHelper.buildSharePayload(chooserTitle = "Share OzonePlayer")
        val sendIntent = mockk<Intent>(relaxed = true)
        val chooserIntent = mockk<Intent>(relaxed = true)
        var capturedAction: String? = null
        var capturedTarget: Intent? = null
        var capturedTitle: CharSequence? = null

        val result =
            AppShareHelper.createChooserIntent(
                spec = spec,
                intentFactory = { action ->
                    capturedAction = action
                    sendIntent
                },
                chooserFactory = { target, title ->
                    capturedTarget = target
                    capturedTitle = title
                    chooserIntent
                },
            )

        assertEquals(Intent.ACTION_SEND, capturedAction)
        assertEquals(sendIntent, capturedTarget)
        assertEquals("Share OzonePlayer", capturedTitle)
        assertEquals(chooserIntent, result)

        verify {
            sendIntent.type = "text/plain"
            sendIntent.putExtra(Intent.EXTRA_TEXT, spec.text)
        }
    }

    @Test
    fun stringsXml_containsRequiredShareAndPromptResources() {
        val candidates =
            listOf(
                File("app/src/main/res/values/strings.xml"),
                File("src/main/res/values/strings.xml"),
            )
        val stringsFile = candidates.first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(stringsFile)
        val nodes = doc.getElementsByTagName("string")
        val stringMap = mutableMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            stringMap[el.getAttribute("name")] = el.textContent
        }

        assertEquals("Share with Friends", stringMap["share_with_friends_title"])
        assertEquals("Share OzonePlayer with your friends.", stringMap["share_with_friends_desc"])
        assertEquals("Enjoying OzonePlayer?", stringMap["share_prompt_title"])
        assertEquals(
            "Share your music experience with friends. Let them discover lossless music too.",
            stringMap["share_prompt_description"],
        )
        assertEquals("Share Now", stringMap["share_prompt_share_now"])
        assertEquals("Maybe Later", stringMap["share_prompt_maybe_later"])

        val template = stringMap["share_app_message"]!!.replace("\\n", "\n")
        val rendered = String.format(template, AppShareHelper.OFFICIAL_DOWNLOAD_URL)
        assertEquals(AppShareHelper.buildShareMessage(), rendered)
    }
}
