namespace Veiller.Api.Data.Entities;

public enum AlertType
{
    HeartRateHigh,
    HeartRateLow,
    SleepLow,
    NoSync,
    Spo2Low,
    BloodPressureHigh,

    /// <summary>The elder left the usual zone for longer than the rule allows.</summary>
    OutOfZone,

    /// <summary>"Avisar a mis cuidadores": raised by the elder, never by a rule.</summary>
    Manual,
}

/// <summary>How a caregiver should read an alert; derived from its type, not stored.</summary>
public enum AlertSeverity
{
    Info,
    Warning,
    Critical,
}

/// <summary>How an alert was closed: by a caregiver (attended, false alarm) or by the evaluator when the condition ended.</summary>
public enum AlertResolution
{
    Attended,
    FalseAlarm,
    Auto,
}

public static class AlertTypes
{
    /// <summary>Types a circle can configure; <see cref="AlertType.Manual"/> is raised by the elder and has no rule.</summary>
    public static bool HasRule(this AlertType type) => type != AlertType.Manual;

    public static AlertSeverity SeverityOf(this AlertType type) => type switch
    {
        AlertType.HeartRateHigh or AlertType.HeartRateLow or AlertType.Spo2Low or AlertType.BloodPressureHigh or AlertType.Manual => AlertSeverity.Critical,
        AlertType.NoSync or AlertType.OutOfZone => AlertSeverity.Warning,
        _ => AlertSeverity.Info,
    };
}

public enum AlertStatus
{
    New,
    Seen,
    Resolved,
}

/// <summary>
/// One episode of an alert condition in a circle. A condition that stays true does not open a second alert:
/// <see cref="Active"/> stays set until the evaluator observes the condition is over, even if a caregiver resolved the alert earlier.
/// </summary>
public sealed class Alert
{
    public Guid Id { get; init; } = Guid.NewGuid();

    public Guid CircleId { get; init; }

    public AlertType Type { get; init; }

    public AlertStatus Status { get; set; }

    /// <summary>True while the condition that opened the alert has not been seen to end.</summary>
    public bool Active { get; set; } = true;

    public DateTimeOffset OpenedAt { get; init; }

    public DateTimeOffset? ResolvedAt { get; set; }

    /// <summary>The caregiver who resolved it; null while open and for an automatic resolution.</summary>
    public string? ResolvedByUserId { get; set; }

    public AlertResolution? Resolution { get; set; }

    /// <summary>The measure that crossed the threshold: bpm for heart rate, minutes for sleep and for the silence of the watch.</summary>
    public int? Value { get; init; }
}
