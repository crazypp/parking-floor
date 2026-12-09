package app.cheungcheung.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import app.cheungcheung.data.AppDb
import app.cheungcheung.data.Events
import app.cheungcheung.data.AppSettings
import app.cheungcheung.data.Settings
import app.cheungcheung.data.Repo
import app.cheungcheung.data.TicketState
import app.cheungcheung.sensor.PressureRecorder
import app.cheungcheung.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

class TicketWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val dao = AppDb.get(context).dao()
        val initial = dao.latest()
        val initialSettings = Settings.get(context)
        provideContent {
            // 세션이 살아 있는 동안 update 는 다시 그리기만 하므로, DB·설정을 Flow 로 구독해야 최신 값이 보인다.
            val record by dao.latestFlow().collectAsState(initial = initial)
            val s by Settings.flow(context).collectAsState(initial = initialSettings)
            Content(Repo.stateOf(record), s)
        }
    }

    @Composable
    private fun Content(state: TicketState, s: AppSettings) {
        val context = LocalContext.current
        val size = LocalSize.current
        val g = TicketGeometry(size.width.value, size.height.value)
        val spec = s.floors
        val dark = when (s.widgetTheme) {
            1 -> false
            2 -> true
            else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        val bmp = TicketRenderer.render(context, state, spec, size.width.value, size.height.value, dark)
        val desc = state.floor?.let { "주차한 층 " + spec.name(it) } ?: "주차 기록 없음"
        val openApp = actionStartActivity<MainActivity>()

        Box(modifier = GlanceModifier.fillMaxSize()) {
            Image(
                provider = ImageProvider(bmp),
                contentDescription = desc,
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxSize(),
            )
            if (g.compact) {
                Box(modifier = GlanceModifier.fillMaxSize().clickable(openApp)) {}
            } else {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    Box(modifier = GlanceModifier.fillMaxWidth().height(g.tearYDp.dp).clickable(openApp)) {}
                    // Glance Row 는 자식이 10개까지라 Spacer 대신 버튼마다 좌우 여백(간격/2)을 준다.
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().height(g.buttonAreaDp.dp)
                            .padding(horizontal = (g.buttonPadDp - g.buttonGapDp / 2).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (i in 1..spec.count) {
                            Box(
                                modifier = GlanceModifier.defaultWeight().height(g.buttonHeightDp.dp)
                                    .padding(horizontal = (g.buttonGapDp / 2).dp)
                                    .semantics { contentDescription = spec.name(i) + "에 주차" }
                                    .clickable(actionRunCallback<RecordFloorAction>(actionParametersOf(FloorKey to i))),
                            ) {}
                        }
                    }
                }
            }
        }
    }
}

const val TAG = "Cheungcheung"
val FloorKey = ActionParameters.Key<Int>("floor")

class RecordFloorAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val floor = parameters[FloorKey] ?: return
        val id = Repo.recordFloor(context, floor, "widget")
        // 위젯은 DB 를 구독하고 있어 기록 즉시 다시 그려진다. 기압 측정(3초)은 따로 맡겨 다음 버튼이 밀리지 않게 한다.
        PressureRecorder.request(context, id)
        Widgets.refresh(context)
        Events.log(context, "위젯에서 ${Settings.get(context).floors.name(floor)} 기록")
    }
}

class TicketWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TicketWidget()
}

object Widgets {
    /** 위젯을 다시 그리고, 자정에 "지난 기록"으로 바뀌도록 한 번 예약한다. */
    suspend fun refresh(context: Context) {
        TicketWidget().updateAll(context)
        scheduleMidnight(context)
    }

    private fun scheduleMidnight(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val zone = ZoneId.systemDefault()
        val at = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 5_000
        val pi = PendingIntent.getBroadcast(
            context, 1, Intent(context, MidnightReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // 비정확 · 깨우지 않음: 다음에 폰이 깨어 있을 때 실행된다. 배터리 영향 없음.
        am.set(AlarmManager.RTC, at, pi)
    }
}

class MidnightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                TicketWidget().updateAll(context)
            } finally {
                pending.finish()
            }
        }
    }
}
