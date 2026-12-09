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
import android.content.res.Configuration
import android.view.View
import android.util.Log
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.cheungcheung.R
import app.cheungcheung.data.AppDb
import app.cheungcheung.data.Events
import app.cheungcheung.data.FloorSpec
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
    /** 상태 점검의 시험 알림: 버튼을 눌러도 기록하지 않는다 */
    const val TEST_RECORD = -1L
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

    private val buttonIds = intArrayOf(R.id.f1, R.id.f2, R.id.f3, R.id.f4, R.id.f5, R.id.f6, R.id.f7, R.id.f8, R.id.f9, R.id.f10)
    private val inkBg = intArrayOf(R.drawable.notif_ink0, R.drawable.notif_ink1, R.drawable.notif_ink2, R.drawable.notif_ink3,
        R.drawable.notif_ink4, R.drawable.notif_ink5, R.drawable.notif_ink6, R.drawable.notif_ink7, R.drawable.notif_ink8, R.drawable.notif_ink9)

    /** 설정한 층 수·이름·색으로 버튼을 채우고 나머지는 숨긴다 */
    private fun bindFloors(context: Context, v: RemoteViews, spec: FloorSpec, recordId: Long) {
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        for (i in 1..buttonIds.size) {
            val id = buttonIds[i - 1]
            if (i > spec.count) { v.setViewVisibility(id, View.GONE); continue }
            v.setViewVisibility(id, View.VISIBLE)
            v.setTextViewText(id, spec.short(i))
            v.setTextColor(id, spec.ink(i, dark))
            v.setInt(id, "setBackgroundResource", inkBg[spec.inkIndex(i)])
            v.setContentDescription(id, spec.name(i) + "에 주차")
            val pi = PendingIntent.getBroadcast(
                context, 100 + i,
                Intent(context, FloorActionReceiver::class.java).putExtra(EXTRA_FLOOR, i).putExtra(EXTRA_RECORD, recordId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            v.setOnClickPendingIntent(id, pi)
        }
    }

    /** "몇 층에 주차했어요?" + 층 버튼. [reminder] 면 다시 묻는 알림 */
    suspend fun ask(context: Context, recordId: Long, disconnectedAt: Long, reminder: Boolean = false) {
        val s = Settings.get(context)
        if (!canPost(context)) { Log.w(TAG, "notification permission missing"); return }
        ensureChannels(context)
        val sub = (if (recordId == TEST_RECORD) "시험 알림 · 눌러도 기록하지 않아요 · " else "") +
            (if (reminder) "아직 기록 전이에요 · " else "") +
            Repo.millisToLocal(disconnectedAt).format(hm) + " 차 블루투스 연결 끊김"

        val small = RemoteViews(context.packageName, R.layout.notif_floors_small)
        val big = RemoteViews(context.packageName, R.layout.notif_floors_big)
        big.setTextViewText(R.id.sub, sub)
        bindFloors(context, small, s.floors, recordId)
        bindFloors(context, big, s.floors, recordId)
        val visibility = if (s.lockscreenButtons) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE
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
            .setVisibility(visibility)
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
    suspend fun done(context: Context, floor: Int, at: Long) {
        if (!canPost(context)) return
        val spec = Settings.get(context).floors
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_parking)
            .setContentTitle(spec.name(floor) + "에 주차했어요 · " + Repo.millisToLocal(at).format(hm))
            .setContentText("위젯에 표시했어요")
            .setColor(spec.ink(floor))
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
        val record = intent.getLongExtra(ParkingNotifier.EXTRA_RECORD, 0)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val spec = Settings.get(context).floors
                if (floor !in 1..spec.count) return@launch
                if (record == ParkingNotifier.TEST_RECORD) {
                    ParkingNotifier.cancelAsk(context)
                    Events.log(context, "시험 알림에서 ${spec.name(floor)} 누름 (기록 안 함)")
                    return@launch
                }
                val id = Repo.recordFloor(context, floor, "notification")
                Events.log(context, "알림에서 ${spec.name(floor)} 기록")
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
                    Events.log(context, "기록 전이라 다시 물어봄")
                    ParkingNotifier.ask(context, id, r.btDisconnectAt ?: System.currentTimeMillis(), reminder = true)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
