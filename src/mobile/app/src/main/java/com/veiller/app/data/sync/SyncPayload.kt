package com.veiller.app.data.sync

import androidx.health.connect.client.aggregate.AggregationResultGroupedByDuration
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** Registros de Health Connect -> cuerpo de /health/sync. Funciones puras, sin acceso a Health Connect. */
object SyncPayload {
    /** El servidor rechaza un registro de FC con más muestras que esto, y limita 5000 elementos por envío. */
    const val MAX_SAMPLES_PER_REQUEST = 4000

    fun heartRate(records: List<HeartRateRecord>): List<HeartRateRecordDto> =
        records.filter { it.metadata.id.isNotBlank() && it.samples.size <= MAX_SAMPLES_PER_REQUEST }.map { record ->
            HeartRateRecordDto(
                hcRecordId = record.metadata.id,
                origin = record.metadata.dataOrigin.packageName,
                start = record.startTime.toString(),
                end = record.endTime.toString(),
                samples = record.samples.map { HeartRateSampleDto(it.time.toString(), it.beatsPerMinute) },
            )
        }

    /** Reparte los registros en envíos de como máximo [MAX_SAMPLES_PER_REQUEST] muestras. */
    fun chunkHeartRate(records: List<HeartRateRecordDto>): List<List<HeartRateRecordDto>> {
        val chunks = mutableListOf<MutableList<HeartRateRecordDto>>()
        var count = 0
        for (record in records) {
            if (chunks.isEmpty() || count + record.samples.size > MAX_SAMPLES_PER_REQUEST) {
                chunks += mutableListOf<HeartRateRecordDto>()
                count = 0
            }
            chunks.last() += record
            count += record.samples.size
        }
        return chunks
    }

    /** Las horas sin dato (null) no se envían: un 0 sobrescribiría una cifra anterior. */
    fun steps(buckets: List<AggregationResultGroupedByDuration>): List<StepsHourDto> =
        buckets.mapNotNull { bucket ->
            bucket.result[StepsRecord.COUNT_TOTAL]?.let { count ->
                StepsHourDto(bucket.startTime.toString(), bucket.endTime.toString(), count)
            }
        }

    fun sleep(records: List<SleepSessionRecord>): List<SleepSessionDto> =
        records.filter { it.metadata.id.isNotBlank() }.map { record ->
            SleepSessionDto(
                hcRecordId = record.metadata.id,
                start = record.startTime.toString(),
                end = record.endTime.toString(),
                zoneOffset = record.startZoneOffset?.let(::offsetString),
                origin = record.metadata.dataOrigin.packageName,
                stages = record.stages.map { SleepStageDto(it.startTime.toString(), it.endTime.toString(), stageName(it.stage)) },
            )
        }

    fun spo2(records: List<OxygenSaturationRecord>): List<Spo2SampleDto> =
        records.map { Spo2SampleDto(it.time.toString(), it.percentage.value.toLong()) }

    fun bloodPressure(records: List<BloodPressureRecord>): List<BloodPressureDto> =
        records.map {
            BloodPressureDto(
                it.time.toString(),
                it.systolic.inMillimetersOfMercury.toLong(),
                it.diastolic.inMillimetersOfMercury.toLong(),
            )
        }

    fun screenTime(minutesByDay: Map<LocalDate, Int>): List<ScreenTimeDayDto> =
        minutesByDay.map { (date, minutes) -> ScreenTimeDayDto(date.toString(), minutes.toLong()) }

    /** "+HH:MM" como espera el servidor ("-05:00"); ZoneOffset.id daría "Z" para UTC. */
    fun offsetString(offset: ZoneOffset): String {
        val total = offset.totalSeconds
        val sign = if (total < 0) "-" else "+"
        val abs = kotlin.math.abs(total)
        return "%s%02d:%02d".format(sign, abs / 3600, abs % 3600 / 60)
    }

    fun stageName(stage: Int): String = when (stage) {
        SleepSessionRecord.STAGE_TYPE_AWAKE -> "AWAKE"
        SleepSessionRecord.STAGE_TYPE_SLEEPING -> "SLEEPING"
        SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> "OUT_OF_BED"
        SleepSessionRecord.STAGE_TYPE_LIGHT -> "LIGHT"
        SleepSessionRecord.STAGE_TYPE_DEEP -> "DEEP"
        SleepSessionRecord.STAGE_TYPE_REM -> "REM"
        SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> "AWAKE_IN_BED"
        else -> "UNKNOWN"
    }

    /** Hora UTC entera anterior o igual a [instant]: los cubos de pasos van alineados. */
    fun hourFloor(instant: Instant): Instant = instant.truncatedTo(ChronoUnit.HOURS)
}
