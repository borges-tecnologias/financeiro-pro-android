package br.com.borges.financeiro.export

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.content.FileProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import java.io.File

enum class ExportFormat(val label: String) { PDF("PDF"), EXCEL("Excel") }

/**
 * Gera PDF/Excel com o MESMO motor do site (assets/export: export-pro.js, export-charts.js,
 * jsPDF, autoTable e ExcelJS) rodando num WebView invisível — o visual fica idêntico ao do
 * sistema web e funciona offline. O arquivo volta em base64 pela ponte JavaScript.
 */
object ReportExporter {

    private class Bridge(val ready: CompletableDeferred<Unit>, val result: CompletableDeferred<Pair<String, ByteArray>>) {
        @JavascriptInterface fun ready() { ready.complete(Unit) }
        @JavascriptInterface fun done(name: String, mime: String, b64: String) {
            result.complete(name to Base64.decode(b64, Base64.DEFAULT))
        }
        @JavascriptInterface fun fail(msg: String) { result.completeExceptionally(IllegalStateException(msg)) }
    }

    /** Gera o relatório e devolve o arquivo salvo em cache/exports. */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun generate(ctx: Context, format: ExportFormat, cfg: JsonObject): File {
        val ready = CompletableDeferred<Unit>()
        val result = CompletableDeferred<Pair<String, ByteArray>>()
        val web = withContext(Dispatchers.Main) {
            WebView(ctx.applicationContext).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.blockNetworkLoads = true // tudo vem do APK
                addJavascriptInterface(Bridge(ready, result), "AndroidExport")
                loadUrl("file:///android_asset/export/index.html")
            }
        }
        try {
            return withTimeout(60_000) {
                ready.await()
                val fn = if (format == ExportFormat.EXCEL) "excel" else "pdf"
                val full = Reports.forFormat(cfg, format)
                withContext(Dispatchers.Main) { web.evaluateJavascript("runExport('$fn', $full)", null) }
                val (name, bytes) = result.await()
                withContext(Dispatchers.IO) {
                    val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
                    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }?.forEach { it.delete() }
                    File(dir, name.replace(Regex("[^\\w.\\-]+"), "_")).apply { writeBytes(bytes) }
                }
            }
        } finally {
            Handler(Looper.getMainLooper()).post { web.destroy() }
        }
    }

    fun mime(f: File) = if (f.extension.equals("pdf", true)) "application/pdf"
        else "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    /** Abre o relatório; se não houver app para o formato, oferece compartilhar. */
    fun open(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { ctx.startActivity(view) } catch (_: ActivityNotFoundException) { share(ctx, f) }
    }

    fun share(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).setType(mime(f)).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Compartilhar relatório"))
    }
}
