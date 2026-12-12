package br.com.borges.financeiro.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import br.com.borges.financeiro.FinanceiroApp
import br.com.borges.financeiro.MainActivity
import br.com.borges.financeiro.R
import br.com.borges.financeiro.data.T
import br.com.borges.financeiro.data.toInvoice
import br.com.borges.financeiro.domain.Money
import br.com.borges.financeiro.data.InvoiceStatus
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FinanceiroApp
        return when (app.sync.sync(full = inputData.getBoolean(KEY_FULL, false))) {
            is SyncStatus.Done -> { notifyDueInvoices(app); Result.success() }
            is SyncStatus.Offline -> Result.retry()
            else -> Result.success()
        }
    }

    /** Uma vez por dia: avisa faturas vencidas ou vencendo em até 3 dias. */
    private suspend fun notifyDueInvoices(app: FinanceiroApp) {
        val today = LocalDate.now()
        if (app.session.notifiedDay() == today.dayOfYear + today.year * 1000) return
        val due = app.repo.recs(T.INVOICES).first().map { it.toInvoice() }
            .filter { !it.ignored && it.status(today) in setOf(InvoiceStatus.VENCIDO, InvoiceStatus.A_VENCER) }
        if (due.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return

        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Vencimentos", NotificationManager.IMPORTANCE_DEFAULT))
        val overdue = due.count { it.status(today) == InvoiceStatus.VENCIDO }
        val total = due.sumOf { it.amount }
        val title = if (overdue > 0) "$overdue fatura(s) vencida(s)" else "${due.size} fatura(s) vencendo"
        val text = due.sortedBy { it.date }.take(4).joinToString(" · ") { "${it.vendor.take(22)} ${Money.fmt(it.amount)}" }
        val pi = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java)
            .putExtra("open", "invoices"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("$title — ${Money.fmt(total)}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(app).notify(1001, n)
        app.session.setNotifiedDay(today.dayOfYear + today.year * 1000)
    }

    companion object {
        private const val CHANNEL = "vencimentos"
        private const val KEY_FULL = "full"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Sincronização periódica (a cada 30 min, quando houver rede). */
        fun schedulePeriodic(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES)
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        /** Disparada após alterações locais: agrupa edições em sequência (3 s) e roda ao voltar a rede. */
        fun scheduleSoon(ctx: Context, delaySeconds: Long = 3) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(online)
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("sync-soon", ExistingWorkPolicy.REPLACE, req)
        }
    }
}
