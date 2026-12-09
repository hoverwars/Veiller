using System.ComponentModel.DataAnnotations;

namespace Veiller.Api.Health;

/// <summary>Limits of <c>POST /api/health/sync</c>: server configuration (section <c>HealthSync</c>), not constants.</summary>
public sealed class HealthSyncOptions
{
    public const string SectionName = "HealthSync";

    /// <summary>Heart rate samples + steps buckets + sleep sessions + deleted ids in one request. Records and stages do not count.</summary>
    [Range(1, 1_000_000)]
    public int MaxItemsPerRequest { get; set; } = 5000;

    /// <summary>Request body size in bytes.</summary>
    [Range(1, 64 * 1024 * 1024)]
    public long MaxBodyBytes { get; set; } = 1024 * 1024;

    /// <summary>How far past server time a timestamp may be (phones have imperfect clocks).</summary>
    public TimeSpan FutureTolerance { get; set; } = TimeSpan.FromMinutes(5);

    /// <summary>A heart rate record with more samples than this is rejected as an item (TOO_MANY_SAMPLES) instead of blocking the sync with a permanent 413.</summary>
    [Range(1, 1_000_000)]
    public int MaxSamplesPerRecord { get; set; } = 5000;

    /// <summary>How far back a timestamp may be. The client reads at most 30 days of history, so older data is a client bug.</summary>
    public TimeSpan MaxAge { get; set; } = TimeSpan.FromDays(35);

    /// <summary>How recent <c>watchLastSeenAt</c> must be for the elder home to show the watch as connected.</summary>
    public TimeSpan WatchConnectedWindow { get; set; } = TimeSpan.FromHours(6);
}

/// <summary>Field limits that are part of the storage schema, hence of the contract.</summary>
public static class HealthLimits
{
    public const int MaxIdLength = 128;
    public const int MaxOriginLength = 255;
    public const int MinBpm = 1;
    public const int MaxBpm = 300;

    /// <summary>Health Connect accepts at most 1 000 000 steps in one record.</summary>
    public const long MaxStepsPerHour = 1_000_000;

    public const int MinSpo2 = 1;
    public const int MaxSpo2 = 100;
    public const int MinSystolic = 40;
    public const int MaxSystolic = 300;
    public const int MinDiastolic = 20;
    public const int MaxDiastolic = 200;
    public const int MaxScreenMinutesPerDay = 24 * 60;
}

public static class HealthServiceCollectionExtensions
{
    public static IServiceCollection AddHealthSync(this IServiceCollection services)
    {
        services.AddOptions<HealthSyncOptions>()
            .BindConfiguration(HealthSyncOptions.SectionName)
            .ValidateDataAnnotations()
            .ValidateOnStart();
        return services;
    }
}
