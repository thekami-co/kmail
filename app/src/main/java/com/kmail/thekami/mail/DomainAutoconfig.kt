package com.kmail.thekami.mail

import com.kmail.thekami.domain.model.AuthMethod
import com.kmail.thekami.domain.model.ConnectionSecurity
import com.kmail.thekami.domain.model.ServerEndpoint
import com.kmail.thekami.domain.model.AccountSettings
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.IDN
import java.net.URL
import java.util.Locale
import javax.inject.Inject
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/** Reads public, domain-owned configuration. No address, password, or redirect is sent. */
open class DomainAutoconfig @Inject constructor() {
    open suspend fun find(domain: String, email: String): AccountSettings? = withContext(Dispatchers.IO) {
        for (url in discoveryUrls(domain)) {
            val xml = try { fetch(url) } catch (_: IOException) { null }
            xml?.let { parseDomainAutoconfig(it, domain, email) }?.let { return@withContext it }
        }
        null
    }

    private fun fetch(url: String): String? {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.useCaches = false
            if (connection.responseCode != 200) return null
            val output = ByteArrayOutputStream()
            val deadline = System.nanoTime() + 4_000_000_000L
            connection.inputStream.use { input ->
                val buffer = ByteArray(2048)
                while (true) {
                    if (System.nanoTime() > deadline) return null
                    val n = input.read(buffer)
                    if (n == -1) break
                    if (output.size() + n > 64 * 1024) return null
                    output.write(buffer, 0, n)
                }
            }
            return output.toString("UTF-8")
        } finally {
            connection.disconnect()
        }
    }
}

internal fun dnsDomain(input: String): String? {
    val ascii = runCatching { IDN.toASCII(input, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT) }.getOrNull()
        ?: return null
    return ascii.takeIf {
        it.length <= 253 && it.count { c -> c == '.' } > 0 &&
            it.split('.').all { label -> label.isNotEmpty() } && it.substringAfterLast('.').any { c -> c in 'a'..'z' }
    }
}

internal fun discoveryUrls(domain: String): List<String> = dnsDomain(domain)?.let {
    listOf("https://$it/.well-known/autoconfig/mail/config-v1.1.xml", "https://autoconfig.$it/mail/config-v1.1.xml")
}.orEmpty()

internal fun parseDomainAutoconfig(xml: String, domain: String, email: String): AccountSettings? {
    val owner = dnsDomain(domain) ?: return null
    val doc = Jsoup.parse(xml, "", Parser.xmlParser())
    for (provider in doc.select("clientConfig > emailProvider")) {
        if (provider.children().none { it.tagName() == "domain" && dnsDomain(it.text()) == owner }) continue
        fun endpoint(tag: String, protocol: String): ServerEndpoint? = provider.children().firstNotNullOfOrNull { server ->
            if (server.tagName() != tag || server.attr("type") != protocol) return@firstNotNullOfOrNull null
            fun field(name: String) = server.children().firstOrNull { it.tagName() == name }?.text().orEmpty()
            val host = dnsDomain(field("hostname")) ?: return@firstNotNullOfOrNull null
            if (host != owner && !host.endsWith(".$owner")) return@firstNotNullOfOrNull null
            val port = field("port").toIntOrNull()?.takeIf { it in 1..65535 } ?: return@firstNotNullOfOrNull null
            val tls = when (field("socketType").uppercase(Locale.ROOT)) {
                "SSL", "TLS" -> ConnectionSecurity.SSL_TLS
                "STARTTLS" -> ConnectionSecurity.STARTTLS
                else -> return@firstNotNullOfOrNull null
            }
            if (server.children().none { it.tagName() == "authentication" && it.text() == "password-cleartext" }) {
                return@firstNotNullOfOrNull null
            }
            val username = when (field("username")) {
                "%EMAILADDRESS%" -> email
                "%EMAILLOCALPART%" -> email.substringBefore('@')
                else -> return@firstNotNullOfOrNull null
            }
            ServerEndpoint(host, port, tls, AuthMethod.NORMAL_PASSWORD, username)
        }
        val imap = endpoint("incomingServer", "imap") ?: continue
        val smtp = endpoint("outgoingServer", "smtp") ?: continue
        return AccountSettings(imap, smtp)
    }
    return null
}
