using Microsoft.EntityFrameworkCore;
using System.Text.Json;
using Veiller.Api.Consents;
using Veiller.Api.Data.Entities;
using Veiller.Api.Patients;

namespace Veiller.Api.Tests.Patients;

public sealed class DailyInsightsTests : PatientApiTestBase
{
    [Theory]
    [InlineData(72, 60, 20)]
    [InlineData(54, 60, -10)]
    [InlineData(60, 60, 0)]
    public void Percent_change_is_signed_and_rounded(double today, double baseline, int expected) =>
        Assert.Equal(expected, DailyInsights.PercentChange(today, baseline));

    [Fact]
    public void Without_a_baseline_there_is_no_percent() => Assert.Null(DailyInsights.PercentChange(70, 0));

    private async Task<JsonElement> InsightsAsync(Guid circle) =>
        (await GetOkAsync($"/api/patients/{circle}", Caregiver)).GetProperty("insights");

    private async Task SeedHeartRateDaysAsync(int baselineDays, long baseline, long today)
    {
        for (var d = 1; d <= baselineDays; d++) await SyncHeartRateAsync("elder-1", $"base-{d}", Now.AddDays(-d).AddHours(-1), baseline, baseline, baseline, baseline);
        await SyncHeartRateAsync("elder-1", "today", Now.AddHours(-2), today, today, today, today);
    }

    [Fact]
    public async Task A_resting_heart_rate_above_the_usual_is_reported_in_percent()
    {
        var circle = await SeedCircleAsync("elder-1", Caregiver);
        await SeedHeartRateDaysAsync(4, 60, 72);

        var insight = Assert.Single((await InsightsAsync(circle)).EnumerateArray());

        Assert.Equal("RestingHeartRate", insight.GetProperty("kind").GetString());
        Assert.Equal(20, insight.GetProperty("delta").GetInt32());
        Assert.Equal("percent", insight.GetProperty("unit").GetString());
    }

    [Fact]
    public async Task A_small_difference_is_not_news()
    {
        var circle = await SeedCircleAsync("elder-1", Caregiver);
        await SeedHeartRateDaysAsync(4, 60, 61);

        Assert.Empty((await InsightsAsync(circle)).EnumerateArray());
    }

    [Fact]
    public async Task Too_little_history_gives_no_comparison()
    {
        var circle = await SeedCircleAsync("elder-1", Caregiver);
        await SeedHeartRateDaysAsync(2, 60, 90);

        Assert.Empty((await InsightsAsync(circle)).EnumerateArray());
    }

    [Fact]
    public async Task Screen_time_lower_than_usual_is_reported()
    {
        var circle = await SeedCircleAsync("elder-1", Caregiver);
        using (var _ = Factory.CreateDbScope(out var db))
        {
            var today = DateOnly.FromDateTime(DateTime.UtcNow);
            for (var d = 1; d <= 5; d++) db.ScreenTimeDays.Add(new ScreenTimeDay { ElderId = "elder-1", Date = today.AddDays(-d), Minutes = 200, UpdatedAt = DateTime.UtcNow });
            db.ScreenTimeDays.Add(new ScreenTimeDay { ElderId = "elder-1", Date = today, Minutes = 100, UpdatedAt = DateTime.UtcNow });
            await db.SaveChangesAsync(Ct);
        }

        var insight = Assert.Single((await InsightsAsync(circle)).EnumerateArray());

        Assert.Equal("ScreenTime", insight.GetProperty("kind").GetString());
        Assert.Equal(-50, insight.GetProperty("delta").GetInt32());
    }

    [Fact]
    public async Task A_withdrawn_consent_removes_that_insight()
    {
        var circle = await SeedCircleAsync("elder-1", Caregiver);
        await SeedHeartRateDaysAsync(4, 60, 72);
        await RevokeConsentAsync("elder-1", HealthDataType.HeartRate);

        Assert.Empty((await InsightsAsync(circle)).EnumerateArray());
    }

    [Fact]
    public async Task The_list_endpoint_does_not_compute_insights()
    {
        await SeedCircleAsync("elder-1", Caregiver);

        var list = await GetOkAsync("/api/patients", Caregiver);

        Assert.True(IsNull(list[0], "insights"));
    }
}
