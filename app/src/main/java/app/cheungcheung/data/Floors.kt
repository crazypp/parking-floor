package app.cheungcheung.data

/** 고를 수 있는 잉크 색 (라이트 / 다크 테마) */
object Inks {
    val names = listOf("주홍", "황토", "초록", "청록", "남색", "보라", "고동", "자주", "올리브", "먹")
    val light = intArrayOf(
        0xFFC8402A.toInt(), 0xFFA8740A.toInt(), 0xFF2F7D46.toInt(), 0xFF13708A.toInt(), 0xFF2C4A97.toInt(),
        0xFF74469A.toInt(), 0xFF7B4B2E.toInt(), 0xFFA33A6B.toInt(), 0xFF6B7A1F.toInt(), 0xFF3E3C36.toInt(),
    )
    val dark = intArrayOf(
        0xFFF07A5E.toInt(), 0xFFE0A93A.toInt(), 0xFF5FB878.toInt(), 0xFF4FB3CC.toInt(), 0xFF8AA2E6.toInt(),
        0xFFB58BD9.toInt(), 0xFFC99470.toInt(), 0xFFE07AAA.toInt(), 0xFFB5C25A.toInt(), 0xFFCFC9BB.toInt(),
    )
}

/** 층 구성: 층마다 이름과 잉크. floor 는 1부터 (1 = 가장 위 지하층) */
data class FloorSpec(val names: List<String>, val inks: List<Int>) {
    val count: Int get() = names.size
    fun name(floor: Int): String = names.getOrNull(floor - 1) ?: "B$floor"
    /** 위젯 버튼·도장에 들어가는 짧은 이름 (3글자까지) */
    fun short(floor: Int): String = name(floor).take(3)
    fun inkIndex(floor: Int): Int = inks.getOrNull(floor - 1) ?: ((floor - 1) % Inks.light.size)
    fun ink(floor: Int, dark: Boolean = false): Int = (if (dark) Inks.dark else Inks.light)[inkIndex(floor)]

    fun withCount(n: Int): FloorSpec {
        val c = n.coerceIn(MIN, MAX)
        return FloorSpec(
            (1..c).map { names.getOrNull(it - 1) ?: "B$it" },
            (1..c).map { inks.getOrNull(it - 1) ?: ((it - 1) % Inks.light.size) },
        )
    }

    companion object {
        const val MIN = 1
        /** 위젯 Row 자식 수 제한(10)과 알림 레이아웃 버튼 수 */
        const val MAX = 10
        fun default(count: Int = 7) = FloorSpec((1..count).map { "B$it" }, (0 until count).map { it % Inks.light.size })
    }
}
