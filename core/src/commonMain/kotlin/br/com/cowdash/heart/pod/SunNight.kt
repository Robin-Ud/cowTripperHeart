package br.com.cowdash.heart.pod

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Noite do Pod: sol abaixo do horizonte pela posição e pela data, ou só pela hora local quando não há GPS.
 * Sem Calendar: o dia do ano e a hora UTC saem do instante com aritmética de calendário.
 */
internal object SunNight {
    private const val MS_PER_DAY = 86_400_000L
    private const val NIGHT_FROM_HOUR = 18
    private const val DAY_FROM_HOUR = 6

    /** Pôr do sol oficial: zênite a 90,833° (refração e raio do disco solar). */
    private const val SUNSET_ZENITH_DEG = 90.833

    /**
     * `true` se o sol está abaixo do horizonte em ([lat], [lon]) no instante [epochMs] (UTC, ms desde 1970).
     * Mesma fórmula do app Java: declinação, equação do tempo e ângulo zenital; a hora vale até o minuto.
     */
    fun isNight(
        epochMs: Long,
        lat: Double,
        lon: Double,
    ): Boolean {
        val days = epochMs.floorDiv(MS_PER_DAY)
        val msOfDay = epochMs - days * MS_PER_DAY
        val hourUtc = (msOfDay / 3_600_000L) + ((msOfDay / 60_000L) % 60) / 60.0
        val day = dayOfYear(days).toDouble()
        val g = 2 * PI / 365 * (day - 1 + (hourUtc - 12) / 24)
        val decl =
            0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
                0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val eqt =
            229.18 * (
                0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) -
                    0.014615 * cos(2 * g) - 0.040849 * sin(2 * g)
            )
        val solarMin = hourUtc * 60 + eqt + 4 * lon // hora solar verdadeira em minutos
        val ha = (solarMin / 4 - 180) * PI / 180
        val la = lat * PI / 180
        val cosZen = sin(la) * sin(decl) + cos(la) * cos(decl) * cos(ha)
        return cosZen < cos(SUNSET_ZENITH_DEG * PI / 180)
    }

    /** Sem GPS: noite das 18h às 6h na [hour] (0–23) local. */
    fun isNightByClock(hour: Int): Boolean = hour >= NIGHT_FROM_HOUR || hour < DAY_FROM_HOUR

    /** Dia do ano (1 a 366) do dia [daysSinceEpoch] (dias desde 1970-01-01). */
    internal fun dayOfYear(daysSinceEpoch: Long): Int {
        val year = civilYear(daysSinceEpoch)
        return (daysSinceEpoch - daysFromCivil(year, 1, 1) + 1).toInt()
    }

    /** Ano civil (proleptic gregoriano) do dia [z] desde 1970-01-01 (algoritmo civil-from-days). */
    private fun civilYear(z0: Long): Long {
        val z = z0 + 719_468
        val era = (if (z >= 0) z else z - 146_096) / 146_097
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val month = if (mp < 10) mp + 3 else mp - 9
        return yoe + era * 400 + if (month <= 2) 1 else 0
    }

    /** Dias desde 1970-01-01 até a data civil [y]-[m]-[d] (days-from-civil). */
    private fun daysFromCivil(
        y0: Long,
        m: Int,
        d: Int,
    ): Long {
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val mp = if (m > 2) m - 3 else m + 9
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }
}
