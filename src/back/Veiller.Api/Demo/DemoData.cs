using Veiller.Api.Auth;
using Veiller.Api.Data.Entities;

namespace Veiller.Api.Demo;

public sealed record DemoAccount(
    string Email, string FullName, Role Role, int? Age = null, string? Phone = null, string? Relation = null);

public sealed record DemoMember(string Email, MemberRole Role);

/// <param name="LastSync">Age of the last upload.</param>
/// <param name="HeartRate">Latest heart rate; null when the elder has no measurements at all.</param>
public sealed record DemoCircle(
    string OwnerEmail,
    PlanTier Plan,
    IReadOnlyList<DemoMember> Members,
    TimeSpan LastSync,
    int? HeartRate = null,
    int? LastNightMinutes = null,
    int? Spo2 = null,
    (int Systolic, int Diastolic)? BloodPressure = null,
    /// <summary>Phone screen time today and on a usual day, in minutes.</summary>
    (int Today, int Usual)? ScreenMinutes = null,
    /// <summary>Where the phone is, as an offset in meters north of home (home is <see cref="DemoData.HomeLatitude"/>, <see cref="DemoData.HomeLongitude"/>).</summary>
    int? MetersNorthOfHome = null);

/// <summary>The personas of the mockups. Keep docs/dev/demo_data.md in step.</summary>
public static class DemoData
{
    public const string Laura = "laura@veiller.test";
    public const string Juan = "juan@veiller.test";
    public const string Ana = "ana@veiller.test";
    public const string Pedro = "pedro@veiller.test";
    public const string Sofia = "sofia@veiller.test";
    public const string Rosa = "rosa@veiller.test";
    public const string Carlos = "carlos@veiller.test";
    public const string Elena = "elena@veiller.test";

    public const string RosaInviteCode = "VLR-7K2Q";

    public static readonly IReadOnlyList<DemoAccount> Accounts =
    [
        new(Rosa, "Rosa Martínez", Role.Elder, Age: 78),
        new(Carlos, "Carlos Ruiz", Role.Elder, Age: 81),
        new(Elena, "Elena Gómez", Role.Elder, Age: 69),
        new(Laura, "Laura Gómez", Role.Caregiver, Phone: "3001234567", Relation: "hija"),
        new(Juan, "Juan Rodríguez", Role.Caregiver, Phone: "3109876543", Relation: "sobrino"),
        new(Ana, "Ana Pérez", Role.Caregiver, Phone: "3205551234"),
        new(Pedro, "Pedro Ruiz", Role.Caregiver),
        new(Sofia, "Sofía Torres", Role.Caregiver),
    ];

    /// <summary>Plaza de Bolívar, Bogotá: the usual zone ("Casa") of the demo elders.</summary>
    public const double HomeLatitude = 4.5981;
    public const double HomeLongitude = -74.0760;

    public static readonly IReadOnlyList<DemoCircle> Circles =
    [
        new(Rosa, PlanTier.Free,
            [new(Laura, MemberRole.Admin), new(Juan, MemberRole.Caregiver)],
            LastSync: TimeSpan.FromMinutes(8), HeartRate: 128, LastNightMinutes: 310,
            Spo2: 96, BloodPressure: (128, 82), ScreenMinutes: (90, 200), MetersNorthOfHome: 150),
        new(Carlos, PlanTier.Premium,
            [new(Juan, MemberRole.Admin), new(Ana, MemberRole.Caregiver), new(Laura, MemberRole.Caregiver)],
            LastSync: TimeSpan.FromMinutes(12), HeartRate: 72, LastNightMinutes: 425,
            Spo2: 97, BloodPressure: (118, 76), ScreenMinutes: (150, 140), MetersNorthOfHome: 40),
        new(Elena, PlanTier.Free,
            [new(Laura, MemberRole.Admin)],
            LastSync: TimeSpan.FromHours(3)),
    ];

    /// <summary>Pedro waits for an approval on Rosa's circle.</summary>
    public static readonly (string CaregiverEmail, string ElderEmail) PendingRequest = (Pedro, Rosa);
}
