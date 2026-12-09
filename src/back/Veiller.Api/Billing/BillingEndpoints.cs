using System.Security.Claims;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;
using Veiller.Api.Auth;
using Veiller.Api.Circles;
using Veiller.Api.Data;
using Veiller.Api.Data.Entities;

namespace Veiller.Api.Billing;

public sealed record SubscribeRequest(string? PurchaseToken);

public sealed record KeepMembersRequest(List<string>? UserIds);

/// <summary><c>RemovedMembers</c> lists the caregivers who left the circle because of a downgrade (empty otherwise).</summary>
public sealed record PlanChangeDto(Guid CircleId, PlanTier Plan, IReadOnlyList<CircleMemberDto> RemovedMembers, DateTimeOffset? GraceUntil = null);

public static class BillingEndpoints
{
    public static IEndpointRouteBuilder MapBillingEndpoints(this IEndpointRouteBuilder app)
    {
        var group = app.MapGroup("/api/circles/{id:guid}/plan").WithTags("Plan").RequireAuthorization();

        group.MapPost("/subscribe", SubscribeAsync)
            .WithDescription("Moves the circle to Premium after the store confirms `purchaseToken`. Sponsor only. 402 when the purchase is not valid, 409 when it already pays for another circle, 501 while no store is connected.");
        group.MapPost("/cancel", CancelAsync)
            .WithDescription("The sponsor cancels: the circle keeps Premium for a grace period (`graceUntil`) so another caregiver can take over. When it ends, caregivers above the Free limit leave. Cancelling again changes nothing.");
        group.MapPost("/take-over", TakeOverAsync)
            .WithDescription("During the grace period, any caregiver takes the subscription over with their own `purchaseToken` and becomes the sponsor. 409 outside the grace period, 402 when the purchase is not valid.");
        group.MapPut("/keep-members", KeepMembersAsync)
            .WithDescription("During the grace period, the admin (or the data owner) chooses who stays in the circle when it ends: `userIds`, 1 to 2 caregivers.");
        return app;
    }

    /// <summary>The caller's membership when they are the sponsor; otherwise the error to return (404 for non-members, 403 for the others).</summary>
    private static async Task<(CircleMember? Sponsor, IResult? Error)> RequireSponsorAsync(
        Guid circleId, ClaimsPrincipal principal, VeillerDbContext db, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return (null, Results.Unauthorized());
        var member = await db.FindMembershipAsync(circleId, uid, ct);
        if (member is null) return (null, Results.NotFound());
        return PlanService.IsSponsor(member)
            ? (member, null)
            : (null, Results.Problem("Only the sponsor of the circle can change its plan.", statusCode: StatusCodes.Status403Forbidden));
    }

    private static async Task<IResult> SubscribeAsync(
        Guid id, SubscribeRequest? body, ClaimsPrincipal principal, VeillerDbContext db, IPurchaseVerifier verifier, CancellationToken ct)
    {
        var (sponsor, error) = await RequireSponsorAsync(id, principal, db, ct);
        if (sponsor is null) return error!;

        var token = body?.PurchaseToken?.Trim();
        if (string.IsNullOrEmpty(token))
            return Results.ValidationProblem(new Dictionary<string, string[]> { ["purchaseToken"] = ["Required."] });
        if (token.Length > Data.Configurations.PurchaseTokenLimits.MaxLength)
            return Results.ValidationProblem(new Dictionary<string, string[]> { ["purchaseToken"] = ["Too long."] });

        try
        {
            return await PlanService.SubscribeAsync(db, verifier, id, token, ct) switch
            {
                SubscribeOutcome.Subscribed => Results.Ok(new PlanChangeDto(id, PlanTier.Premium, [])),
                SubscribeOutcome.PurchaseAlreadyUsed => Results.Problem("This purchase already pays for another circle.", statusCode: StatusCodes.Status409Conflict),
                _ => Results.Problem("The purchase could not be verified.", statusCode: StatusCodes.Status402PaymentRequired),
            };
        }
        catch (NotImplementedException)
        {
            return Results.Problem("Subscriptions are not available yet.", statusCode: StatusCodes.Status501NotImplemented);
        }
    }

    private static async Task<IResult> CancelAsync(
        Guid id, ClaimsPrincipal principal, VeillerDbContext db, TimeProvider clock, IOptions<BillingOptions> options, CancellationToken ct)
    {
        var (sponsor, error) = await RequireSponsorAsync(id, principal, db, ct);
        if (sponsor is null) return error!;

        var graceUntil = await PlanService.StartGraceAsync(db, clock, options.Value.GraceDays, id, ct);
        return graceUntil is null
            ? Results.Ok(new PlanChangeDto(id, PlanTier.Free, []))
            : Results.Ok(new PlanChangeDto(id, PlanTier.Premium, [], graceUntil));
    }

    private static async Task<IResult> TakeOverAsync(
        Guid id, SubscribeRequest? body, ClaimsPrincipal principal, VeillerDbContext db, IPurchaseVerifier verifier, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return Results.Unauthorized();
        var member = await db.FindMembershipAsync(id, uid, ct);
        if (member is null) return Results.NotFound();
        if (member.Role == MemberRole.DataOwner)
            return Results.Problem("The data owner cannot sponsor their own circle.", statusCode: StatusCodes.Status403Forbidden);

        var token = body?.PurchaseToken?.Trim();
        if (string.IsNullOrEmpty(token) || token.Length > Data.Configurations.PurchaseTokenLimits.MaxLength)
            return Results.ValidationProblem(new Dictionary<string, string[]> { ["purchaseToken"] = ["Required, at most 1024 characters."] });

        try
        {
            return await PlanService.TakeOverAsync(db, verifier, id, uid, token, ct) switch
            {
                PlanService.TakeOverOutcome.TakenOver => Results.Ok(new PlanChangeDto(id, PlanTier.Premium, [])),
                PlanService.TakeOverOutcome.NotInGrace => Results.Problem("The subscription is not being cancelled.", statusCode: StatusCodes.Status409Conflict),
                PlanService.TakeOverOutcome.PurchaseAlreadyUsed => Results.Problem("This purchase already pays for another circle.", statusCode: StatusCodes.Status409Conflict),
                _ => Results.Problem("The purchase could not be verified.", statusCode: StatusCodes.Status402PaymentRequired),
            };
        }
        catch (NotImplementedException)
        {
            return Results.Problem("Subscriptions are not available yet.", statusCode: StatusCodes.Status501NotImplemented);
        }
    }

    private static async Task<IResult> KeepMembersAsync(
        Guid id, KeepMembersRequest? body, ClaimsPrincipal principal, VeillerDbContext db, CancellationToken ct)
    {
        if (principal.Uid() is not { } uid) return Results.Unauthorized();
        var actor = await db.FindMembershipAsync(id, uid, ct);
        if (actor is null) return Results.NotFound();
        if (!Circles.Invitations.InvitationService.CanReview(actor))
            return Results.Problem("Only the admin or the data owner can choose who stays.", statusCode: StatusCodes.Status403Forbidden);

        var circle = await db.Circles.AsNoTracking().SingleAsync(c => c.Id == id, ct);
        if (circle.PlanGraceUntil is null) return Results.Problem("The subscription is not being cancelled.", statusCode: StatusCodes.Status409Conflict);

        var problem = await PlanService.ChooseKeptMembersAsync(db, id, body?.UserIds ?? [], ct);
        return problem is null
            ? Results.NoContent()
            : Results.ValidationProblem(new Dictionary<string, string[]> { ["userIds"] = [problem] });
    }
}
