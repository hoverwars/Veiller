using Veiller.Api.Billing;

namespace Veiller.Api.Tests.Billing;

public sealed class SimulatedPurchaseVerifierTests
{
    [Theory]
    [InlineData("sim_12345678", true)]
    [InlineData("sim_abc-DEF_9876", true)]
    [InlineData("sim_1234567", false)]
    [InlineData("good-token", false)]
    [InlineData("SIM_12345678", false)]
    [InlineData("sim_1234 5678", false)]
    [InlineData("", false)]
    public async Task Only_the_fake_token_format_is_accepted(string token, bool expected) =>
        Assert.Equal(expected, await new SimulatedPurchaseVerifier().VerifyAsync(token, TestContext.Current.CancellationToken));
}
