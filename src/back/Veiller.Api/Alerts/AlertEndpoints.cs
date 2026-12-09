using System.Security.Claims;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;
using Veiller.Api.Auth;
using Veiller.Api.Circles;
using Veiller.Api.Circles.Invitations;
using Veiller.Api.Data;
using Veiller.Api.Data.Entities;

namespace Veiller.Api.Alerts;

public static class AlertEndpoints
{
    public static IEndpointRouteBuilder MapAlertEndpoints(this IEndpointRouteBuilder app)
    {
        app.MapGet("/api/alerts", ListAllAsync).WithTags("Alerts").RequireAuthorization()
            .WithDescription("Alerts of every circle the caller follows as a caregiver, newest first. Optional `status` (new, seen, resolved, open), `severity` (info, warning, critical), `circleId` and `limit` (1-200, default 50).");

        var group = app.MapGroup("/api/circles/{id:guid}").WithTags("Alerts").RequireAuthorization();
        group.MapGet("/alerts/{alertId:guid}", GetAsync)
            .WithDescription("One alert with who it is about, who was notified and how it ended. Caregivers of the circle only; 404 otherwise.");

        group.MapGet("/alerts", ListAsync)
            .WithDescription("Alerts of a circle, newest first. Optional `status` (new, seen, resolved, open), `severity` and `limit` (1-200, default 50). Caregivers of the circle only; 404 otherwise.");
        group.MapPost("/alerts/{alertId:guid}/seen", MarkSeenAsync)
            .WithDescription("Marks an alert as seen. Idempotent. Caregivers of the circle only.");
        group.MapPost("/alerts/{alertId:guid}/resolve", ResolveAsync)
            .WithDescription("Resolves an alert; body `{ \"resolution\": \"attended\" | \"falseAlarm\" }` is optional (default attended). Idempotent: the first resolution wins. A condition that is still true does not reopen it. Caregivers of the circle only.");
        group.MapGet("/alert-rules", GetRulesAsync)
            .WithDescription("Effective alert rules of the circle (defaults and overrides). Any member.");
        group.MapPut("/alert-rules", SaveRulesAsync)
            .WithDescription("Changes alert rules (enabled, threshold). Types not in the body are unchanged. Admin or data owner only.");

        return app;
    }

    /// <summary>The caller's membership when they follow the circle as a caregiver; the data owner does not read the alerts about themselves.</summary>
    private static async Task<CircleMember?> FindCaregiverAsync(ClaimsPrincipal principal, Guid circleId, VeillerDbContext db, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return null;
        var membership = await db.FindMembershipAsync(circleId, uid, ct);
        return membership is { Role: not MemberRole.DataOwner } ? membership : null;
    }

    /// <summary>Parses the common list filters; the errors are field errors (400).</summary>
    private static (AlertService.AlertFilter? Filter, int Limit, IResult? Error) ParseFilter(string? status, string? severity, int? limit)
    {
        var errors = new Dictionary<string, string[]>();
        AlertStatus? parsedStatus = null;
        var open = false;
        if (status is not null)
        {
            if (status.Equals("open", StringComparison.OrdinalIgnoreCase)) open = true;
            else if (Enum.TryParse<AlertStatus>(status, ignoreCase: true, out var s) && Enum.IsDefined(s)) parsedStatus = s;
            else errors["status"] = ["Must be one of: new, seen, resolved, open."];
        }
        AlertSeverity? parsedSeverity = null;
        if (severity is not null)
        {
            if (Enum.TryParse<AlertSeverity>(severity, ignoreCase: true, out var v) && Enum.IsDefined(v)) parsedSeverity = v;
            else errors["severity"] = ["Must be one of: info, warning, critical."];
        }
        if (limit is < 1 or > AlertService.MaxPageSize) errors["limit"] = [$"Must be between 1 and {AlertService.MaxPageSize}."];
        if (errors.Count > 0) return (null, 0, Results.ValidationProblem(errors));
        return (new AlertService.AlertFilter(parsedStatus, open, parsedSeverity), limit ?? AlertService.DefaultPageSize, null);
    }

    private static async Task<IResult> ListAsync(
        Guid id, string? status, string? severity, int? limit, ClaimsPrincipal principal, VeillerDbContext db, CancellationToken ct)
    {
        if (principal.Uid() is null) return Results.Unauthorized();
        var (filter, pageSize, error) = ParseFilter(status, severity, limit);
        if (error is not null) return error;

        if (await FindCaregiverAsync(principal, id, db, ct) is null) return Results.NotFound();
        return Results.Ok(await AlertService.ListAsync(db, id, filter!, pageSize, ct));
    }

    private static async Task<IResult> ListAllAsync(
        string? status, string? severity, Guid? circleId, int? limit, ClaimsPrincipal principal, VeillerDbContext db, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return Results.Unauthorized();
        var (filter, pageSize, error) = ParseFilter(status, severity, limit);
        if (error is not null) return error;

        var followed = await db.CircleMembers.AsNoTracking()
            .Where(m => m.UserId == uid && m.Role != MemberRole.DataOwner).Select(m => m.CircleId).ToListAsync(ct);
        // A circle the caller does not follow is simply not there, as for every other endpoint (no 403).
        if (circleId is { } only) followed = followed.Where(c => c == only).ToList();
        return Results.Ok(await AlertService.ListForCirclesAsync(db, followed, filter!, pageSize, ct));
    }

    private static async Task<IResult> GetAsync(Guid id, Guid alertId, ClaimsPrincipal principal, VeillerDbContext db, CancellationToken ct)
    {
        if (principal.Uid() is null) return Results.Unauthorized();
        if (await FindCaregiverAsync(principal, id, db, ct) is null) return Results.NotFound();
        return await AlertService.GetAsync(db, id, alertId, ct) is { } alert ? Results.Ok(alert) : Results.NotFound();
    }

    private static async Task<IResult> MarkSeenAsync(
        Guid id, Guid alertId, ClaimsPrincipal principal, VeillerDbContext db, CancellationToken ct)
    {
        if (principal.Uid() is null) return Results.Unauthorized();
        if (await FindCaregiverAsync(principal, id, db, ct) is null) return Results.NotFound();
        return await AlertService.MarkSeenAsync(db, id, alertId, ct) == AlertChange.Done ? Results.NoContent() : Results.NotFound();
    }

    private static async Task<IResult> ResolveAsync(
        Guid id, Guid alertId, ResolveAlertRequest? body, ClaimsPrincipal principal, VeillerDbContext db, TimeProvider clock, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return Results.Unauthorized();
        var resolution = AlertResolution.Attended;
        if (!string.IsNullOrWhiteSpace(body?.Resolution))
        {
            if (body.Resolution.Equals("attended", StringComparison.OrdinalIgnoreCase)) resolution = AlertResolution.Attended;
            else if (body.Resolution.Equals("falseAlarm", StringComparison.OrdinalIgnoreCase)) resolution = AlertResolution.FalseAlarm;
            else return Results.ValidationProblem(new Dictionary<string, string[]> { ["resolution"] = ["Must be attended or falseAlarm."] });
        }

        if (await FindCaregiverAsync(principal, id, db, ct) is null) return Results.NotFound();
        return await AlertService.ResolveAsync(db, clock, id, alertId, uid, resolution, ct) == AlertChange.Done ? Results.NoContent() : Results.NotFound();
    }

    private static async Task<IResult> GetRulesAsync(
        Guid id, ClaimsPrincipal principal, VeillerDbContext db, IOptions<AlertOptions> options, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return Results.Unauthorized();
        if (await db.FindMembershipAsync(id, uid, ct) is null) return Results.NotFound();

        var rules = await AlertService.GetRulesAsync(db, options.Value, id, ct);
        return Results.Ok(new AlertRulesDto(rules.ToDtos()));
    }

    private static async Task<IResult> SaveRulesAsync(
        Guid id, SaveAlertRulesRequest? body, ClaimsPrincipal principal, VeillerDbContext db, IOptions<AlertOptions> options, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return Results.Unauthorized();
        var actor = await db.FindMembershipAsync(id, uid, ct);
        if (actor is null) return Results.NotFound();
        if (!InvitationService.CanReview(actor))
            return Results.Problem("Only the admin or the data owner can change the alert rules.", statusCode: StatusCodes.Status403Forbidden);

        var errors = AlertRuleSet.Validate(body);
        if (errors.Count > 0) return Results.ValidationProblem(errors);

        var changes = body!.Rules!.Select(r => (r!.Type!.Value, r.Enabled!.Value, r.Threshold!.Value)).ToList();
        var current = await AlertService.GetRulesAsync(db, options.Value, id, ct);
        if (!current.With(changes).HeartRateBoundsAreConsistent)
            return Results.ValidationProblem(new Dictionary<string, string[]> { ["rules"] = ["The high heart rate threshold must be above the low one."] });

        await AlertService.SaveRulesAsync(db, id, changes, ct);
        return Results.Ok(new AlertRulesDto((await AlertService.GetRulesAsync(db, options.Value, id, ct)).ToDtos()));
    }
}
