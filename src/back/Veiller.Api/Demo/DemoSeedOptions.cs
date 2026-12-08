namespace Veiller.Api.Demo;

/// <summary>Demo accounts and data of a development server. Never enable it where real users live.</summary>
public sealed class DemoSeedOptions
{
    public const string Section = "Seed";

    public bool Enabled { get; set; }

    /// <summary>Password of every demo account (documented in docs/dev/demo_data.md).</summary>
    public string Password { get; set; } = "Veiller-Demo-2026";

    /// <summary>How often the measurements are rebuilt so that the screens keep showing recent values.</summary>
    public TimeSpan RefreshInterval { get; set; } = TimeSpan.FromMinutes(15);
}
