namespace Veiller.Api.Data.Entities;

/// <summary>One position of the elder's phone, keyed by its instant: the same instant sent twice is one reading.</summary>
public sealed class LocationReading
{
    public required string ElderId { get; init; }

    public DateTime Time { get; init; }

    public double Latitude { get; set; }

    public double Longitude { get; set; }

    /// <summary>Horizontal accuracy radius in meters, when the phone reports it.</summary>
    public int? AccuracyMeters { get; set; }
}
