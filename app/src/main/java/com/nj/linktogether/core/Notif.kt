package com.nj.linktogether.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.nj.linktogether.R
import com.nj.linktogether.svc.ShareService
import com.nj.linktogether.ui.IncomingActivity
import com.nj.linktogether.ui.MainActivity

object Notif {
    private const val CH_HOST = "host"
    private const val CH_IN = "incoming"
    private const val CH_SHARE = "share"
    const val ID_HOST = 1
    const val ID_IN = 2
    const val ID_SHARE = 3

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_HOST, "جاهزية الاتصال", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(
            NotificationChannel(CH_IN, "طلبات الاتصال", NotificationManager.IMPORTANCE_HIGH).apply {
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                enableVibration(true)
                enableLights(true)
            }
        )
        nm.createNotificationChannel(NotificationChannel(CH_SHARE, "جلسة تحكم نشطة", NotificationManager.IMPORTANCE_LOW))
    }

    private fun openMain(ctx: Context) =
        PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java), FLAGS)

    fun host(ctx: Context): Notification = NotificationCompat.Builder(ctx, CH_HOST)
        .setSmallIcon(R.drawable.ic_stat)
        .setContentTitle("LinkTogether")
        .setContentText("جاهز لاستقبال طلب اتصال من جهازك المقترن")
        .setOngoing(true)
        .setContentIntent(openMain(ctx))
        .build()

    fun incoming(ctx: Context, peer: String) {
        val full = PendingIntent.getActivity(
            ctx, 2,
            Intent(ctx, IncomingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            FLAGS
        )
        val n = NotificationCompat.Builder(ctx, CH_IN)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("طلب تحكم من $peer")
            .setContentText("افتح لمطابقة الرمز والموافقة أو الرفض")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(ID_IN, n)
    }

    fun cancelIncoming(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(ID_IN)

    fun share(ctx: Context, peer: String): Notification {
        val stop = PendingIntent.getService(
            ctx, 3, Intent(ctx, ShareService::class.java).setAction(ShareService.ACTION_STOP), FLAGS
        )
        return NotificationCompat.Builder(ctx, CH_SHARE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("$peer يتحكم بهذا الجهاز الآن")
            .setContentText("اضغط «إيقاف» لإنهاء الجلسة فوراً")
            .setOngoing(true)
            .addAction(0, "إيقاف", stop)
            .setContentIntent(openMain(ctx))
            .build()
    }
}
