using Microsoft.Extensions.Options;

namespace Veiller.Api.Demo;

/// <summary>Seeds the demo data at startup, then keeps the measurements recent.</summary>
public sealed class DemoSeedWorker(
    IServiceScopeFactory scopes, IOptions<DemoSeedOptions> options, ILogger<DemoSeedWorker> logger) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        var seeded = false;
        using var timer = new PeriodicTimer(options.Value.RefreshInterval);
        do
        {
            try
            {
                await using var scope = scopes.CreateAsyncScope();
                var seeder = scope.ServiceProvider.GetRequiredService<DemoSeeder>();
                if (seeded)
                {
                    await seeder.RefreshMeasurementsAsync(stoppingToken);
                }
                else
                {
                    await seeder.SeedAsync(stoppingToken);
                    seeded = true;
                    logger.LogInformation("Demo data seeded");
                }
            }
            catch (Exception e) when (e is not OperationCanceledException)
            {
                logger.LogError(e, "Demo seed failed; will retry at the next interval");
            }
        }
        while (await timer.WaitForNextTickAsync(stoppingToken));
    }
}
