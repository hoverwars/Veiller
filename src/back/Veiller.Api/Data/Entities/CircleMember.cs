namespace Veiller.Api.Data.Entities;

public sealed class CircleMember
{
    public Guid CircleId { get; init; }

    public required string UserId { get; init; }

    public User? User { get; init; }

    public MemberRole Role { get; set; }

    public bool IsSponsor { get; set; }

    /// <summary>The admin's choice of who stays when the grace period ends; null while nobody chose.</summary>
    public bool? KeepOnDowngrade { get; set; }

    public DateTimeOffset JoinedAt { get; init; }
}
