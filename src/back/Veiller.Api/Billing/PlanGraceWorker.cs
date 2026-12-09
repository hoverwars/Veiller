using Microsoft.Extensions.Options;
using Veiller.Api.Data;

namespace Veiller.Api.Billing;

/// <summary>Moves to Free the circles whose grace period ended without another caregiver taking the subscription over.</summary>
public sealed class PlanGraceWorker(
    IServiceScopeFactory scopes, IOptions<BillingOptions> options, TimeProvider clock, ILogger<PlanGraceWorker> logger) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        var settings = options.Value;
        if (!settings.WorkerEnabled) return;

        using var timer = new PeriodicTimer(settings.WorkerInterval);
        do
        {
            try
            {
                await using var scope = scopes.CreateAsyncScope();
                var db = scope.ServiceProvider.GetRequiredService<VeillerDbContext>();
                var ended = await PlanService.EndExpiredGracesAsync(db, clock.GetUtcNow(), stoppingToken);
                if (ended > 0) logger.LogInformation("{Circles} circles moved to Free after their grace period", ended);
            }
            catch (Exception e) when (e is not OperationCanceledException)
            {
                logger.LogError(e, "Ending grace periods failed; will retry at the next interval");
            }
        }
        while (await timer.WaitForNextTickAsync(stoppingToken));
    }
}
