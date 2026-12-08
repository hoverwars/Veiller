using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Veiller.Api.Auth;
using Veiller.Api.Demo;
using Veiller.Api.Tests.Infrastructure;

namespace Veiller.Api.Tests.Demo;

public sealed class DemoSeederTests : IDisposable
{
    private readonly VeillerApiFactory _factory = new();

    public DemoSeederTests() =>
        _factory.Identity.OnSignIn = (_, _) => new FirebaseTokens("uid", "id", "refresh", 3600);

    public void Dispose() => _factory.Dispose();

    private static CancellationToken Ct => TestContext.Current.CancellationToken;

    private async Task SeedAsync()
    {
        _factory.CreateClient().Dispose();
        await using var scope = _factory.Services.CreateAsyncScope();
        await scope.ServiceProvider.GetRequiredService<DemoSeeder>().SeedAsync(Ct);
    }

    private async Task<JsonElement> GetAsync(string email, string url)
    {
        var uid = _factory.Admin.Users.Values.Single(u => u.Email == email).Uid;
        var client = _factory.CreateClient();
        client.DefaultRequestHeaders.Add(TestAuthHandler.UidHeader, uid);
        return await client.GetFromJsonAsync<JsonElement>(url, Ct);
    }

    [Fact]
    public async Task Seeding_twice_does_not_duplicate_anything()
    {
        await SeedAsync();
        await SeedAsync();

        using var scope = _factory.CreateDbScope(out var db);
        Assert.Equal(DemoData.Accounts.Count, await db.Users.CountAsync(Ct));
        Assert.Equal(DemoData.Circles.Count, await db.Circles.CountAsync(Ct));
        Assert.Equal(DemoData.Circles.Sum(c => c.Members.Count + 1), await db.CircleMembers.CountAsync(Ct));
        Assert.Equal(1, await db.JoinRequests.CountAsync(Ct));
        Assert.Equal(60, await db.SleepSessions.CountAsync(Ct));
    }

    [Fact]
    public async Task Laura_follows_three_patients_with_the_documented_values()
    {
        await SeedAsync();

        var patients = (await GetAsync(DemoData.Laura, "/api/patients")).EnumerateArray()
            .ToDictionary(p => p.GetProperty("fullName").GetString()!);

        Assert.Equal(3, patients.Count);
        Assert.Equal(128, patients["Rosa Martínez"].GetProperty("heartRateBpm").GetInt32());
        Assert.Equal(310, patients["Rosa Martínez"].GetProperty("sleepMinutes").GetInt32());
        Assert.Equal(78, patients["Rosa Martínez"].GetProperty("age").GetInt32());
        Assert.Equal(425, patients["Carlos Ruiz"].GetProperty("sleepMinutes").GetInt32());
        Assert.Equal(JsonValueKind.Null, patients["Elena Gómez"].GetProperty("heartRateBpm").ValueKind);
    }

    [Fact]
    public async Task The_documented_invite_code_finds_Rosas_circle()
    {
        await SeedAsync();

        var preview = await GetAsync(DemoData.Sofia, $"/api/circles/by-code/{DemoData.RosaInviteCode}");

        Assert.Equal("Rosa Martínez", preview.GetProperty("ownerName").GetString());
        Assert.Equal("Laura Gómez", preview.GetProperty("adminName").GetString());
    }
}
