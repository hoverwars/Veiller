using Microsoft.EntityFrameworkCore;
using Veiller.Api.Circles;
using Veiller.Api.Circles.Invitations;
using Veiller.Api.Data;
using Veiller.Api.Data.Entities;

namespace Veiller.Api.Billing;

public enum SubscribeOutcome
{
    Subscribed,
    InvalidPurchase,
    PurchaseAlreadyUsed,
}

public static class PlanService
{
    /// <summary>The sponsor of the circle: the only member who pays for it, hence the only one who changes its plan.</summary>
    public static bool IsSponsor(CircleMember member) => member is { IsSponsor: true, Role: not MemberRole.DataOwner };

    /// <summary>
    /// Moves the circle to Premium once the store confirms the purchase. Repeating the call with the same token is harmless;
    /// a token already paying for another circle is refused.
    /// </summary>
    public static async Task<SubscribeOutcome> SubscribeAsync(
        VeillerDbContext db, IPurchaseVerifier verifier, Guid circleId, string purchaseToken, CancellationToken ct)
    {
        var usedElsewhere = await db.Circles.AnyAsync(c => c.PlanPurchaseToken == purchaseToken && c.Id != circleId, ct);
        if (usedElsewhere) return SubscribeOutcome.PurchaseAlreadyUsed;
        if (!await verifier.VerifyAsync(purchaseToken, ct)) return SubscribeOutcome.InvalidPurchase;

        var circle = await db.Circles.SingleAsync(c => c.Id == circleId, ct);
        circle.Plan = PlanTier.Premium;
        circle.PlanPurchaseToken = purchaseToken;
        circle.PlanGraceUntil = null;
        try
        {
            await db.SaveChangesAsync(ct);
        }
        catch (DbUpdateException)
        {
            // The same token was attached to another circle between the check and the save.
            return SubscribeOutcome.PurchaseAlreadyUsed;
        }
        return SubscribeOutcome.Subscribed;
    }

    /// <summary>
    /// The sponsor cancels: Premium stays until the grace period ends so another caregiver can take the subscription over.
    /// Cancelling again changes nothing (the end date does not move). Returns the end of the grace period, or null when the
    /// circle was not Premium.
    /// </summary>
    public static async Task<DateTimeOffset?> StartGraceAsync(
        VeillerDbContext db, TimeProvider clock, int graceDays, Guid circleId, CancellationToken ct)
    {
        var circle = await db.Circles.SingleAsync(c => c.Id == circleId, ct);
        if (circle.Plan != PlanTier.Premium) return null;
        if (circle.PlanGraceUntil is null)
        {
            circle.PlanGraceUntil = clock.GetUtcNow().AddDays(graceDays);
            await db.SaveChangesAsync(ct);
        }
        return circle.PlanGraceUntil;
    }

    public enum TakeOverOutcome { TakenOver, NotInGrace, InvalidPurchase, PurchaseAlreadyUsed }

    /// <summary>
    /// A caregiver takes the cancelled subscription over with their own purchase: they become the sponsor, the grace period
    /// ends and nobody leaves.
    /// </summary>
    public static async Task<TakeOverOutcome> TakeOverAsync(
        VeillerDbContext db, IPurchaseVerifier verifier, Guid circleId, string newSponsorId, string purchaseToken, CancellationToken ct)
    {
        var circle = await db.Circles.Include(c => c.Members).SingleAsync(c => c.Id == circleId, ct);
        if (circle.Plan != PlanTier.Premium || circle.PlanGraceUntil is null) return TakeOverOutcome.NotInGrace;
        if (await db.Circles.AnyAsync(c => c.PlanPurchaseToken == purchaseToken && c.Id != circleId, ct)) return TakeOverOutcome.PurchaseAlreadyUsed;
        if (!await verifier.VerifyAsync(purchaseToken, ct)) return TakeOverOutcome.InvalidPurchase;

        foreach (var member in circle.Members)
        {
            member.IsSponsor = member.UserId == newSponsorId;
            member.KeepOnDowngrade = null;
        }
        circle.PlanPurchaseToken = purchaseToken;
        circle.PlanGraceUntil = null;
        try
        {
            await db.SaveChangesAsync(ct);
        }
        catch (DbUpdateException)
        {
            return TakeOverOutcome.PurchaseAlreadyUsed;
        }
        return TakeOverOutcome.TakenOver;
    }

    /// <summary>Caregivers who stay in the Free plan: the admin's choice if there is one, else admin and sponsor first, then the earliest to have joined.</summary>
    public static HashSet<string> StayingAfterDowngrade(IEnumerable<CircleMember> members)
    {
        var caregivers = members.Where(m => m.Role != MemberRole.DataOwner).ToList();
        var limit = PlanLimits.MaxCaregivers(PlanTier.Free);
        if (caregivers.Any(m => m.KeepOnDowngrade == true))
            return caregivers.Where(m => m.KeepOnDowngrade == true).Select(m => m.UserId).Take(limit).ToHashSet();

        return caregivers
            .OrderBy(m => m.Role == MemberRole.Admin || m.IsSponsor ? 0 : 1)
            .ThenBy(m => m.JoinedAt)
            .ThenBy(m => m.UserId, StringComparer.Ordinal)
            .Take(limit)
            .Select(m => m.UserId)
            .ToHashSet();
    }

    /// <summary>The admin chooses who stays after the grace period (1 to the Free limit, all caregivers of the circle).</summary>
    public static async Task<string?> ChooseKeptMembersAsync(VeillerDbContext db, Guid circleId, IReadOnlyCollection<string> userIds, CancellationToken ct)
    {
        var circle = await db.Circles.Include(c => c.Members).SingleAsync(c => c.Id == circleId, ct);
        if (circle.PlanGraceUntil is null) return "The subscription is not being cancelled.";
        var limit = PlanLimits.MaxCaregivers(PlanTier.Free);
        var caregivers = circle.Members.Where(m => m.Role != MemberRole.DataOwner).ToList();
        var chosen = userIds.Distinct().ToList();
        if (chosen.Count is 0 || chosen.Count > limit) return $"Choose between 1 and {limit} caregivers.";
        if (chosen.Any(id => caregivers.All(m => m.UserId != id))) return "Only caregivers of the circle can be kept.";

        foreach (var member in caregivers) member.KeepOnDowngrade = chosen.Contains(member.UserId);
        await db.SaveChangesAsync(ct);
        return null;
    }

    /// <summary>Moves to Free every circle whose grace period has ended. Returns how many.</summary>
    public static async Task<int> EndExpiredGracesAsync(VeillerDbContext db, DateTimeOffset now, CancellationToken ct)
    {
        // Compared in memory: only circles being cancelled are loaded (a handful), and SQLite cannot compare DateTimeOffset in SQL.
        var cancelling = await db.Circles.AsNoTracking().Where(c => c.PlanGraceUntil != null).Select(c => new { c.Id, c.PlanGraceUntil }).ToListAsync(ct);
        var due = cancelling.Where(c => c.PlanGraceUntil <= now).Select(c => c.Id).ToList();
        foreach (var id in due) await DowngradeAsync(db, id, ct);
        return due.Count;
    }

    /// <summary>
    /// Moves the circle to Free. Caregivers above the Free limit leave: the admin's choice if there is one, else the admin and
    /// the sponsor stay, then the earliest to have joined. Returns the members removed.
    /// </summary>
    public static async Task<List<CircleMember>> DowngradeAsync(VeillerDbContext db, Guid circleId, CancellationToken ct)
    {
        var circle = await db.Circles.Include(c => c.Members).ThenInclude(m => m.User).SingleAsync(c => c.Id == circleId, ct);
        circle.Plan = PlanTier.Free;
        circle.PlanPurchaseToken = null;
        circle.PlanGraceUntil = null;

        var staying = StayingAfterDowngrade(circle.Members);
        var removed = circle.Members.Where(m => m.Role != MemberRole.DataOwner && !staying.Contains(m.UserId)).OrderByDescending(m => m.JoinedAt).ToList();

        db.CircleMembers.RemoveRange(removed);
        foreach (var member in circle.Members) member.KeepOnDowngrade = null;
        await db.SaveChangesAsync(ct);
        return removed;
    }
}
