namespace Veiller.Api.Demo;

public static class DemoSeedServiceCollectionExtensions
{
    public static IServiceCollection AddDemoSeed(this IServiceCollection services, IConfiguration configuration)
    {
        var section = configuration.GetSection(DemoSeedOptions.Section);
        services.Configure<DemoSeedOptions>(section);
        services.AddScoped<DemoSeeder>();
        if (section.GetValue<bool>(nameof(DemoSeedOptions.Enabled)))
            services.AddHostedService<DemoSeedWorker>();
        return services;
    }
}
