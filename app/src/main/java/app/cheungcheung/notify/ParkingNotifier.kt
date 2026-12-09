package app.cheungcheung.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.cheungcheung.R
import app.cheungcheung.data.AppDb
import app.cheungcheung.data.Floors
import app.cheungcheung.data.Repo
import app.cheungcheung.data.Settings
import app.cheungcheung.sensor.Pressure
import app.cheungcheung.ui.MainActivity
import app.cheungcheung.widget.TAG
import app.cheungcheung.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

object ParkingNotifier {
    private const val CHANNEL = "parking"
    private const val CHANNEL_DONE = "parking_done"
    private const val ID_ASK = 1
    private const val ID_DONE = 2
    const val EXTRA_FLOOR = "floor"
    const val EXTRA_RECORD = "record"
    private val hm = DateTimeFormatter.ofPattern("HH:mm")

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "주차 층 묻기", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "차 블루투스 연결이 끊기면 몇 층에 주차했는지 묻는다"
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, "기록 확인", NotificationManager.IMPORTANCE_LOW).apply {
            description = "층 기록 직후 잠깐 보이는 확인"
        })
    }

    private fun canPost(context: Context) =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** "몇 층에 주차했어요?" + B1~B7. [reminder] 면 다시 묻는 알림 */
    fun ask(context: Context, recordId: Long, disconnectedAt: Long, reminder: Boolean = false) {
        if (!canPost(context)) { Log.w(TAG, "notification permission missing"); return }
        ensureChannels(context)
        val sub = (if (reminder) "아직 기록 전이에요 · " else "") +
            Repo.millisToLocal(disconnectedAt).format(hm) + " 차 블루투스 연결 끊김"

        val small = RemoteViews(context.packageName, R.layout.notif_floors_small)
        val big = RemoteViews(context.packageName, R.layout.notif_floors_big)
        big.setTextViewText(R.id.sub, sub)
        val ids = intArrayOf(R.id.f1, R.id.f2, R.id.f3, R.id.f4, R.id.f5, R.id.f6, R.id.f7)
        for (i in 1..Floors.COUNT) {
            val pi = PendingIntent.getBroadcast(
                context, 100 + i,
                Intent(context, FloorActionReceiver::class.java).putExtra(EXTRA_FLOOR, i).putExtra(EXTRA_RECORD, recordId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            small.setOnClickPendingIntent(ids[i - 1], pi)
            big.setOnClickPendingIntent(ids[i - 1], pi)
        }
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_parking)
            .setContentTitle("몇 층에 주차했어요?")
            .setContentText(sub)
            .setSubText("몇 층에 주차했어요?")
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(small)
            .setCustomBigContentView(big)
            .setCustomHeadsUpContentView(small)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(false)
            .setAutoCancel(false)
            .setTimeoutAfter(3 * 60 * 60 * 1000L)
            .build()
        NotificationManagerCompat.from(context).notify(ID_ASK, n)
    }

    fun cancelAsk(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_ASK)
        cancelReminder(context)
    }

    /** 기록 직후 3초만 보이는 확인 */
    fun done(context: Context, floor: Int, at: Long) {
        if (!canPost(context)) return
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_parking)
            .setContentTitle(Floors.name(floor) + "에 주차했어요 · " + Repo.millisToLocal(at).format(hm))
            .setContentText("위젯에 표시했어요")
            .setColor(Floors.ink[floor - 1])
            .setTimeoutAfter(3000)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(ID_DONE, n)
    }

    private fun reminderIntent(context: Context, recordId: Long) = PendingIntent.getBroadcast(
        context, 200, Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_RECORD, recordId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun scheduleReminder(context: Context, recordId: Long, minutes: Int) {
        if (minutes <= 0) return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        // 비정확 알람 한 번. 정확한 시각이 필요 없어서 SCHEDULE_EXACT_ALARM 권한을 쓰지 않는다.
        am.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + minutes * 60_000L, reminderIntent(context, recordId))
    }

    private fun cancelReminder(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(reminderIntent(context, 0))
    }
}

/** 알림의 층 버튼 */
class FloorActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val floor = intent.getIntExtra(ParkingNotifier.EXTRA_FLOOR, 0)
        if (floor !in 1..Floors.COUNT) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val id = Repo.recordFloor(context, floor, "notification")
                Log.i(TAG, "notification record B$floor id=$id")
                ParkingNotifier.cancelAsk(context)
                ParkingNotifier.done(context, floor, System.currentTimeMillis())
                Widgets.refresh(context)
                val (hPa, n) = Pressure.sample(context)
                Repo.savePressureAtRecord(context, id, hPa, n)
            } finally {
                pending.finish()
            }
        }
    }
}

/** 기록 안 했으면 한 번 더 묻기 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(ParkingNotifier.EXTRA_RECORD, 0)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val r = AppDb.get(context).dao().byId(id)
                if (r != null && r.floor == null && r.btReconnectAt == null && r.date == Repo.today() &&
                    Settings.get(context).notifyEnabled) {
                    Log.i(TAG, "reminder for id=$id")
                    ParkingNotifier.ask(context, id, r.btDisconnectAt ?: System.currentTimeMillis(), reminder = true)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
