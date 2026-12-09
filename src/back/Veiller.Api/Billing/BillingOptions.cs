using System.ComponentModel.DataAnnotations;

namespace Veiller.Api.Billing;

public sealed class BillingOptions
{
    public const string SectionName = "Billing";

    /// <summary>Days a circle keeps Premium after its sponsor cancels, so another caregiver can take the subscription over.</summary>
    [Range(1, 60)]
    public int GraceDays { get; set; } = 7;

    /// <summary>How often the end of the grace periods is checked.</summary>
    public TimeSpan WorkerInterval { get; set; } = TimeSpan.FromHours(1);

    public bool WorkerEnabled { get; set; } = true;

    /// <summary>
    /// True (the default) accepts the fake purchase tokens of the simulated payment screen (<c>sim_…</c>): no money is
    /// involved. Set to false once Google Play receipt validation exists.
    /// </summary>
    public bool SimulatedPurchases { get; set; } = true;
}
