namespace Veiller.Api.Data.Entities;

public enum PlanTier
{
    Free,
    Premium,
}

public enum MemberRole
{
    DataOwner,
    Admin,
    Caregiver,
}

/// <summary>Links one elder (the data owner) to their caregivers.</summary>
public sealed class Circle
{
    public Guid Id { get; init; } = Guid.NewGuid();

    public required string OwnerUserId { get; init; }

    public PlanTier Plan { get; set; } = PlanTier.Free;

    /// <summary>The store purchase that pays for the Premium plan; null on the Free plan. One purchase pays for one circle.</summary>
    public string? PlanPurchaseToken { get; set; }

    /// <summary>
    /// Set when the sponsor cancels: the circle keeps Premium until this instant so another caregiver can take the
    /// subscription over. Null when the subscription is not being cancelled.
    /// </summary>
    public DateTimeOffset? PlanGraceUntil { get; set; }

    /// <summary>Center of the elder's usual zone ("home"); null until an admin sets it.</summary>
    public double? ZoneLatitude { get; set; }

    public double? ZoneLongitude { get; set; }

    public int ZoneRadiusMeters { get; set; } = 500;

    public string? ZoneLabel { get; set; }

    public DateTimeOffset CreatedAt { get; init; }

    public List<CircleMember> Members { get; init; } = [];
}
