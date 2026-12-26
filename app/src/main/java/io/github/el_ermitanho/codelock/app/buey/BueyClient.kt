package io.github.el_ermitanho.codelock.app.buey

import io.github.el_ermitanho.codelock.app.domain.BueyConnection
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** El PC respondió, pero no como se esperaba: 401 si la clave no es, 409 si El Buey todavía no tiene un plan. */
class BueyException(val code: Int) : IOException("El Buey respondió $code")

/** Habla con el servicio de El Buey. Bloquea: se llama fuera del hilo principal. */
object BueyClient {
    private const val TIMEOUT_MS = 6_000
    private const val MAX_BYTES = 200_000

    fun post(c: BueyConnection, body: String): String {
        val con = URI(c.address + "/api/codelock").toURL().openConnection() as HttpURLConnection
        try {
            con.connectTimeout = TIMEOUT_MS
            con.readTimeout = TIMEOUT_MS
            // La clave no debe seguir a nadie a otra dirección.
            con.instanceFollowRedirects = false
            con.requestMethod = "POST"
            con.doOutput = true
            con.setRequestProperty("Authorization", "Bearer ${c.key}")
            con.setRequestProperty("Content-Type", "application/json")
            con.outputStream.use { it.write(body.toByteArray()) }
            if (con.responseCode != 200) throw BueyException(con.responseCode)
            val all = ByteArrayOutputStream()
            val chunk = ByteArray(8 * 1024)
            con.inputStream.use { input ->
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    all.write(chunk, 0, n)
                    if (all.size() > MAX_BYTES) throw IOException("Respuesta demasiado grande")
                }
            }
            return all.toString("UTF-8")
        } finally {
            con.disconnect()
        }
    }
}
