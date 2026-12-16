package de.neuperti.studiostats

import de.neuperti.studiostats.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.IOException
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

fun fixture(name: String): String = FakeTransport::class.java.getResource("/api/$name")!!.readText()

/** Answers requests from a function and keeps them for assertions. No network involved. */
class FakeTransport(private val answer: (HttpRequest) -> HttpResponse) : HttpTransport {
    val requests = mutableListOf<HttpRequest>()
    override fun execute(req: HttpRequest): HttpResponse { requests += req; return answer(req) }

    companion object {
        fun ok(body: String) = FakeTransport { HttpResponse(200, body) }
        fun status(code: Int, body: String = "") = FakeTransport { HttpResponse(code, body) }
        fun offline() = FakeTransport { throw IOException("no route to host") }
        /** Routes by "METHOD /path" prefix to fixture bodies. */
        fun routes(vararg r: Pair<String, String>) = FakeTransport { req ->
            val key = req.method + " " + req.url.substringAfter("/v1").substringBefore('?')
            val hit = r.firstOrNull { key == it.first } ?: return@FakeTransport HttpResponse(404, fixture("error_422.json"))
            HttpResponse(200, hit.second)
        }
    }
}

const val BASE = "https://studio.example.test"
const val KEY = "stu_app_secret123"

fun client(t: HttpTransport, key: String? = KEY) = ApiClient({ ApiConfig(BASE, key) }, t)

val testScope: CoroutineScope get() = CoroutineScope(Dispatchers.Unconfined)

fun testCipher(): SecretCipher {
    val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()
    return AesGcmCipher { key }
}
