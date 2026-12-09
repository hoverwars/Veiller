using Microsoft.EntityFrameworkCore;
using Veiller.Api.Consents;
using Veiller.Api.Data;

namespace Veiller.Api.Patients;

public enum InsightKind
{
    RestingHeartRate,
    Sleep,
    ScreenTime,
}

/// <summary>How today differs from the patient's own usual: <c>Delta</c> in percent (heart rate, screen time) or minutes (sleep); negative is lower.</summary>
public sealed record InsightDto(InsightKind Kind, int Delta, string Unit);

/// <summary>"Análisis del día": today against the previous seven days of the same patient. Only notable differences are reported.</summary>
public static class DailyInsights
{
    private const int BaselineDays = 7;
    private const int MinBaselineDays = 3;
    private const int MinHeartRatePercent = 5;
    private const int MinSleepMinutes = 20;
    private const int MinScreenTimePercent = 15;

    /// <summary>Signed percent change from <paramref name="baseline"/> to <paramref name="today"/>, rounded; null without a usable baseline.</summary>
    public static int? PercentChange(double today, double baseline) =>
        baseline <= 0 ? null : (int)Math.Round((today - baseline) / baseline * 100);

    public static async Task<List<InsightDto>> BuildAsync(VeillerDbContext db, TimeProvider clock, string elderId, CancellationToken ct)
    {
        var now = clock.GetUtcNow().UtcDateTime;
        var consents = await ConsentService.GetAsync(db, elderId, ct);
        bool Granted(HealthDataType type) => consents.Single(c => c.Type == type).Granted;
        var insights = new List<InsightDto>();

        if (Granted(HealthDataType.HeartRate) && await HeartRateAsync(db, elderId, now, ct) is { } heart) insights.Add(heart);
        if (Granted(HealthDataType.Sleep) && await SleepAsync(db, elderId, now, ct) is { } sleep) insights.Add(sleep);
        if (Granted(HealthDataType.ScreenTime) && await ScreenTimeAsync(db, elderId, now, ct) is { } screen) insights.Add(screen);
        return insights;
    }

    private static async Task<InsightDto?> HeartRateAsync(VeillerDbContext db, string elderId, DateTime now, CancellationToken ct)
    {
        var from = now.AddDays(-(BaselineDays + 1));
        var samples = await db.HeartRateSamples.AsNoTracking()
            .Where(s => s.ElderId == elderId && s.Time > from && s.Time <= now)
            .Select(s => new { s.Time, s.Bpm }).ToListAsync(ct);

        // Day 0 is the last 24 hours; days 1..7 are the 24-hour windows before it.
        var perDay = Enumerable.Range(0, BaselineDays + 1)
            .Select(d => PatientMetrics.RestingHeartRate(
                samples.Where(s => s.Time > now.AddDays(-(d + 1)) && s.Time <= now.AddDays(-d)).Select(s => (s.Time, s.Bpm))))
            .ToList();
        if (perDay[0] is not { } today) return null;
        var baseline = perDay.Skip(1).Where(v => v is not null).Select(v => (double)v!.Value).ToList();
        if (baseline.Count < MinBaselineDays) return null;

        return PercentChange(today, baseline.Average()) is { } pct && Math.Abs(pct) >= MinHeartRatePercent
            ? new InsightDto(InsightKind.RestingHeartRate, pct, "percent")
            : null;
    }

    private static async Task<InsightDto?> SleepAsync(VeillerDbContext db, string elderId, DateTime now, CancellationToken ct)
    {
        var sessions = await db.SleepSessions.AsNoTracking().Include(s => s.Stages)
            .Where(s => s.ElderId == elderId && s.End > now.AddDays(-(BaselineDays + 1)) && s.End <= now).ToListAsync(ct);
        if (sessions.Count == 0) return null;

        var nights = sessions.GroupBy(s => PatientMetrics.LocalDayOf(s, TimeSpan.Zero))
            .OrderByDescending(g => g.Key)
            .Select(g => (Day: g.Key, Minutes: g.Sum(PatientMetrics.AsleepMinutes), LastEnd: g.Max(s => s.End)))
            .ToList();
        var last = nights[0];
        // Only "last night" counts as today's analysis: a night that ended more than a day ago is old news.
        if (now - last.LastEnd > TimeSpan.FromHours(24)) return null;
        var earlier = nights.Skip(1).Select(n => n.Minutes).ToList();
        if (earlier.Count < MinBaselineDays) return null;

        var delta = (int)Math.Round(last.Minutes - earlier.Average());
        return Math.Abs(delta) >= MinSleepMinutes ? new InsightDto(InsightKind.Sleep, delta, "minutes") : null;
    }

    private static async Task<InsightDto?> ScreenTimeAsync(VeillerDbContext db, string elderId, DateTime now, CancellationToken ct)
    {
        var today = DateOnly.FromDateTime(now);
        var days = await db.ScreenTimeDays.AsNoTracking()
            .Where(d => d.ElderId == elderId && d.Date >= today.AddDays(-BaselineDays) && d.Date <= today).ToListAsync(ct);
        if (days.FirstOrDefault(d => d.Date == today) is not { } current) return null;
        var baseline = days.Where(d => d.Date < today).Select(d => (double)d.Minutes).ToList();
        if (baseline.Count < MinBaselineDays) return null;

        return PercentChange(current.Minutes, baseline.Average()) is { } pct && Math.Abs(pct) >= MinScreenTimePercent
            ? new InsightDto(InsightKind.ScreenTime, pct, "percent")
            : null;
    }
}
