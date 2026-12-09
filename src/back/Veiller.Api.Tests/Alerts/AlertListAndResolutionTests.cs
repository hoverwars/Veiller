using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using Veiller.Api.Consents;
using Veiller.Api.Data.Entities;

namespace Veiller.Api.Tests.Alerts;

/// <summary>What the caregiver app reads: one list over every followed circle, the detail, and how an alert was closed.</summary>
public sealed class AlertListAndResolutionTests : AlertApiTestBase
{
    private const string Laura = "laura";
    private const string Juan = "juan";

    private async Task<Guid> SeedAlertAsync(Guid circle, AlertType type, AlertStatus status = AlertStatus.New, int minutesAgo = 0)
    {
        using var _ = Factory.CreateDbScope(out var db);
        var alert = new Alert
        {
            CircleId = circle, Type = type, Status = status, Active = status != AlertStatus.Resolved,
            OpenedAt = DateTimeOffset.UtcNow.AddMinutes(-minutesAgo), Value = 128,
        };
        db.Alerts.Add(alert);
        await db.SaveChangesAsync(Ct);
        return alert.Id;
    }

    private async Task<JsonElement> AllAsync(string uid, string query = "")
    {
        var response = await GetAsync($"/api/alerts{query}", uid);
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        return await response.Content.ReadFromJsonAsync<JsonElement>(Ct);
    }

    private async Task NameAsync(string uid, string fullName, string? phone = null)
    {
        using var _ = Factory.CreateDbScope(out var db);
        var user = await db.Users.SingleAsync(u => u.Id == uid, Ct);
        user.FullName = fullName;
        user.Phone = phone;
        await db.SaveChangesAsync(Ct);
    }

    [Fact]
    public async Task The_aggregated_list_covers_every_followed_circle_and_nothing_else()
    {
        var rosa = await SeedAdminCircleAsync("rosa", Laura, Juan);
        var carlos = await SeedAdminCircleAsync("carlos", Juan);
        var elena = await SeedAdminCircleAsync("elena", "someone-else");
        await SeedAlertAsync(rosa, AlertType.HeartRateHigh, minutesAgo: 4);
        await SeedAlertAsync(carlos, AlertType.SleepLow, minutesAgo: 60);
        await SeedAlertAsync(elena, AlertType.NoSync);

        var mine = await AllAsync(Laura);
        var onlyRosa = await AllAsync(Juan, $"?circleId={rosa}");
        var both = await AllAsync(Juan);

        Assert.Single(mine.EnumerateArray());
        Assert.Single(onlyRosa.EnumerateArray());
        Assert.Equal(2, both.GetArrayLength());
        Assert.Empty((await AllAsync(Laura, $"?circleId={elena}")).EnumerateArray());
        Assert.Equal(HttpStatusCode.Unauthorized, (await GetAsync("/api/alerts", null)).StatusCode);
    }

    [Fact]
    public async Task The_elder_gets_no_alerts_about_themselves()
    {
        var rosa = await SeedAdminCircleAsync("rosa", Laura);
        await SeedAlertAsync(rosa, AlertType.HeartRateHigh);

        Assert.Empty((await AllAsync("rosa")).EnumerateArray());
    }

    [Fact]
    public async Task Alerts_say_who_they_are_about_who_was_notified_and_how_serious_they_are()
    {
        var rosa = await SeedAdminCircleAsync("rosa", Laura, Juan);
        await NameAsync("rosa", "Rosa Martínez", "3001112233");
        await NameAsync(Laura, "Laura Gómez");
        await NameAsync(Juan, "Juan Rodríguez");
        await SeedAlertAsync(rosa, AlertType.HeartRateHigh);

        var alert = (await AllAsync(Laura))[0];

        Assert.Equal("Rosa Martínez", alert.GetProperty("patientName").GetString());
        Assert.Equal("3001112233", alert.GetProperty("patientPhone").GetString());
        Assert.Equal(["Laura", "Juan"], alert.GetProperty("notified").EnumerateArray().Select(n => n.GetString()));
        Assert.Equal("Critical", alert.GetProperty("severity").GetString());
    }

    [Theory]
    [InlineData("critical", 1)]
    [InlineData("warning", 1)]
    [InlineData("info", 1)]
    public async Task The_severity_filter_follows_the_alert_type(string severity, int expected)
    {
        var rosa = await SeedAdminCircleAsync("rosa", Laura);
        await SeedAlertAsync(rosa, AlertType.HeartRateHigh);
        await SeedAlertAsync(rosa, AlertType.NoSync);
        await SeedAlertAsync(rosa, AlertType.SleepLow);

        Assert.Equal(expected, (await AllAsync(Laura, $"?severity={severity}")).GetArrayLength());
    }

    [Fact]
    public async Task The_open_filter_returns_alerts_nobody_resolved()
    {
        var rosa = await SeedAdminCircleAsync("rosa", Laura);
        await SeedAlertAsync(rosa, AlertType.HeartRateHigh, AlertStatus.New);
        await SeedAlertAsync(rosa, AlertType.SleepLow, AlertStatus.Seen);
        await SeedAlertAsync(rosa, AlertType.NoSync, AlertStatus.Resolved);

        Assert.Equal(2, (await AllAsync(Laura, "?status=open")).GetArrayLength());
        Assert.Equal(1, (await AlertsOfAsync(rosa, Laura, "?status=resolved")).GetArrayLength());
    }

    [Theory]
    [InlineData("?severity=huge")]
    [InlineData("?status=whatever")]
    [InlineData("?limit=0")]
    public async Task Invalid_filters_are_400(string query)
    {
        await SeedUserAsync(Laura, Veiller.Api.Auth.Role.Caregiver);
        Assert.Equal(HttpStatusCode.BadRequest, (await GetAsync($"/api/alerts{query}", Laura)).StatusCode);
    }

    [Fact]
    public async Task The_detail_is_visible_to_caregivers_only()
    {
        var rosa = await SeedAdminCircleAsync("rosa", Laura);
        var id = await SeedAlertAsync(rosa, AlertType.HeartRateHigh);
        await SeedUserAsync("stranger", Veiller.Api.Auth.Role.Caregiver);

        Assert.Equal(HttpStatusCode.OK, (await GetAsync($"/api/circles/{rosa}/alerts/{id}", Laura)).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await GetAsync($"/api/circles/{rosa}/alerts/{id}", "stranger")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await GetAsync($"/api/circles/{rosa}/alerts/{id}", "rosa")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await GetAsync($"/api/circles/{rosa}/alerts/{Guid.NewGuid()}", Laura)).StatusCode);
    }

    [Fact]
    public async Task Resolving_records_who_did_it_and_attended_is_the_default()
    {
        var rosa = await SeedAdminCircleAsync("rosa", Laura, Juan);
        await NameAsync(Juan, "Juan Rodríguez");
        var id = await SeedAlertAsync(rosa, AlertType.HeartRateHigh);

        Assert.Equal(HttpStatusCode.NoContent, (await SendJsonAsync(HttpMethod.Post, $"/api/circles/{rosa}/alerts/{id}/resolve", Juan, null)).StatusCode);

        var alert = await (await GetAsync($"/api/circles/{rosa}/alerts/{id}", Laura)).Content.ReadFromJsonAsync<JsonElement>(Ct);
        Assert.Equal("Resolved", alert.GetProperty("status").GetString());
        Assert.Equal("Attended", alert.GetProperty("resolution").GetString());
        Assert.Equal("Juan Rodríguez", alert.GetProperty("resolvedByName").GetString());
    }

    [Fact]
    public async Task A_false_alarm_is_recorded_and_the_first_resolution_wins()
    {
        var rosa = await SeedAdminCircleAsync("rosa", Laura, Juan);
        var id = await SeedAlertAsync(rosa, AlertType.HeartRateHigh);

        await SendJsonAsync(HttpMethod.Post, $"/api/circles/{rosa}/alerts/{id}/resolve", Laura, new { resolution = "falseAlarm" });
        await SendJsonAsync(HttpMethod.Post, $"/api/circles/{rosa}/alerts/{id}/resolve", Juan, new { resolution = "attended" });

        var stored = (await StoredAlertsAsync(rosa)).Single();
        Assert.Equal(AlertResolution.FalseAlarm, stored.Resolution);
        Assert.Equal(Laura, stored.ResolvedByUserId);
    }

    [Fact]
    public async Task An_unknown_resolution_is_400_and_changes_nothing()
    {
        var rosa = await SeedAdminCircleAsync("rosa", Laura);
        var id = await SeedAlertAsync(rosa, AlertType.HeartRateHigh);

        var response = await SendJsonAsync(HttpMethod.Post, $"/api/circles/{rosa}/alerts/{id}/resolve", Laura, new { resolution = "maybe" });

        Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
        Assert.Equal(AlertStatus.New, (await StoredAlertsAsync(rosa)).Single().Status);
    }

    [Fact]
    public async Task An_alert_closed_by_the_evaluator_is_marked_automatic()
    {
        var rosa = await SeedAdminCircleAsync(Elder, Laura);
        await SyncRecentBpmAsync(Elder, "hr-1", 130);
        await SyncRecentBpmAsync(Elder, "hr-2", 70);

        var stored = (await StoredAlertsAsync(rosa)).Single();
        Assert.Equal(AlertStatus.Resolved, stored.Status);
        Assert.Equal(AlertResolution.Auto, stored.Resolution);
        Assert.Null(stored.ResolvedByUserId);
    }

    // ---- New rules: blood oxygen and blood pressure ----

    private static Dictionary<string, object?> Vitals(object[]? spo2 = null, object[]? pressure = null)
    {
        var body = Body();
        body["schemaVersion"] = 2;
        if (spo2 is not null) body["spo2Samples"] = spo2;
        if (pressure is not null) body["bloodPressureSamples"] = pressure;
        return body;
    }

    [Fact]
    public async Task A_low_blood_oxygen_reading_opens_an_alert()
    {
        var rosa = await SeedAdminCircleAsync(Elder, Laura);
        await SyncOkAsync(Elder, Vitals(spo2: [new { time = DateTimeOffset.UtcNow.AddMinutes(-5), percent = 86 }]));

        var alert = Assert.Single(await StoredAlertsAsync(rosa));
        Assert.Equal(AlertType.Spo2Low, alert.Type);
        Assert.Equal(86, alert.Value);
    }

    [Fact]
    public async Task A_normal_blood_oxygen_reading_opens_nothing()
    {
        var rosa = await SeedAdminCircleAsync(Elder, Laura);
        await SyncOkAsync(Elder, Vitals(spo2: [new { time = DateTimeOffset.UtcNow.AddMinutes(-5), percent = 96 }]));

        Assert.Empty(await StoredAlertsAsync(rosa));
    }

    [Fact]
    public async Task A_high_blood_pressure_reading_opens_an_alert_with_the_systolic_value()
    {
        var rosa = await SeedAdminCircleAsync(Elder, Laura);
        await SyncOkAsync(Elder, Vitals(pressure: [new { time = DateTimeOffset.UtcNow.AddMinutes(-5), systolic = 182, diastolic = 110 }]));

        var alert = Assert.Single(await StoredAlertsAsync(rosa));
        Assert.Equal(AlertType.BloodPressureHigh, alert.Type);
        Assert.Equal(182, alert.Value);
    }

    [Fact]
    public async Task A_withdrawn_consent_silences_the_vital_alerts()
    {
        var rosa = await SeedAdminCircleAsync(Elder, Laura);
        await RevokeConsentAsync(Elder, HealthDataType.Spo2);
        await SyncOkAsync(Elder, Vitals(spo2: [new { time = DateTimeOffset.UtcNow.AddMinutes(-5), percent = 80 }]));

        Assert.Empty(await StoredAlertsAsync(rosa));
    }

    [Fact]
    public async Task The_manual_type_cannot_be_configured_as_a_rule()
    {
        var rosa = await SeedAdminCircleAsync(Elder, Laura);

        var response = await SendJsonAsync(HttpMethod.Put, $"/api/circles/{rosa}/alert-rules", Laura,
            new { rules = new[] { new { type = "Manual", enabled = false, threshold = 60 } } });

        Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
    }
}
