package com.kmail.thekami.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VerificationCodeTest {
    private fun message(subject: String, html: String? = null, text: String? = null) = ParsedMessage(
        subject = subject,
        from = null,
        to = emptyList(),
        cc = emptyList(),
        replyTo = emptyList(),
        dateMillis = null,
        messageId = null,
        inReplyTo = null,
        references = emptyList(),
        htmlBody = html,
        textBody = text,
        inlineImages = emptyMap(),
        attachments = emptyList(),
    )

    /** The reported mail: subject "Confirm Email", code far into a large HTML body. */
    @Test
    fun findsACodeInTheFullHtmlBodyOfAConfirmationMail() {
        val filler = "<p>" + "Instagram keeps your account secure. ".repeat(80) + "</p>"
        val html = """
            <html><body>
            <div style="width:600px">$filler
              <div dir="ltr">Hi there,</div>
              <div>Someone tried to sign in to your account.</div>
              <div>If this was you, enter this confirmation code:</div>
              <div style="font-size:32px;font-weight:bold;letter-spacing:4px">731904</div>
              <div>This code expires in 15 minutes.</div>
            </div>
            </body></html>
        """.trimIndent()
        assertEquals("731904", VerificationCode.find(message("Confirm Email", html = html)))
    }

    @Test
    fun findsCodesInEveryConfiguredLanguageFromTheBody() {
        listOf(
            "<div>Enter this confirmation code:</div><div>731904</div>",
            "<div>Your verification code is 731904</div>",
            "<div>Bestätigungscode: 731904</div>",
            "<div>যাচাইকরণ কোড: ৭৩১৯০৪</div>",
            "<div>सत्यापन कोड: ७३१९०४</div>",
            "<div>確認コード：７３１９０４</div>",
            "<div>인증 코드: 731904</div>",
        ).forEach { assertEquals(it, "731904", VerificationCode.find(message("", html = it))) }

        assertEquals("731904", VerificationCode.find(message("", text = "Your confirmation code: 731904")))
    }

    @Test
    fun acceptsFourToEightDigitsAndNormalizesThem() {
        assertEquals("4815", VerificationCode.find(message("", html = "security code 4815")))
        assertEquals("48151623", VerificationCode.find(message("", html = "security code: 48151623")))
        assertNull(VerificationCode.find(message("", html = "security code: 481")))
        assertNull(VerificationCode.find(message("", html = "security code: 481516234")))
    }

    @Test
    fun rejectsOrdersYearsPhonesAndUnrelatedNumbers() {
        listOf(
            "Your order number is 731904.",
            "Order 731904 has shipped.",
            "Bestellnummer: 731904",
            "অর্ডার নম্বর: ৭৩১৯০৪",
            "ऑर्डर नंबर: ७३१९०४",
            "注文番号：７３１９０４",
            "주문 번호: 731904",
            "Confirmation code: 2026",
            "confirmation code: +49 731904",
            "confirmation code: 731 904",
            "This is not a confirmation code, invoice 731904",
        ).forEach { assertNull(it, VerificationCode.find(message("", html = it))) }

        // A clue plus an unrelated order number is still rejected.
        assertNull(
            VerificationCode.find(
                message("", html = "<div>Do not share your confirmation code.</div><div>Order 731904</div>"),
            ),
        )
    }

    @Test
    fun staysSilentWhenTwoCodesArePossible() {
        val html = "<div>Your confirmation code: 731904. Your verification code: 481516.</div>"
        assertNull(VerificationCode.find(message("", html = html)))
    }

    @Test
    fun ignoresCodesFromQuotedEarlierMail() {
        val html = """
            <div>Enter this confirmation code:</div><div>731904</div>
            <blockquote>Earlier confirmation code: 111111</blockquote>
        """.trimIndent()
        assertEquals("731904", VerificationCode.find(message("", html = html)))

        val text = "Your confirmation code: 731904\n> Older confirmation code: 111111"
        assertEquals("731904", VerificationCode.find(message("", text = text)))
    }

    @Test
    fun subjectAloneNeverProducesACode() {
        assertNull(VerificationCode.find(message("Confirm Email 731904")))
    }
}
