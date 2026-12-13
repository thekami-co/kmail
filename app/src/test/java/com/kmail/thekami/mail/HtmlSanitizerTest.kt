package com.kmail.thekami.mail

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlSanitizerTest {
    private fun clean(html: String, inline: Map<String, InlineImage> = emptyMap(), allow: Boolean = false) =
        HtmlSanitizer.sanitize(html, inline, allow)

    @Test
    fun scriptsFramesAndHandlersAreRemoved() {
        val out = clean(
            "<p onclick=\"x()\">Hi</p><script>alert(1)</script><iframe src=\"https://e.com\"></iframe>" +
                "<form action=\"https://e.com\"><input name=a></form>",
        ).html
        assertFalse(out.contains("script", ignoreCase = true))
        assertFalse(out.contains("onclick"))
        assertFalse(out.contains("<iframe"))
        assertFalse(out.contains("<form"))
        assertTrue(out.contains("Hi"))
    }

    @Test
    fun javascriptLinksLoseTheirHref() {
        assertFalse(clean("<a href=\"javascript:alert(1)\">x</a>").html.contains("javascript"))
    }

    @Test
    fun webLinksKeepHrefAndGetRel() {
        val out = clean("<a href=\"https://e.com/a\">x</a>").html
        assertTrue(out.contains("href=\"https://e.com/a\""))
        assertTrue(out.contains("noopener"))
    }

    @Test
    fun remoteImagesAreBlockedByDefault() {
        val r = clean("<img src=\"https://t.example/p.gif\">")
        assertEquals(1, r.blockedRemoteCount)
        assertFalse(r.html.contains("t.example"))
    }

    @Test
    fun remoteImagesAreKeptWhenAllowed() {
        val r = clean("<img src=\"https://t.example/p.gif\">", allow = true)
        assertEquals(0, r.blockedRemoteCount)
        assertTrue(r.html.contains("https://t.example/p.gif"))
    }

    @Test
    fun cidImageBecomesDataUri() {
        val inline = mapOf("logo" to InlineImage("image/png", byteArrayOf(1, 2, 3)))
        assertTrue(clean("<img src=\"cid:logo\">", inline).html.contains("data:image/png;base64,AQID"))
    }

    @Test
    fun cidBackgroundResourcesBecomeSafeDataUris() {
        val inline = mapOf("logo" to InlineImage("image/png", byteArrayOf(1, 2, 3)))
        val html = clean(
            "<table background=\"cid:logo\"><tr><td " +
                "style=\"background-image:url(cid:logo)\">x</td></tr></table>",
            inline,
        ).html
        assertTrue(html.contains("background=\"data:image/png;base64,AQID\""))
        assertTrue(html.contains("background-image:url(data:image/png;base64,AQID)"))
    }

    @Test
    fun unknownCidIsDropped() {
        assertFalse(clean("<img src=\"cid:nope\">").html.contains("cid:"))
    }

    @Test
    fun svgDataImagesAreDropped() {
        assertFalse(clean("<img src=\"data:image/svg+xml;base64,AAAA\">").html.contains("svg"))
    }

    @Test
    fun inlineStyleIsKeptButRemoteUrlsAreNot() {
        val r = clean("<div style=\"color:red;background:url(https://t.example/x.png)\">x</div>")
        assertTrue(r.html.contains("color:red"))
        assertFalse(r.html.contains("t.example"))
        assertEquals(1, r.blockedRemoteCount)
    }

    @Test
    fun headStylesAreKeptAndCleaned() {
        val r = clean(
            "<html><head><style>@import url(https://e.com/a.css); .a{color:blue}</style></head>" +
                "<body><p class=\"a\">x</p></body></html>",
        )
        assertTrue(r.html.contains(".a{color:blue}"))
        assertFalse(r.html.contains("@import"))
        assertFalse(r.html.contains("e.com"))
    }

    @Test
    fun cspIsAlwaysPresent() {
        assertTrue(clean("<p>x</p>").html.contains("default-src 'none'"))
    }

    @Test
    fun plainTextIsEscapedAndLinked() {
        val html = HtmlSanitizer.textToHtml("a <b> & https://e.com/x?y=1&z=2.")
        assertTrue(html.contains("&lt;b&gt;"))
        assertTrue(html.contains("href=\"https://e.com/x?y=1&amp;z=2\""))
        assertTrue(html.endsWith(".</div>"))
    }

    @Test
    fun darkViewAddsAnInvertFilterOnlyWhenAsked() {
        assertTrue(HtmlSanitizer.sanitize("<p>x</p>", emptyMap(), false, darkView = true).html.contains("invert(1)"))
        assertFalse(clean("<p>x</p>").html.contains("invert(1)"))
    }

    @Test
    fun darkViewDoesNotOverrideAuthorColorScheme() {
        val html = HtmlSanitizer.sanitize(
            "<meta name=\"color-scheme\" content=\"light dark\"><style>" +
                "@media (prefers-color-scheme: dark){body{background:#111;color:#eee}}" +
                "</style><p>Brand</p>",
            emptyMap(),
            allowRemote = false,
            darkView = true,
        ).html
        assertFalse(html.contains("html{filter:invert(1)"))
        assertTrue(html.contains("prefers-color-scheme"))
    }

    @Test
    fun quotedRepliesAreFoldedWhenThereIsNewText() {
        val html = clean(
            "<p>Thanks, I will look at it tomorrow morning.</p><blockquote>old quoted text that is here</blockquote>",
        ).html
        assertTrue(html.contains("<details class=\"kmail-quote\">"))
        assertTrue(html.contains("old quoted text"))
    }

    @Test
    fun aMessageThatIsOnlyAQuoteIsNotFolded() {
        assertFalse(clean("<blockquote>forwarded text only</blockquote>").html.contains("<details"))
    }

    @Test
    fun plainTextQuoteLinesBecomeABlockquote() {
        val html = HtmlSanitizer.textToHtml("thanks\n> old line 1\n> old line 2\nbye")
        assertTrue(html.contains("<blockquote>old line 1\nold line 2</blockquote>"))
        assertFalse(html.contains("&gt; old"))
        assertTrue(html.startsWith("<div style=\"white-space:pre-wrap\">thanks"))
        assertTrue(html.endsWith("bye</div>"))
    }

    @Test
    fun protocolRelativeImagesAreBlockedOrUpgradedToHttps() {
        val blocked = clean("<img src=\"//cdn.example.com/a.png\">")
        assertEquals(1, blocked.blockedRemoteCount)
        assertFalse(blocked.html.contains("cdn.example.com"))
        val allowed = clean("<img src=\"//cdn.example.com/a.png\">", allow = true)
        assertTrue(allowed.html.contains("src=\"https://cdn.example.com/a.png\""))
    }

    @Test
    fun backgroundAttributesFollowTheSameRule() {
        val blocked = clean("<table background=\"https://t.example/bg.png\"><tr><td>x</td></tr></table>")
        assertEquals(1, blocked.blockedRemoteCount)
        assertFalse(blocked.html.contains("t.example"))
        val allowed = clean("<table background=\"https://t.example/bg.png\"><tr><td>x</td></tr></table>", allow = true)
        assertTrue(allowed.html.contains("https://t.example/bg.png"))
    }

    @Test
    fun tableLayoutsGetConservativeMobileOverflowRules() {
        val html = clean(
            "<table width=640><tr><td>" +
                "https://example.com/a-very-long-path-that-must-wrap-without-expanding-the-cell" +
                "</td></tr></table>",
        ).html
        assertTrue(html.contains("table{max-width:100%;box-sizing:border-box}"))
        assertTrue(html.contains("overflow-wrap:anywhere"))
        assertTrue(html.contains("word-break:break-word"))
    }

    @Test
    fun senderBodyBrandingOverridesKmailDefaults() {
        val html = clean(
            "<html><head><style>body{background:#123456;color:#fedcba}" +
                "</style></head><body><table><tr><td>Brand</td></tr></table></body></html>",
        ).html
        assertTrue(html.indexOf("body{margin:0") < html.indexOf("background:#123456"))
    }

    @Test
    fun onlyFixedWidthMobileTablesReceiveResponsiveFallback() {
        val html = clean(
            "<table width=640><tr><td width=640>Wide</td></tr></table>" +
                "<table width=280><tr><td>Normal</td></tr></table>",
        ).html
        val document = Jsoup.parse(html)
        assertTrue(document.select("table.kmail-wide[width=640]").isNotEmpty())
        assertFalse(document.select("table.kmail-wide[width=280]").isNotEmpty())
        assertTrue(document.select("td.kmail-wide-cell[width=640]").isNotEmpty())
        assertTrue(html.contains("@media screen and (max-width:600px)"))
    }

    @Test
    fun wideMailIsShrunkToTheScreenInsteadOfCropped() {
        val html = clean(
            "<div style=\"width:600px\">Wide layout</div>" +
                "<img src=\"https://example.com/a.png\" width=900>",
        ).html
        assertTrue(html.contains("max-width:100%!important"))
        assertTrue(html.contains("overflow-x:hidden"))
        assertTrue(html.contains("img,video{max-width:100%!important;height:auto!important}"))
    }

    @Test
    fun sanitizedEmailDeclaresADeviceWidthViewport() {
        val html = clean("<p>Viewport</p>").html
        assertTrue(html.contains("name=\"viewport\""))
        assertTrue(html.contains("width=device-width"))
        assertTrue(html.contains("initial-scale=1"))
    }
}
