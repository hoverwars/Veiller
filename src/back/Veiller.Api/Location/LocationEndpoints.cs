using System.Security.Claims;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;
using Veiller.Api.Alerts;
using Veiller.Api.Auth;
using Veiller.Api.Circles;
using Veiller.Api.Circles.Invitations;
using Veiller.Api.Consents;
using Veiller.Api.Data;
using Veiller.Api.Data.Entities;
using Veiller.Api.Health;
using Veiller.Api.Patients;

namespace Veiller.Api.Location;

public static class LocationEndpoints
{
    private const string ElderOnly = "Only the elder can send their own position or ask for help.";

    public static IEndpointRouteBuilder MapLocationEndpoints(this IEndpointRouteBuilder app)
    {
        app.MapPost("/api/location", UploadAsync)
            .WithTags("Location").RequireAuthorization().RequireRateLimiting(HealthEndpoints.RateLimitPolicy)
            .WithDescription("Uploads up to 100 positions of the signed-in elder. Idempotent by instant. 403 when the location consent is withdrawn.");
        app.MapGet("/api/patients/{circleId:guid}/location", GetAsync).WithTags("Location").RequireAuthorization()
            .WithDescription("Latest position of a patient and its relation to the usual zone. 204 when there is none (or the consent is withdrawn).");
        app.MapPut("/api/circles/{circleId:guid}/zone", SetZoneAsync).WithTags("Location").RequireAuthorization()
            .WithDescription("Sets the usual zone (center + radius 100–5000 m). Admin or data owner only.");
        app.MapDelete("/api/circles/{circleId:guid}/zone", ClearZoneAsync).WithTags("Location").RequireAuthorization()
            .WithDescription("Removes the usual zone: no more out-of-zone alerts. Admin or data owner only.");
        app.MapPost("/api/elder/alert", AskForHelpAsync)
            .WithTags("Location").RequireAuthorization().RequireRateLimiting(HealthEndpoints.RateLimitPolicy)
            .WithDescription("The elder asks their caregivers for help: opens a critical manual alert (one at a time) and notifies them. Optionally stores the current position.");
        return app;
    }

    private static async Task<IResult> UploadAsync(
        UploadLocationRequest? body, ClaimsPrincipal principal, VeillerDbContext db, TimeProvider clock, IOptions<AlertOptions> alertOptions,
        AlertNotifier notifier, CancellationToken ct)
    {
        if (await ElderAccess.RequireElderAsync(principal, db, ct) is not { } elderId) return ElderAccess.Denied(principal, ElderOnly);
        if (body?.Readings is not { Count: > 0 } readings || readings.Count > LocationService.MaxReadingsPerRequest)
            return Results.ValidationProblem(new Dictionary<string, string[]> { ["readings"] = [$"Between 1 and {LocationService.MaxReadingsPerRequest} readings."] });

        var consents = await ConsentService.GetAsync(db, elderId, ct);
        if (!consents.Single(c => c.Type == HealthDataType.Location).Granted)
            return Results.Problem("The location consent is withdrawn.", statusCode: StatusCodes.Status403Forbidden);

        var response = await LocationService.StoreAsync(db, clock, elderId, readings, ct);

        // Same contract as the health sync: the data is committed, an evaluation failure never fails the upload.
        try
        {
            if (await db.Circles.AsNoTracking().SingleOrDefaultAsync(c => c.OwnerUserId == elderId, ct) is { } circle)
                await notifier.NotifyAsync(await AlertEvaluator.EvaluateAsync(db, clock, alertOptions.Value, circle.Id, elderId, ct), ct);
        }
        catch (Exception e) when (e is not OperationCanceledException)
        {
            // Swallowed on purpose: the periodic worker evaluates again.
        }
        return Results.Ok(response);
    }

    private static async Task<IResult> GetAsync(
        Guid circleId, ClaimsPrincipal principal, VeillerDbContext db, TimeProvider clock, IOptions<AlertOptions> options, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return Results.Unauthorized();
        if (await PatientSummaryService.FindFollowedCircleAsync(db, circleId, uid, ct) is not { } circle) return Results.NotFound();

        return await LocationService.LatestAsync(db, clock, options.Value, circle, ct) is { } location ? Results.Ok(location) : Results.NoContent();
    }

    private static async Task<IResult> SetZoneAsync(
        Guid circleId, SetZoneRequest? body, ClaimsPrincipal principal, VeillerDbContext db, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return Results.Unauthorized();
        var actor = await db.FindMembershipAsync(circleId, uid, ct);
        if (actor is null) return Results.NotFound();
        if (!InvitationService.CanReview(actor))
            return Results.Problem("Only the admin or the data owner can change the usual zone.", statusCode: StatusCodes.Status403Forbidden);

        var errors = new Dictionary<string, string[]>();
        if (body?.Latitude is not { } lat || body.Longitude is not { } lon || !Geo.IsValid(lat, lon)) errors["position"] = ["A valid latitude and longitude are required."];
        var radius = body?.RadiusMeters ?? 500;
        if (radius is < Geo.MinZoneRadius or > Geo.MaxZoneRadius) errors["radiusMeters"] = [$"Between {Geo.MinZoneRadius} and {Geo.MaxZoneRadius} meters."];
        var label = body?.Label?.Trim();
        if (label is { Length: > 40 }) errors["label"] = ["At most 40 characters."];
        if (errors.Count > 0) return Results.ValidationProblem(errors);

        var circle = await db.Circles.SingleAsync(c => c.Id == circleId, ct);
        circle.ZoneLatitude = body!.Latitude;
        circle.ZoneLongitude = body.Longitude;
        circle.ZoneRadiusMeters = radius;
        circle.ZoneLabel = string.IsNullOrEmpty(label) ? null : label;
        await db.SaveChangesAsync(ct);
        return Results.Ok(LocationService.ZoneOf(circle));
    }

    private static async Task<IResult> ClearZoneAsync(Guid circleId, ClaimsPrincipal principal, VeillerDbContext db, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return Results.Unauthorized();
        var actor = await db.FindMembershipAsync(circleId, uid, ct);
        if (actor is null) return Results.NotFound();
        if (!InvitationService.CanReview(actor))
            return Results.Problem("Only the admin or the data owner can change the usual zone.", statusCode: StatusCodes.Status403Forbidden);

        var circle = await db.Circles.SingleAsync(c => c.Id == circleId, ct);
        circle.ZoneLatitude = null;
        circle.ZoneLongitude = null;
        circle.ZoneLabel = null;
        await db.SaveChangesAsync(ct);
        return Results.NoContent();
    }

    private static async Task<IResult> AskForHelpAsync(
        ManualAlertRequest? body, ClaimsPrincipal principal, VeillerDbContext db, TimeProvider clock, AlertNotifier notifier, CancellationToken ct)
    {
        if (await ElderAccess.RequireElderAsync(principal, db, ct) is not { } elderId) return ElderAccess.Denied(principal, ElderOnly);
        if (await db.Circles.AsNoTracking().SingleOrDefaultAsync(c => c.OwnerUserId == elderId, ct) is not { } circle) return Results.NotFound();

        var now = clock.GetUtcNow();
        if (body is { Latitude: { } lat, Longitude: { } lon } && Geo.IsValid(lat, lon))
        {
            var consents = await ConsentService.GetAsync(db, elderId, ct);
            if (consents.Single(c => c.Type == HealthDataType.Location).Granted)
                await LocationService.StoreAsync(db, clock, elderId, [new LocationPointRequest(now, lat, lon, body.AccuracyMeters)], ct);
        }

        // One open call for help at a time: pressing the button twice must not flood the caregivers.
        var open = await db.Alerts.AsNoTracking().FirstOrDefaultAsync(a => a.CircleId == circle.Id && a.Type == AlertType.Manual && a.Active, ct);
        if (open is not null) return Results.Ok(new { alertId = open.Id, created = false });

        var alert = new Alert { CircleId = circle.Id, Type = AlertType.Manual, Status = AlertStatus.New, OpenedAt = now };
        db.Alerts.Add(alert);
        try
        {
            await db.SaveChangesAsync(ct);
        }
        catch (DbUpdateException)
        {
            // A concurrent press opened it first.
            db.ChangeTracker.Clear();
            var winner = await db.Alerts.AsNoTracking().FirstAsync(a => a.CircleId == circle.Id && a.Type == AlertType.Manual && a.Active, ct);
            return Results.Ok(new { alertId = winner.Id, created = false });
        }
        await notifier.NotifyAsync([alert], ct);
        return Results.Ok(new { alertId = alert.Id, created = true });
    }
}
