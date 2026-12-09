namespace Veiller.Api.Billing;

/// <summary>Checks with the store that a purchase token pays for an active Premium subscription.</summary>
public interface IPurchaseVerifier
{
    /// <returns>True when the store confirms an active Premium subscription for this token.</returns>
    /// <exception cref="NotImplementedException">No store is connected yet; the endpoint answers 501.</exception>
    Task<bool> VerifyAsync(string purchaseToken, CancellationToken ct);
}

/// <summary>
/// Placeholder for Google Play Billing (server-side receipt validation with the Play Developer API).
/// It needs a Play service account that does not exist yet, so subscribing answers 501 until it is implemented.
/// </summary>
public sealed class GooglePlayPurchaseVerifier : IPurchaseVerifier
{
    public Task<bool> VerifyAsync(string purchaseToken, CancellationToken ct) =>
        throw new NotImplementedException("Google Play receipt validation is not connected yet.");
}

/// <summary>
/// Accepts the fake tokens produced by the app's simulated payment screen: <c>sim_</c> followed by at least 8 letters, digits,
/// dashes or underscores. No money is involved; one token still pays for one circle only (the plan service enforces it).
/// </summary>
public sealed partial class SimulatedPurchaseVerifier : IPurchaseVerifier
{
    [System.Text.RegularExpressions.GeneratedRegex("^sim_[A-Za-z0-9_-]{8,200}$")]
    private static partial System.Text.RegularExpressions.Regex TokenFormat();

    public Task<bool> VerifyAsync(string purchaseToken, CancellationToken ct) => Task.FromResult(TokenFormat().IsMatch(purchaseToken));
}
