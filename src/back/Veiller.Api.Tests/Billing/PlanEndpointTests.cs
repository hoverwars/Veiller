using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using Veiller.Api.Data.Entities;
using Veiller.Api.Tests.Patients;
using AuthRole = Veiller.Api.Auth.Role;

namespace Veiller.Api.Tests.Billing;

public sealed class PlanEndpointTests : PatientApiTestBase
{
    private const string Sponsor = "sponsor-1";
    private const string Second = "caregiver-2";
    private const string Third = "caregiver-3";
    private Guid _circle;

    public PlanEndpointTests()
    {
        _circle = SeedPlanCircleAsync(Elder, Sponsor, Second, Third).GetAwaiter().GetResult();
        Factory.Purchases.ValidTokens.Add("good-token");
        Factory.Purchases.ValidTokens.Add("other-good-token");
    }

    /// <summary>The first caregiver is admin and sponsor (like the first approved one); the others join one minute apart after them.</summary>
    private async Task<Guid> SeedPlanCircleAsync(string elder, string sponsor, params string[] others)
    {
        var id = await SeedCircleAsync(elder, [sponsor, .. others]);
        using var _ = Factory.CreateDbScope(out var db);
        var member = await db.CircleMembers.SingleAsync(m => m.CircleId == id && m.UserId == sponsor, Ct);
        member.Role = MemberRole.Admin;
        member.IsSponsor = true;
        await db.SaveChangesAsync(Ct);
        return id;
    }

    private Task<HttpResponseMessage> Post(string action, string? uid, object? body = null, Guid? circle = null) =>
        SendRawAsync(HttpMethod.Post, $"/api/circles/{circle ?? _circle}/plan/{action}", uid, body is null ? null : Json(body));

    private Task<HttpResponseMessage> Subscribe(string? uid, string? token = "good-token", Guid? circle = null) =>
        Post("subscribe", uid, new { purchaseToken = token }, circle);

    private async Task<(PlanTier Plan, string? Token, List<string> Members)> StateAsync(Guid? circle = null)
    {
        using var _ = Factory.CreateDbScope(out var db);
        var c = await db.Circles.Include(x => x.Members).SingleAsync(x => x.Id == (circle ?? _circle), Ct);
        return (c.Plan, c.PlanPurchaseToken, c.Members.Where(m => m.Role != MemberRole.DataOwner).Select(m => m.UserId).Order().ToList());
    }

    // ---- Subscribe ----

    [Fact]
    public async Task The_sponsor_subscribes_with_a_valid_purchase()
    {
        var response = await Subscribe(Sponsor);

        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        var body = await response.Content.ReadFromJsonAsync<JsonElement>(Ct);
        Assert.Equal("Premium", body.GetProperty("plan").GetString());
        Assert.Equal(0, body.GetProperty("removedMembers").GetArrayLength());
        Assert.Equal((PlanTier.Premium, "good-token"), ((await StateAsync()).Plan, (await StateAsync()).Token));
    }

    [Fact]
    public async Task Subscribing_again_with_the_same_purchase_is_harmless()
    {
        await Subscribe(Sponsor);

        Assert.Equal(HttpStatusCode.OK, (await Subscribe(Sponsor)).StatusCode);
        Assert.Equal(PlanTier.Premium, (await StateAsync()).Plan);
    }

    [Fact]
    public async Task The_circle_reports_its_new_plan()
    {
        await Subscribe(Sponsor);
        var response = await GetAsync($"/api/circles/{_circle}", Sponsor);

        var circle = await response.Content.ReadFromJsonAsync<JsonElement>(Ct);
        Assert.Equal("Premium", circle.GetProperty("plan").GetString());
    }

    [Fact]
    public async Task An_invalid_purchase_is_402_and_the_plan_is_unchanged()
    {
        var response = await Subscribe(Sponsor, "forged-token");

        Assert.Equal(HttpStatusCode.PaymentRequired, response.StatusCode);
        Assert.Equal(PlanTier.Free, (await StateAsync()).Plan);
    }

    [Fact]
    public async Task A_purchase_cannot_pay_for_two_circles()
    {
        var other = await SeedPlanCircleAsync("elder-9", "sponsor-9");
        await Subscribe("sponsor-9", "good-token", other);

        var response = await Subscribe(Sponsor);

        Assert.Equal(HttpStatusCode.Conflict, response.StatusCode);
        Assert.Equal(PlanTier.Free, (await StateAsync()).Plan);
    }

    [Fact]
    public async Task Without_a_connected_store_subscribing_is_501()
    {
        Factory.Purchases.NotConnected = true;

        Assert.Equal(HttpStatusCode.NotImplemented, (await Subscribe(Sponsor)).StatusCode);
        Assert.Equal(PlanTier.Free, (await StateAsync()).Plan);
    }

    [Theory]
    [InlineData(null)]
    [InlineData("")]
    [InlineData("   ")]
    public async Task A_missing_purchase_token_is_400(string? token)
    {
        Assert.Equal(HttpStatusCode.BadRequest, (await Subscribe(Sponsor, token)).StatusCode);
    }

    [Fact]
    public async Task A_missing_body_and_a_too_long_token_are_400()
    {
        Assert.Equal(HttpStatusCode.BadRequest, (await Post("subscribe", Sponsor)).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await Subscribe(Sponsor, new string('x', 1025))).StatusCode);
    }

    [Theory]
    [InlineData("subscribe")]
    [InlineData("cancel")]
    public async Task Only_the_sponsor_changes_the_plan(string action)
    {
        await SeedUserAsync("stranger", AuthRole.Caregiver);
        var body = action == "subscribe" ? new { purchaseToken = "good-token" } : null;

        Assert.Equal(HttpStatusCode.Unauthorized, (await Post(action, null, body)).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await Post(action, "stranger", body)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await Post(action, Second, body)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await Post(action, Elder, body)).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await Post(action, Sponsor, body, Guid.NewGuid())).StatusCode);
        Assert.Equal(PlanTier.Free, (await StateAsync()).Plan);
    }

    // ---- Cancel: grace period, then downgrade ----

    /// <summary>Moves the end of the grace period into the past and runs what the worker runs.</summary>
    private async Task<int> EndGraceAsync(Guid? circle = null)
    {
        using var _ = Factory.CreateDbScope(out var db);
        (await db.Circles.SingleAsync(c => c.Id == (circle ?? _circle), Ct)).PlanGraceUntil = DateTimeOffset.UtcNow.AddMinutes(-1);
        await db.SaveChangesAsync(Ct);
        return await Veiller.Api.Billing.PlanService.EndExpiredGracesAsync(db, DateTimeOffset.UtcNow, Ct);
    }

    private async Task<DateTimeOffset?> GraceAsync()
    {
        using var _ = Factory.CreateDbScope(out var db);
        return (await db.Circles.SingleAsync(c => c.Id == _circle, Ct)).PlanGraceUntil;
    }

    [Fact]
    public async Task Cancelling_keeps_Premium_for_a_grace_period_and_removes_nobody_yet()
    {
        await Subscribe(Sponsor);

        var response = await Post("cancel", Sponsor);

        var body = await response.Content.ReadFromJsonAsync<JsonElement>(Ct);
        Assert.Equal("Premium", body.GetProperty("plan").GetString());
        Assert.Equal(0, body.GetProperty("removedMembers").GetArrayLength());
        var graceUntil = body.GetProperty("graceUntil").GetDateTimeOffset();
        Assert.InRange((graceUntil - DateTimeOffset.UtcNow).TotalDays, 6.9, 7.1);
        var state = await StateAsync();
        Assert.Equal(PlanTier.Premium, state.Plan);
        Assert.Equal([Second, Third, Sponsor], state.Members);
    }

    [Fact]
    public async Task Cancelling_twice_does_not_move_the_end_of_the_grace_period()
    {
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);
        var first = await GraceAsync();

        var response = await Post("cancel", Sponsor);

        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        Assert.Equal(first, await GraceAsync());
    }

    [Fact]
    public async Task Cancelling_a_free_circle_changes_nothing()
    {
        var response = await Post("cancel", Sponsor);

        Assert.Equal("Free", (await response.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("plan").GetString());
        Assert.Null(await GraceAsync());
    }

    [Fact]
    public async Task The_circle_dto_exposes_the_grace_period_and_who_would_stay()
    {
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);

        var circle = await (await SendRawAsync(HttpMethod.Get, $"/api/circles/{_circle}", Sponsor, null)).Content.ReadFromJsonAsync<JsonElement>(Ct);

        Assert.NotEqual(JsonValueKind.Null, circle.GetProperty("planGraceUntil").ValueKind);
        var stays = circle.GetProperty("members").EnumerateArray()
            .Where(m => m.GetProperty("role").GetString() != "DataOwner")
            .ToDictionary(m => m.GetProperty("userId").GetString()!, m => m.GetProperty("staysAfterGrace").GetBoolean());
        Assert.Equal(new Dictionary<string, bool> { [Sponsor] = true, [Second] = true, [Third] = false }, stays);
    }

    [Fact]
    public async Task When_the_grace_period_ends_the_most_recent_caregivers_leave()
    {
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);

        Assert.Equal(1, await EndGraceAsync());

        var state = await StateAsync();
        Assert.Equal((PlanTier.Free, null), (state.Plan, state.Token));
        Assert.Equal([Second, Sponsor], state.Members);
        Assert.Null(await GraceAsync());
    }

    [Fact]
    public async Task The_grace_period_does_not_end_early()
    {
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);

        using var _ = Factory.CreateDbScope(out var db);
        Assert.Equal(0, await Veiller.Api.Billing.PlanService.EndExpiredGracesAsync(db, DateTimeOffset.UtcNow, Ct));
        Assert.Equal(PlanTier.Premium, (await StateAsync()).Plan);
    }

    [Fact]
    public async Task Downgrading_keeps_the_admin_and_the_sponsor_even_if_they_joined_last()
    {
        await Subscribe(Sponsor);
        using (var _ = Factory.CreateDbScope(out var db))
        {
            var sponsor = await db.CircleMembers.SingleAsync(m => m.UserId == Sponsor, Ct);
            db.CircleMembers.Remove(sponsor);
            db.CircleMembers.Add(new CircleMember
            {
                CircleId = _circle, UserId = Sponsor, Role = MemberRole.Admin, IsSponsor = true, JoinedAt = DateTimeOffset.UtcNow.AddDays(1),
            });
            await db.SaveChangesAsync(Ct);
        }
        await Post("cancel", Sponsor);

        await EndGraceAsync();

        Assert.Equal([Second, Sponsor], (await StateAsync()).Members);
    }

    [Fact]
    public async Task A_circle_within_the_free_limit_loses_nobody_when_the_grace_ends()
    {
        using (var _ = Factory.CreateDbScope(out var db))
        {
            db.CircleMembers.Remove(await db.CircleMembers.SingleAsync(m => m.UserId == Third, Ct));
            await db.SaveChangesAsync(Ct);
        }
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);

        await EndGraceAsync();

        Assert.Equal([Second, Sponsor], (await StateAsync()).Members);
    }

    [Fact]
    public async Task After_the_downgrade_the_purchase_can_pay_for_another_circle()
    {
        var other = await SeedPlanCircleAsync("elder-9", "sponsor-9");
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);
        await EndGraceAsync();

        Assert.Equal(HttpStatusCode.OK, (await Subscribe("sponsor-9", "good-token", other)).StatusCode);
    }

    // ---- Take over ----

    [Fact]
    public async Task A_caregiver_takes_the_subscription_over_during_the_grace_period()
    {
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);

        var response = await Post("take-over", Second, new { purchaseToken = "other-good-token" });

        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        Assert.Null(await GraceAsync());
        using var _ = Factory.CreateDbScope(out var db);
        var members = await db.CircleMembers.Where(m => m.CircleId == _circle).ToListAsync(Ct);
        Assert.Equal([Second], members.Where(m => m.IsSponsor).Select(m => m.UserId));
        Assert.Equal("other-good-token", (await db.Circles.SingleAsync(c => c.Id == _circle, Ct)).PlanPurchaseToken);
        using var scope = Factory.CreateDbScope(out var db2);
        Assert.Equal(0, await Veiller.Api.Billing.PlanService.EndExpiredGracesAsync(db2, DateTimeOffset.UtcNow.AddDays(30), Ct));
        Assert.Equal(PlanTier.Premium, (await StateAsync()).Plan);
    }

    [Fact]
    public async Task Taking_over_needs_a_grace_period_a_valid_purchase_and_a_caregiver()
    {
        await Subscribe(Sponsor);

        Assert.Equal(HttpStatusCode.Conflict, (await Post("take-over", Second, new { purchaseToken = "other-good-token" })).StatusCode);
        await Post("cancel", Sponsor);
        Assert.Equal(HttpStatusCode.PaymentRequired, (await Post("take-over", Second, new { purchaseToken = "bad" })).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await Post("take-over", Second, new { purchaseToken = "" })).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await Post("take-over", Elder, new { purchaseToken = "other-good-token" })).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await Post("take-over", "nobody", new { purchaseToken = "other-good-token" })).StatusCode);
        Assert.NotNull(await GraceAsync());
    }

    [Fact]
    public async Task The_sponsor_can_subscribe_again_during_the_grace_period()
    {
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);

        Assert.Equal(HttpStatusCode.OK, (await Subscribe(Sponsor, "other-good-token")).StatusCode);

        Assert.Null(await GraceAsync());
    }

    // ---- Choosing who stays ----

    [Fact]
    public async Task The_admin_chooses_who_stays_and_the_choice_is_applied_at_the_end()
    {
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);

        var put = await SendRawAsync(HttpMethod.Put, $"/api/circles/{_circle}/plan/keep-members", Sponsor, Json(new { userIds = new[] { Sponsor, Third } }));

        Assert.Equal(HttpStatusCode.NoContent, put.StatusCode);
        await EndGraceAsync();
        Assert.Equal([Third, Sponsor], (await StateAsync()).Members);
    }

    [Theory]
    [InlineData(0)]
    [InlineData(3)]
    public async Task The_choice_respects_the_free_limit(int count)
    {
        await Subscribe(Sponsor);
        await Post("cancel", Sponsor);
        var ids = new[] { Sponsor, Second, Third }.Take(count).ToArray();

        var put = await SendRawAsync(HttpMethod.Put, $"/api/circles/{_circle}/plan/keep-members", Sponsor, Json(new { userIds = ids }));

        Assert.Equal(HttpStatusCode.BadRequest, put.StatusCode);
    }

    [Fact]
    public async Task Only_the_admin_chooses_who_stays_and_only_during_the_grace_period()
    {
        await Subscribe(Sponsor);
        var url = $"/api/circles/{_circle}/plan/keep-members";

        Assert.Equal(HttpStatusCode.Conflict, (await SendRawAsync(HttpMethod.Put, url, Sponsor, Json(new { userIds = new[] { Sponsor } }))).StatusCode);
        await Post("cancel", Sponsor);
        Assert.Equal(HttpStatusCode.Forbidden, (await SendRawAsync(HttpMethod.Put, url, Second, Json(new { userIds = new[] { Second } }))).StatusCode);
        Assert.Equal(HttpStatusCode.BadRequest, (await SendRawAsync(HttpMethod.Put, url, Sponsor, Json(new { userIds = new[] { "stranger" } }))).StatusCode);
    }
}
