package com.kmail.thekami.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VerificationCodeTest {
    @Test fun detectsCodesInEveryConfiguredLanguage() {
        listOf(
            "Your verification code: 483726", "Bestätigungscode: 483726",
            "যাচাই কোড: ৪৮৩৭২৬", "सत्यापन कोड: ४८३७२६", "認証コード：４８３７２６。", "인증 코드: 483726",
        ).forEach { assertEquals(it, "483726", VerificationCode.find(it, "")) }
        assertEquals("483726", VerificationCode.find("Verification code", "483726"))
    }

    @Test fun rejectsOrdersYearsAndPhonesInEveryConfiguredLanguage() {
        listOf(
            "Order number: 483726. Year 2026. Phone: +49 12345678",
            "Bestellnummer: 483726. Jahr 2026. Telefon: +49 12345678",
            "অর্ডার নম্বর: ৪৮৩৭২৬। সাল ২০২৬। ফোন: +৮৮০ ১২৩৪৫৬৭৮",
            "ऑर्डर नंबर: ४८३७२६। वर्ष २०२६। फ़ोन: +९१ १२३४५६७८",
            "注文番号：４８３７２６。２０２６年。電話：+81 12345678",
            "주문 번호: 483726. 연도 2026. 전화: +82 12345678",
        ).forEach { assertNull(it, VerificationCode.find(it, "")) }
        assertNull(VerificationCode.find("Verification code", "Order: 483726"))
        assertNull(VerificationCode.find("Verification code: 2026", ""))
        assertNull(VerificationCode.find("Verification code: +49 12345678", ""))
        assertNull(VerificationCode.find("Verification code: 483726", "Verification code: 651947"))
    }

    @Test fun chipsExpireAndFutureMailIsRejected() {
        val now = 2_000_000L
        assertEquals(VerificationCode.WINDOW_MS, VerificationCode.ageRemaining(now, now))
        assertEquals(0L, VerificationCode.ageRemaining(now - VerificationCode.WINDOW_MS, now))
        assertEquals(0L, VerificationCode.ageRemaining(now + 1, now))
    }
}
