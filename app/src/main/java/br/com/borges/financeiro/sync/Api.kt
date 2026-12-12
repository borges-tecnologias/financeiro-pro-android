package br.com.borges.financeiro.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class AuthException(message: String) : IOException(message)
class ApiException(message: String, val code: Int, val body: JsonObject? = null) : IOException(message)

/** Cliente da API móvel (api/mobile.php). */
class Api(private val baseUrl: () -> String, private val token: () -> String?) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun url(op: String, extra: String = "") = "${baseUrl().trimEnd('/')}/api/mobile.php?op=$op$extra"

    private fun Request.Builder.auth(): Request.Builder = apply {
        token()?.let { header("Authorization", "Bearer $it") }
        header("Accept", "application/json")
    }

    private suspend fun call(req: Request): JsonObject = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            val msg = obj?.get("message")?.toString()?.trim('"') ?: "Erro ${res.code} no servidor"
            if (res.code == 401 && obj?.get("auth")?.toString() == "false") throw AuthException(msg)
            if (obj == null) throw ApiException("Resposta inválida do servidor (${res.code}).", res.code)
            if (!res.isSuccessful) throw ApiException(msg, res.code, obj)
            obj
        }
    }

    suspend fun post(op: String, body: JsonObject): JsonObject =
        call(Request.Builder().url(url(op)).auth().post(body.toString().toRequestBody(jsonType)).build())

    suspend fun get(op: String): JsonObject = call(Request.Builder().url(url(op)).auth().get().build())

    /** Login não usa o token salvo e trata respostas 200 com success=false (ex.: pedir 2FA). */
    suspend fun login(server: String, body: JsonObject): JsonObject = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${server.trimEnd('/')}/api/mobile.php?op=login")
            .header("Accept", "application/json")
            .post(body.toString().toRequestBody(jsonType)).build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse {
                throw ApiException(
                    if (res.code == 404) "Este servidor ainda não tem a API do aplicativo (api/mobile.php)."
                    else "Servidor não respondeu como esperado (${res.code}). Verifique o endereço.", res.code)
            }
        }
    }

    suspend fun upload(table: String, uuid: String, kind: String, file: File): JsonObject {
        val mime = when (file.extension.lowercase()) {
            "pdf" -> "application/pdf"; "png" -> "image/png"; "webp" -> "image/webp"; else -> "image/jpeg"
        }
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("table", table)
            .addFormDataPart("uuid", uuid)
            .addFormDataPart("kind", kind)
            .addFormDataPart("file", file.name, file.asRequestBody(mime.toMediaType()))
            .build()
        return call(Request.Builder().url(url("upload")).auth().post(body).build())
    }

    /** Baixa um anexo do servidor para [dest]. */
    suspend fun download(path: String, dest: File) = withContext(Dispatchers.IO) {
        val enc = java.net.URLEncoder.encode(path, "UTF-8")
        val req = Request.Builder().url(url("file", "&path=$enc")).auth().get().build()
        http.newCall(req).execute().use { res ->
            if (res.code == 401) throw AuthException("Sessão expirada.")
            if (!res.isSuccessful) throw ApiException("Arquivo indisponível (${res.code}).", res.code)
            dest.parentFile?.mkdirs()
            val tmp = File(dest.path + ".part")
            res.body!!.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(dest)
        }
    }
}
