namespace Veiller.Api.Location;

public sealed record LocationPointRequest(DateTimeOffset? Time, double? Latitude, double? Longitude, int? AccuracyMeters);

public sealed record UploadLocationRequest(List<LocationPointRequest?>? Readings);

public sealed record UploadLocationResponse(int Accepted, int Rejected);

public sealed record ZoneDto(double Latitude, double Longitude, int RadiusMeters, string? Label);

/// <summary>Latest known position of a patient and how it relates to the usual zone.</summary>
public sealed record PatientLocationDto(
    double Latitude, double Longitude, int? AccuracyMeters, DateTimeOffset RecordedAt, int AgeMinutes,
    ZoneDto? Zone, bool? InsideZone, int? DistanceFromZoneMeters);

public sealed record SetZoneRequest(double? Latitude, double? Longitude, int? RadiusMeters, string? Label);

public sealed record ManualAlertRequest(double? Latitude, double? Longitude, int? AccuracyMeters);
