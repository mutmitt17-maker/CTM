package cd.ctm.client.notifications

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
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cd.ctm.client.CtmClientApplication
import cd.ctm.client.R
import cd.ctm.client.data.ReminderPreferences
import cd.ctm.client.ui.MainActivity
import com.ctm.credit.client.ClientResult
import com.ctm.credit.client.InstallmentStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * Rappels locaux d'échéance via WorkManager.
 * Vérifie la prochaine échéance (en ligne si connecté, sinon via le dernier instantané local)
 * et affiche une notification Android le jour J, X jours avant ou en cas de retard.
 */
class InstallmentReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as CtmClientApplication
        val container = app.container
        val prefs = container.reminderPrefs
        var snapshot = prefs.load()
        if (!snapshot.enabled || !container.tokens.isLoggedIn()) {
            return Result.success()
        }

        // Tente une lecture silencieuse des échéances à jour si le réseau est disponible.
        if (snapshot.nextDueDate == null || !snapshot.isOverdue) {
            val contracts = (container.api.myContracts() as? ClientResult.Ok)?.value.orEmpty()
            val active = contracts.firstOrNull { it.status == "active" }
            if (active != null) {
                val schedule = (container.api.schedule(active.id) as? ClientResult.Ok)?.value.orEmpty()
                val next = schedule.sortedBy { it.number }.firstOrNull { it.status != InstallmentStatus.PAID }
                if (next != null) {
                    val overdue = schedule.any { it.status == InstallmentStatus.OVERDUE }
                    val refreshed = ReminderPreferences.Snapshot(
                        enabled = snapshot.enabled,
                        leadDays = snapshot.leadDays,
                        contractNumber = active.contractNumber,
                        nextDueDate = next.dueDate,
                        nextAmountRemaining = "${next.remaining.toPlainString()} USD",
                        isOverdue = overdue,
                        lastNotifiedDate = snapshot.lastNotifiedDate,
                    )
                    snapshot = refreshed
                }
            }
        }

        val today = LocalDate.now()
        if (snapshot.lastNotifiedDate == today.toString()) {
            return Result.success()
        }

        val dueDate = snapshot.nextDueDate ?: return Result.success()
        val contractNumber = snapshot.contractNumber ?: return Result.success()
        val amount = snapshot.nextAmountRemaining ?: return Result.success()
        val daysUntilDue = ChronoUnit.DAYS.between(today, dueDate)

        val shouldNotify = snapshot.isOverdue || daysUntilDue <= snapshot.leadDays
        if (!shouldNotify || !canPostNotifications(applicationContext)) {
            return Result.success()
        }

        val formattedDate = dueDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        val title = when {
            snapshot.isOverdue || daysUntilDue < 0 ->
                applicationContext.getString(R.string.reminders_notif_overdue_title, contractNumber)
            daysUntilDue == 0L ->
                applicationContext.getString(R.string.reminders_notif_due_today_title, contractNumber)
            else ->
                applicationContext.getString(R.string.reminders_notif_due_soon_title, daysUntilDue.toInt())
        }
        val body = applicationContext.getString(
            R.string.reminders_notif_body,
            amount,
            formattedDate,
            contractNumber,
        )

        showNotification(applicationContext, title, body)
        prefs.markNotifiedToday(today)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "ctm_client_installment_reminders"
        private const val CHANNEL_ID = "ctm_client_reminders"
        private const val NOTIF_ID = 2042

        fun canPostNotifications(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            }
            return true
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<InstallmentReminderWorker>(12, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }

        fun showTestReminder(
            context: Context,
            contractNumber: String?,
            amount: String?,
            dueDate: LocalDate?,
        ): Boolean {
            if (!canPostNotifications(context)) return false
            val ref = contractNumber ?: "CT-2026-000001"
            val amt = amount ?: "Votre prochaine échéance"
            val dateStr = dueDate?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) ?: "prochainement"
            val title = context.getString(R.string.reminders_notif_due_today_title, ref)
            val body = context.getString(R.string.reminders_notif_body, amt, dateStr, ref)
            showNotification(context, title, body)
            return true
        }

        private fun showNotification(context: Context, title: String, body: String) {
            ensureChannel(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIF_ID, notification)
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.reminders_notif_channel),
                    NotificationManager.IMPORTANCE_HIGH,
                )
                nm.createNotificationChannel(channel)
            }
        }
    }
}
