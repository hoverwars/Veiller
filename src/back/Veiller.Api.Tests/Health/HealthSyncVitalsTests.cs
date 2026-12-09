using System.Net;
using Microsoft.EntityFrameworkCore;
using Veiller.Api.Consents;
using Veiller.Api.Tests.Patients;

namespace Veiller.Api.Tests.Health;

/// <summary>Schema version 2: blood oxygen, blood pressure and screen time, stored and read back by the caregiver.</summary>
public sealed class HealthSyncVitalsTests : PatientApiTestBase
{
    private static Dictionary<string, object?> V2(object[]? spo2 = null, object[]? pressure = null, object[]? screen = null, int version = 2)
    {
        var body = Body();
        body["schemaVersion"] = version;
        if (spo2 is not null) body["spo2Samples"] = spo2;
        if (pressure is not null) body["bloodPressureSamples"] = pressure;
        if (screen is not null) body["screenTimeDays"] = screen;
        return body;
    }

    private static object Spo2(DateTimeOffset time, long percent) => new { time, percent };

    private static object Pressure(DateTimeOffset time, long systolic, long diastolic) => new { time, systolic, diastolic };

    private static object Screen(string date, long minutes) => new { date, minutes };

    [Fact]
    public async Task Schema_version_3_is_refused()
    {
        await SeedUserAsync(Elder);
        Assert.Equal(HttpStatusCode.BadRequest, (await SyncAsync(Elder, V2(version: 3))).StatusCode);
    }

    [Fact]
    public async Task Version_1_clients_still_work()
    {
        await SeedUserAsync(Elder);
        var response = await SyncOkAsync(Elder, Body(steps: [Hour(T0, 10)]));
        Assert.Equal(1, Accepted(response, "stepsHourly"));
        Assert.Equal(0, Accepted(response, "spo2Samples"));
    }

    [Fact]
    public async Task Valid_readings_are_stored_and_replays_do_not_duplicate()
    {
        await SeedUserAsync(Elder);
        var today = DateTime.UtcNow.ToString("yyyy-MM-dd");
        var body = V2(
            spo2: [Spo2(T0, 96), Spo2(T0.AddMinutes(5), 94)],
            pressure: [Pressure(T0, 120, 80)],
            screen: [Screen(today, 95)]);

        var first = await SyncOkAsync(Elder, body);
        await SyncOkAsync(Elder, body);

        Assert.Equal(2, Accepted(first, "spo2Samples"));
        Assert.Equal(1, Accepted(first, "bloodPressureSamples"));
        Assert.Equal(1, Accepted(first, "screenTimeDays"));
        using var _ = Factory.CreateDbScope(out var db);
        Assert.Equal(2, await db.Spo2Samples.CountAsync(Ct));
        Assert.Equal(1, await db.BloodPressureSamples.CountAsync(Ct));
        Assert.Equal(1, await db.ScreenTimeDays.CountAsync(Ct));
    }

    [Fact]
    public async Task The_last_value_wins_for_the_same_instant_and_the_same_day()
    {
        await SeedUserAsync(Elder);
        var today = DateTime.UtcNow.ToString("yyyy-MM-dd");
        await SyncOkAsync(Elder, V2(spo2: [Spo2(T0, 90)], screen: [Screen(today, 10)]));
        await SyncOkAsync(Elder, V2(spo2: [Spo2(T0, 97)], screen: [Screen(today, 25)]));

        using var _ = Factory.CreateDbScope(out var db);
        Assert.Equal(97, (await db.Spo2Samples.SingleAsync(Ct)).Percent);
        Assert.Equal(25, (await db.ScreenTimeDays.SingleAsync(Ct)).Minutes);
    }

    [Fact]
    public async Task Bad_items_are_rejected_with_a_position_and_a_reason_and_good_ones_are_kept()
    {
        await SeedUserAsync(Elder);
        var response = await SyncOkAsync(Elder, V2(
            spo2: [Spo2(T0, 96), Spo2(T0.AddMinutes(1), 150), With(Spo2(T0, 1), "time", null)],
            pressure: [Pressure(T0, 80, 120), Pressure(T0.AddMinutes(1), 118, 79), Pressure(DateTimeOffset.UtcNow.AddDays(2), 120, 80)],
            screen: [Screen("2026-13-40", 10), Screen(DateTime.UtcNow.ToString("yyyy-MM-dd"), 2000), Screen(DateTime.UtcNow.AddDays(10).ToString("yyyy-MM-dd"), 5)]));

        Assert.Equal(1, Accepted(response, "spo2Samples"));
        Assert.Equal("VALUE_OUT_OF_RANGE", ReasonAt(response, "spo2Samples", 0));
        Assert.Equal("MISSING_FIELD", ReasonAt(response, "spo2Samples", 1));
        Assert.Equal(1, Accepted(response, "bloodPressureSamples"));
        Assert.Equal("VALUE_OUT_OF_RANGE", ReasonAt(response, "bloodPressureSamples", 0));
        Assert.Equal("TIME_IN_FUTURE", ReasonAt(response, "bloodPressureSamples", 1));
        Assert.Equal("INVALID_FORMAT", ReasonAt(response, "screenTimeDays", 0));
        Assert.Equal("VALUE_OUT_OF_RANGE", ReasonAt(response, "screenTimeDays", 1));
        Assert.Equal("TIME_IN_FUTURE", ReasonAt(response, "screenTimeDays", 2));
    }

    [Fact]
    public async Task The_caregiver_sees_the_latest_readings_in_the_summary()
    {
        var circle = await SeedCircleAsync("elder-1", Caregiver);
        await SyncOkAsync("elder-1", V2(
            spo2: [Spo2(Now.AddHours(-3), 91), Spo2(Now.AddMinutes(-20), 96)],
            pressure: [Pressure(Now.AddMinutes(-30), 128, 84)]));

        var summary = await GetOkAsync($"/api/patients/{circle}", Caregiver);

        Assert.Equal(96, summary.GetProperty("spo2Percent").GetInt32());
        Assert.Equal("128/84", summary.GetProperty("bloodPressure").GetString());
    }

    [Fact]
    public async Task A_withdrawn_consent_hides_the_reading()
    {
        var circle = await SeedCircleAsync("elder-1", Caregiver);
        await SyncOkAsync("elder-1", V2(spo2: [Spo2(Now.AddMinutes(-20), 96)], pressure: [Pressure(Now.AddMinutes(-30), 128, 84)]));
        await RevokeConsentAsync("elder-1", HealthDataType.Spo2);
        await RevokeConsentAsync("elder-1", HealthDataType.BloodPressure);

        var summary = await GetOkAsync($"/api/patients/{circle}", Caregiver);

        Assert.True(IsNull(summary, "spo2Percent"));
        Assert.True(IsNull(summary, "bloodPressure"));
    }

    [Fact]
    public async Task A_reading_older_than_a_day_is_not_current()
    {
        var circle = await SeedCircleAsync("elder-1", Caregiver);
        await SyncOkAsync("elder-1", V2(spo2: [Spo2(Now.AddHours(-30), 96)]));

        Assert.True(IsNull(await GetOkAsync($"/api/patients/{circle}", Caregiver), "spo2Percent"));
    }
}
