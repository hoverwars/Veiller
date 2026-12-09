namespace Veiller.Api.Data.Entities;

/// <summary>One blood oxygen reading (percent), keyed by its instant: the same instant sent twice is one reading.</summary>
public sealed class Spo2Sample
{
    public required string ElderId { get; init; }

    public DateTime Time { get; init; }

    public int Percent { get; set; }
}

/// <summary>One blood pressure reading in mmHg, keyed by its instant.</summary>
public sealed class BloodPressureSample
{
    public required string ElderId { get; init; }

    public DateTime Time { get; init; }

    public int Systolic { get; set; }

    public int Diastolic { get; set; }
}

/// <summary>Phone screen time of one local calendar day. The elder's phone sends the running total, the last value wins.</summary>
public sealed class ScreenTimeDay
{
    public required string ElderId { get; init; }

    public DateOnly Date { get; init; }

    public int Minutes { get; set; }

    public DateTime UpdatedAt { get; set; }
}
