package com.veiller.app.data.sync

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.time.Clock
import java.time.LocalDate

/** Origen del tiempo en pantalla; una interfaz para poder probar el motor sin Android. */
interface ScreenTimeSource {
    /** Si el usuario concedió el acceso especial "Acceso a datos de uso". */
    fun hasAccess(): Boolean

    /** Minutos de uso de cada día pedido, hasta ahora; vacío sin acceso. */
    fun minutesByDay(days: List<LocalDate>): Map<LocalDate, Int>
}

/**
 * Suma el tiempo en primer plano de las apps del día (sin Veiller). Es una aproximación del
 * "tiempo en pantalla": Android no expone el tiempo exacto de pantalla encendida.
 */
class UsageStatsScreenTime(
    context: Context,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ScreenTimeSource {
    private val appContext = context.applicationContext

    override fun hasAccess(): Boolean {
        val ops = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), appContext.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    override fun minutesByDay(days: List<LocalDate>): Map<LocalDate, Int> {
        if (!hasAccess()) return emptyMap()
        val manager = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = clock.millis()
        return days.associateWith { day ->
            val start = day.atStartOfDay(clock.zone).toInstant().toEpochMilli()
            val end = minOf(now, day.plusDays(1).atStartOfDay(clock.zone).toInstant().toEpochMilli())
            val foreground = manager.queryAndAggregateUsageStats(start, end).values
                .filter { it.packageName != appContext.packageName }
                .sumOf { it.totalTimeInForeground }
            (foreground / 60_000).toInt().coerceAtMost(24 * 60)
        }
    }
}
