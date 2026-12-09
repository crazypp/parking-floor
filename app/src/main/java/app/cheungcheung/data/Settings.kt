package app.cheungcheung.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalDateTime

private val Context.store by preferencesDataStore(name = "settings")

/** 앱 설정. 회사 위치·차 주소 같은 개인 값은 여기(폰 안)에만 저장된다. */
data class AppSettings(
    val carAddress: String? = null,
    val carName: String? = null,
    /** 출근 시간대, 하루 중 분 (08:00 = 480) */
    val windowStart: Int = 8 * 60,
    val windowEnd: Int = 11 * 60,
    /** 요일 비트 (월=1 … 일=64). 기본 월~금 */
    val days: Int = 0b0011111,
    val excludeHolidays: Boolean = true,
    /** 직접 추가한 쉬는 날 yyyy-MM-dd */
    val customHolidays: Set<String> = emptySet(),
    val notifyEnabled: Boolean = true,
    /** 기록 안 하면 다시 알림 (분), 0 = 끄기 */
    val remindMinutes: Int = 30,
    /** 차에 다시 타면 지난 기록으로 */
    val fadeOnReconnect: Boolean = true,
    /** 회사 위치 (등록 전에는 null → 위치 조건 없이 알림) */
    val companyLat: Double? = null,
    val companyLng: Double? = null,
    val companyRadius: Int = 300,
    /** 이번 출근길 지오펜스 진입 시각과 그때 지상 기압 */
    val arrivedAt: Long? = null,
    val groundPressure: Float? = null,
    val groundSamples: Int = 0,
    val floors: FloorSpec = FloorSpec.default(),
    /** 위젯 테마 0 = 시스템, 1 = 라이트, 2 = 다크 */
    val widgetTheme: Int = 0,
    /** 잠금 화면에 층 버튼 보이기 */
    val lockscreenButtons: Boolean = true,
) {
    val hasCompany get() = companyLat != null && companyLng != null

    /** 지오펜스를 켜는 때: 출근하는 날, 시간대 시작 2시간 전부터 끝까지 (집에서 일찍 출발해도 잡히게) */
    fun isArmTime(t: LocalDateTime): Boolean = isWorkday(t) && (t.hour * 60 + t.minute) in (windowStart - 120) until windowEnd

    fun isWorkday(t: LocalDateTime): Boolean {
        val day = t.dayOfWeek.value
        if (days and (1 shl (day - 1)) == 0) return false
        if (excludeHolidays && Holidays.isHoliday(t.toLocalDate())) return false
        return t.toLocalDate().toString() !in customHolidays
    }

    fun isCommuteTime(t: LocalDateTime): Boolean = isWorkday(t) && (t.hour * 60 + t.minute) in windowStart until windowEnd
}

object Settings {
    private val CAR_ADDRESS = stringPreferencesKey("car_address")
    private val CAR_NAME = stringPreferencesKey("car_name")
    private val WINDOW_START = intPreferencesKey("window_start")
    private val WINDOW_END = intPreferencesKey("window_end")
    private val DAYS = intPreferencesKey("days")
    private val EXCLUDE_HOLIDAYS = booleanPreferencesKey("exclude_holidays")
    private val CUSTOM_HOLIDAYS = stringSetPreferencesKey("custom_holidays")
    private val NOTIFY = booleanPreferencesKey("notify")
    private val REMIND = intPreferencesKey("remind_minutes")
    private val FADE = booleanPreferencesKey("fade_on_reconnect")
    private val COMPANY_LAT = doublePreferencesKey("company_lat")
    private val COMPANY_LNG = doublePreferencesKey("company_lng")
    private val COMPANY_RADIUS = intPreferencesKey("company_radius")
    private val ARRIVED_AT = longPreferencesKey("arrived_at")
    private val GROUND_P = floatPreferencesKey("ground_pressure")
    private val GROUND_N = intPreferencesKey("ground_samples")
    private val FLOOR_NAMES = stringPreferencesKey("floor_names")
    private val FLOOR_INKS = stringPreferencesKey("floor_inks")
    private val WIDGET_THEME = intPreferencesKey("widget_theme")
    private val LOCKSCREEN = booleanPreferencesKey("lockscreen_buttons")
    private const val SEP = "\u001F"

    private fun floorsFrom(p: Preferences): FloorSpec {
        val names = p[FLOOR_NAMES]?.split(SEP)?.takeIf { it.isNotEmpty() } ?: return FloorSpec.default()
        val inks = p[FLOOR_INKS]?.split(",")?.mapNotNull { it.toIntOrNull() } ?: emptyList()
        return FloorSpec(names, names.indices.map { inks.getOrNull(it) ?: (it % Inks.light.size) })
    }

    private fun from(p: Preferences) = AppSettings(
        carAddress = p[CAR_ADDRESS],
        carName = p[CAR_NAME],
        windowStart = p[WINDOW_START] ?: 8 * 60,
        windowEnd = p[WINDOW_END] ?: 11 * 60,
        days = p[DAYS] ?: 0b0011111,
        excludeHolidays = p[EXCLUDE_HOLIDAYS] ?: true,
        customHolidays = p[CUSTOM_HOLIDAYS] ?: emptySet(),
        notifyEnabled = p[NOTIFY] ?: true,
        remindMinutes = p[REMIND] ?: 30,
        fadeOnReconnect = p[FADE] ?: true,
        companyLat = p[COMPANY_LAT],
        companyLng = p[COMPANY_LNG],
        companyRadius = p[COMPANY_RADIUS] ?: 300,
        arrivedAt = p[ARRIVED_AT],
        groundPressure = p[GROUND_P],
        groundSamples = p[GROUND_N] ?: 0,
        floors = floorsFrom(p),
        widgetTheme = p[WIDGET_THEME] ?: 0,
        lockscreenButtons = p[LOCKSCREEN] ?: true,
    )

    fun flow(context: Context): Flow<AppSettings> = context.store.data.map(::from)
    suspend fun get(context: Context): AppSettings = flow(context).first()

    suspend fun setCar(context: Context, address: String, name: String) {
        context.store.edit { it[CAR_ADDRESS] = address; it[CAR_NAME] = name }
    }

    suspend fun setFloors(context: Context, spec: FloorSpec) {
        context.store.edit {
            it[FLOOR_NAMES] = spec.names.joinToString(SEP) { n -> n.replace(SEP, "").trim().ifEmpty { "?" } }
            it[FLOOR_INKS] = spec.inks.joinToString(",")
        }
    }

    suspend fun setWindow(context: Context, start: Int, end: Int) {
        context.store.edit { it[WINDOW_START] = start; it[WINDOW_END] = end }
    }

    suspend fun setDays(context: Context, mask: Int) { context.store.edit { it[DAYS] = mask } }
    suspend fun setExcludeHolidays(context: Context, on: Boolean) { context.store.edit { it[EXCLUDE_HOLIDAYS] = on } }
    suspend fun setCustomHolidays(context: Context, days: Set<String>) { context.store.edit { it[CUSTOM_HOLIDAYS] = days } }
    suspend fun setNotify(context: Context, on: Boolean) { context.store.edit { it[NOTIFY] = on } }
    suspend fun setRemind(context: Context, minutes: Int) { context.store.edit { it[REMIND] = minutes } }
    suspend fun setFade(context: Context, on: Boolean) { context.store.edit { it[FADE] = on } }
    suspend fun setWidgetTheme(context: Context, theme: Int) { context.store.edit { it[WIDGET_THEME] = theme } }
    suspend fun setLockscreenButtons(context: Context, on: Boolean) { context.store.edit { it[LOCKSCREEN] = on } }

    suspend fun setCompany(context: Context, lat: Double, lng: Double) {
        context.store.edit { it[COMPANY_LAT] = lat; it[COMPANY_LNG] = lng }
    }

    suspend fun setCompanyRadius(context: Context, meters: Int) {
        context.store.edit { it[COMPANY_RADIUS] = meters }
    }

    suspend fun setArrived(context: Context, at: Long?) {
        context.store.edit { if (at == null) it.remove(ARRIVED_AT) else it[ARRIVED_AT] = at }
    }

    suspend fun setGroundPressure(context: Context, hPa: Float?, samples: Int) {
        context.store.edit {
            if (hPa == null) { it.remove(GROUND_P); it.remove(GROUND_N) } else { it[GROUND_P] = hPa; it[GROUND_N] = samples }
        }
    }
}

/**
 * 한국 공휴일 (대체공휴일 포함). 쉬는 날이면 자동 알림을 끈다. 위젯 버튼은 상관없이 동작한다.
 * 해마다 목록을 추가해야 한다. 틀린 날이 있으면 설정의 "쉬는 날 직접 추가"로 보완한다.
 */
object Holidays {
    private val days: Map<LocalDate, String> = listOf(
        // 2026 (주말과 겹치는 날은 대체공휴일만 적는다)
        "2026-01-01" to "신정", "2026-02-16" to "설날 연휴", "2026-02-17" to "설날", "2026-02-18" to "설날 연휴",
        "2026-03-02" to "삼일절 대체", "2026-05-05" to "어린이날", "2026-05-25" to "부처님오신날 대체",
        "2026-06-03" to "지방선거", "2026-08-17" to "광복절 대체", "2026-09-24" to "추석 연휴", "2026-09-25" to "추석",
        "2026-09-28" to "추석 대체", "2026-10-05" to "개천절 대체", "2026-10-09" to "한글날", "2026-12-25" to "성탄절",
        // 2027
        "2027-01-01" to "신정", "2027-02-05" to "설날 연휴", "2027-02-08" to "설날 대체", "2027-03-01" to "삼일절",
        "2027-05-05" to "어린이날", "2027-05-13" to "부처님오신날", "2027-08-16" to "광복절 대체",
        "2027-09-14" to "추석 연휴", "2027-09-15" to "추석", "2027-09-16" to "추석 연휴", "2027-10-04" to "개천절 대체",
        "2027-10-11" to "한글날 대체", "2027-12-27" to "성탄절 대체",
    ).associate { (d, n) -> LocalDate.parse(d) to n }

    fun isHoliday(d: LocalDate) = d in days
    fun name(d: LocalDate): String? = days[d]
    fun upcoming(from: LocalDate, n: Int): List<Pair<LocalDate, String>> =
        days.filterKeys { !it.isBefore(from) }.toSortedMap().entries.take(n).map { it.key to it.value }
    val lastYear: Int get() = days.keys.maxOf { it.year }
}
