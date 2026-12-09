using Microsoft.EntityFrameworkCore;
using Veiller.Api.Data;
using Veiller.Api.Data.Entities;

namespace Veiller.Api.Alerts;

public enum AlertChange
{
    Done,
    NotFound,
}

public static class AlertService
{
    public const int DefaultPageSize = 50;
    public const int MaxPageSize = 200;

    /// <summary>Which alerts a list returns. <see cref="Open"/> means not resolved yet (new or seen).</summary>
    public sealed record AlertFilter(AlertStatus? Status = null, bool Open = false, AlertSeverity? Severity = null);

    /// <summary>The alerts of one circle, newest first.</summary>
    public static Task<List<AlertDto>> ListAsync(VeillerDbContext db, Guid circleId, AlertFilter filter, int limit, CancellationToken ct) =>
        ListForCirclesAsync(db, [circleId], filter, limit, ct);

    /// <summary>The alerts of several circles (every circle a caregiver follows), newest first, with who/what they are about.</summary>
    public static async Task<List<AlertDto>> ListForCirclesAsync(
        VeillerDbContext db, IReadOnlyCollection<Guid> circleIds, AlertFilter filter, int limit, CancellationToken ct)
    {
        var query = db.Alerts.AsNoTracking().Where(a => circleIds.Contains(a.CircleId));
        if (filter.Status is { } s) query = query.Where(a => a.Status == s);
        if (filter.Open) query = query.Where(a => a.Status != AlertStatus.Resolved);

        var rows = await query.ToListAsync(ct);
        // Ordered in memory: DateTimeOffset has no ORDER BY on SQLite, and a few circles have few alerts.
        var ordered = rows.OrderByDescending(a => a.OpenedAt).AsEnumerable();
        if (filter.Severity is { } severity) ordered = ordered.Where(a => a.Type.SeverityOf() == severity);
        var page = ordered.Take(limit).ToList();
        return await ToDtosAsync(db, page, ct);
    }

    /// <summary>One alert of a circle, or null.</summary>
    public static async Task<AlertDto?> GetAsync(VeillerDbContext db, Guid circleId, Guid alertId, CancellationToken ct)
    {
        var alert = await db.Alerts.AsNoTracking().SingleOrDefaultAsync(a => a.CircleId == circleId && a.Id == alertId, ct);
        return alert is null ? null : (await ToDtosAsync(db, [alert], ct)).Single();
    }

    /// <summary>Marks an alert as seen. An alert already seen or resolved is left as it is (idempotent).</summary>
    public static async Task<AlertChange> MarkSeenAsync(VeillerDbContext db, Guid circleId, Guid alertId, CancellationToken ct)
    {
        var alert = await db.Alerts.SingleOrDefaultAsync(a => a.CircleId == circleId && a.Id == alertId, ct);
        if (alert is null) return AlertChange.NotFound;

        if (alert.Status == AlertStatus.New)
        {
            alert.Status = AlertStatus.Seen;
            await db.SaveChangesAsync(ct);
        }
        return AlertChange.Done;
    }

    /// <summary>
    /// Resolves an alert by hand. The episode stays <see cref="Alert.Active"/> until the evaluator sees the condition end,
    /// so resolving does not make the same alert come back at the next evaluation. The first resolution wins: resolving again
    /// changes nothing (not the author, not the reason).
    /// </summary>
    public static async Task<AlertChange> ResolveAsync(
        VeillerDbContext db, TimeProvider clock, Guid circleId, Guid alertId, string resolverId, AlertResolution resolution, CancellationToken ct)
    {
        var alert = await db.Alerts.SingleOrDefaultAsync(a => a.CircleId == circleId && a.Id == alertId, ct);
        if (alert is null) return AlertChange.NotFound;

        if (alert.Status != AlertStatus.Resolved)
        {
            alert.Status = AlertStatus.Resolved;
            alert.ResolvedAt = clock.GetUtcNow();
            alert.ResolvedByUserId = resolverId;
            alert.Resolution = resolution;
            // A manual alert has no condition the evaluator could see end: resolving it ends the episode.
            if (alert.Type == AlertType.Manual) alert.Active = false;
            await db.SaveChangesAsync(ct);
        }
        return AlertChange.Done;
    }

    /// <summary>Adds the patient, the notified caregivers and the resolver's name to a page of alerts.</summary>
    private static async Task<List<AlertDto>> ToDtosAsync(VeillerDbContext db, IReadOnlyList<Alert> alerts, CancellationToken ct)
    {
        if (alerts.Count == 0) return [];
        var circleIds = alerts.Select(a => a.CircleId).Distinct().ToList();
        var members = await db.CircleMembers.AsNoTracking().Include(m => m.User)
            .Where(m => circleIds.Contains(m.CircleId)).ToListAsync(ct);
        var byCircle = members.GroupBy(m => m.CircleId).ToDictionary(g => g.Key, g => g.ToList());
        var names = members.Where(m => m.User is not null).GroupBy(m => m.UserId).ToDictionary(g => g.Key, g => g.First().User!.FullName);

        return alerts.Select(a =>
        {
            var circleMembers = byCircle.GetValueOrDefault(a.CircleId) ?? [];
            var owner = circleMembers.FirstOrDefault(m => m.Role == MemberRole.DataOwner)?.User;
            var notified = circleMembers.Where(m => m.Role != MemberRole.DataOwner && m.User is not null)
                .OrderBy(m => m.JoinedAt).Select(m => FirstName(m.User!.FullName)).ToList();
            var resolvedBy = a.ResolvedByUserId is { } uid && names.TryGetValue(uid, out var n) ? n : null;
            return new AlertDto(
                a.Id, a.CircleId, a.Type, a.Status, a.OpenedAt, a.ResolvedAt, a.Value, a.Type.SeverityOf(), a.Resolution,
                resolvedBy, owner?.FullName ?? string.Empty, owner?.Phone, notified);
        }).ToList();
    }

    private static string FirstName(string fullName) => fullName.Trim().Split(' ', StringSplitOptions.RemoveEmptyEntries).FirstOrDefault() ?? fullName;

    public static async Task<AlertRuleSet> GetRulesAsync(VeillerDbContext db, AlertOptions options, Guid circleId, CancellationToken ct) =>
        AlertRuleSet.From(options, await db.AlertRules.AsNoTracking().Where(r => r.CircleId == circleId).ToListAsync(ct));

    /// <summary>Stores the rules of the request as overrides (the types it does not mention keep their current rule).</summary>
    public static async Task SaveRulesAsync(
        VeillerDbContext db, Guid circleId, IReadOnlyList<(AlertType Type, bool Enabled, int Threshold)> changes, CancellationToken ct)
    {
        var existing = await db.AlertRules.Where(r => r.CircleId == circleId).ToDictionaryAsync(r => r.Type, ct);
        foreach (var (type, enabled, threshold) in changes)
        {
            if (existing.TryGetValue(type, out var row))
            {
                row.Enabled = enabled;
                row.Threshold = threshold;
            }
            else
            {
                db.AlertRules.Add(new AlertRule { CircleId = circleId, Type = type, Enabled = enabled, Threshold = threshold });
            }
        }
        await db.SaveChangesAsync(ct);
    }

}
