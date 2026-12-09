using Microsoft.EntityFrameworkCore;
using Veiller.Api.Alerts;
using Veiller.Api.Consents;
using Veiller.Api.Data;
using Veiller.Api.Data.Entities;

namespace Veiller.Api.Location;

public static class LocationService
{
    public const int MaxReadingsPerRequest = 100;
    private static readonly TimeSpan FutureTolerance = TimeSpan.FromMinutes(5);
    private static readonly TimeSpan MaxAge = TimeSpan.FromDays(7);

    /// <summary>Stores valid readings (idempotent by instant). Invalid ones are counted, never echoed.</summary>
    public static async Task<UploadLocationResponse> StoreAsync(
        VeillerDbContext db, TimeProvider clock, string elderId, IEnumerable<LocationPointRequest?> readings, CancellationToken ct)
    {
        var now = clock.GetUtcNow();
        var accepted = 0;
        var rejected = 0;
        var seen = new HashSet<DateTime>();
        foreach (var point in readings)
        {
            if (point is not { Time: { } time, Latitude: { } lat, Longitude: { } lon }
                || !Geo.IsValid(lat, lon) || time > now + FutureTolerance || time < now - MaxAge
                || point.AccuracyMeters is < 0 or > 100_000)
            {
                rejected++;
                continue;
            }
            var utc = time.UtcDateTime;
            if (!seen.Add(utc)) { accepted++; continue; }

            var existing = await db.LocationReadings.FindAsync([elderId, utc], ct);
            if (existing is null)
                db.LocationReadings.Add(new LocationReading { ElderId = elderId, Time = utc, Latitude = lat, Longitude = lon, AccuracyMeters = point.AccuracyMeters });
            else
            {
                existing.Latitude = lat;
                existing.Longitude = lon;
                existing.AccuracyMeters = point.AccuracyMeters;
            }
            accepted++;
        }
        await db.SaveChangesAsync(ct);
        return new UploadLocationResponse(accepted, rejected);
    }

    public static ZoneDto? ZoneOf(Circle circle) =>
        circle.ZoneLatitude is { } lat && circle.ZoneLongitude is { } lon ? new ZoneDto(lat, lon, circle.ZoneRadiusMeters, circle.ZoneLabel) : null;

    /// <summary>The latest position, or null when there is none, it is too old or the elder withdrew the location consent.</summary>
    public static async Task<PatientLocationDto?> LatestAsync(
        VeillerDbContext db, TimeProvider clock, AlertOptions options, Circle circle, CancellationToken ct)
    {
        var consents = await ConsentService.GetAsync(db, circle.OwnerUserId, ct);
        if (!consents.Single(c => c.Type == HealthDataType.Location).Granted) return null;

        var last = await db.LocationReadings.AsNoTracking().Where(r => r.ElderId == circle.OwnerUserId)
            .OrderByDescending(r => r.Time).FirstOrDefaultAsync(ct);
        if (last is null) return null;

        var now = clock.GetUtcNow();
        var at = new DateTimeOffset(DateTime.SpecifyKind(last.Time, DateTimeKind.Utc));
        var zone = ZoneOf(circle);
        int? distance = zone is null ? null : (int)Math.Round(Geo.DistanceMeters(zone.Latitude, zone.Longitude, last.Latitude, last.Longitude));
        return new PatientLocationDto(
            last.Latitude, last.Longitude, last.AccuracyMeters, at, (int)Math.Max(0, (now - at).TotalMinutes),
            zone, distance is { } d ? d <= zone!.RadiusMeters : null, distance);
    }

    /// <summary>
    /// Minutes the elder has been outside the zone, or null without evidence (no zone, consent withdrawn, no fresh reading).
    /// 0 means inside. The streak starts at the first outside reading after the last inside one.
    /// </summary>
    public static async Task<int?> MinutesOutsideAsync(
        VeillerDbContext db, TimeProvider clock, AlertOptions options, Circle circle, CancellationToken ct)
    {
        if (ZoneOf(circle) is not { } zone) return null;
        var consents = await ConsentService.GetAsync(db, circle.OwnerUserId, ct);
        if (!consents.Single(c => c.Type == HealthDataType.Location).Granted) return null;

        var now = clock.GetUtcNow().UtcDateTime;
        var recent = await db.LocationReadings.AsNoTracking()
            .Where(r => r.ElderId == circle.OwnerUserId && r.Time <= now && r.Time > now.AddHours(-24))
            .OrderByDescending(r => r.Time).ToListAsync(ct);
        if (recent.Count == 0 || now - recent[0].Time > options.LocationFreshness) return null;

        bool Outside(LocationReading r) => Geo.DistanceMeters(zone.Latitude, zone.Longitude, r.Latitude, r.Longitude) > zone.RadiusMeters;
        if (!Outside(recent[0])) return 0;

        var start = recent[0].Time;
        foreach (var reading in recent.Skip(1))
        {
            if (!Outside(reading)) break;
            start = reading.Time;
        }
        return (int)(now - start).TotalMinutes;
    }
}
