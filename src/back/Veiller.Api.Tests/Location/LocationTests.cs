using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.EntityFrameworkCore;
using Veiller.Api.Consents;
using Veiller.Api.Data.Entities;
using Veiller.Api.Location;
using Veiller.Api.Tests.Alerts;

namespace Veiller.Api.Tests.Location;

public sealed class LocationTests : AlertApiTestBase
{
    private const string Laura = "laura";
    private const string Elder = "rosa";
    // Bogotá, Plaza de Bolívar, and a point about 4 km north of it.
    private const double HomeLat = 4.5981, HomeLon = -74.0760;
    private const double FarLat = 4.6340, FarLon = -74.0760;

    private static object Point(DateTimeOffset time, double lat, double lon, int? accuracy = 20) =>
        new { time, latitude = lat, longitude = lon, accuracyMeters = accuracy };

    private Task<HttpResponseMessage> UploadAsync(string uid, params object[] readings) =>
        SendJsonAsync(HttpMethod.Post, "/api/location", uid, new { readings });

    private async Task<Guid> CircleWithZoneAsync()
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura);
        var response = await SendJsonAsync(HttpMethod.Put, $"/api/circles/{circle}/zone", Laura,
            new { latitude = HomeLat, longitude = HomeLon, radiusMeters = 500, label = "Casa" });
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        return circle;
    }

    // ---- Geometry ----

    [Fact]
    public void Distance_is_about_four_kilometers_for_the_test_points()
    {
        var meters = Geo.DistanceMeters(HomeLat, HomeLon, FarLat, FarLon);
        Assert.InRange(meters, 3900, 4100);
        Assert.Equal(0, Geo.DistanceMeters(HomeLat, HomeLon, HomeLat, HomeLon), 3);
    }

    [Theory]
    [InlineData(91, 0, false)]
    [InlineData(0, 181, false)]
    [InlineData(double.NaN, 0, false)]
    [InlineData(4.6, -74.0, true)]
    public void Coordinates_are_validated(double lat, double lon, bool valid) => Assert.Equal(valid, Geo.IsValid(lat, lon));

    // ---- Upload ----

    [Fact]
    public async Task The_elder_uploads_readings_idempotently()
    {
        await SeedAdminCircleAsync(Elder, Laura);
        var at = DateTimeOffset.UtcNow.AddMinutes(-3);

        var first = await (await UploadAsync(Elder, Point(at, HomeLat, HomeLon))).Content.ReadFromJsonAsync<JsonElement>(Ct);
        await UploadAsync(Elder, Point(at, HomeLat, HomeLon));

        Assert.Equal(1, first.GetProperty("accepted").GetInt32());
        using var _ = Factory.CreateDbScope(out var db);
        Assert.Equal(1, await db.LocationReadings.CountAsync(Ct));
    }

    [Fact]
    public async Task Invalid_readings_are_counted_and_skipped()
    {
        await SeedAdminCircleAsync(Elder, Laura);
        var now = DateTimeOffset.UtcNow;

        var body = await (await UploadAsync(Elder,
            Point(now.AddMinutes(-1), 95, 0),
            Point(now.AddHours(2), HomeLat, HomeLon),
            Point(now.AddDays(-30), HomeLat, HomeLon),
            Point(now.AddMinutes(-2), HomeLat, HomeLon))).Content.ReadFromJsonAsync<JsonElement>(Ct);

        Assert.Equal(1, body.GetProperty("accepted").GetInt32());
        Assert.Equal(3, body.GetProperty("rejected").GetInt32());
    }

    [Theory]
    [InlineData(0)]
    [InlineData(101)]
    public async Task The_batch_size_is_bounded(int count)
    {
        await SeedAdminCircleAsync(Elder, Laura);
        var readings = Enumerable.Range(0, count).Select(i => Point(DateTimeOffset.UtcNow.AddSeconds(-i - 1), HomeLat, HomeLon)).ToArray();

        Assert.Equal(HttpStatusCode.BadRequest, (await UploadAsync(Elder, readings)).StatusCode);
    }

    [Fact]
    public async Task Only_an_elder_can_upload_and_it_needs_the_consent()
    {
        await SeedAdminCircleAsync(Elder, Laura);

        Assert.Equal(HttpStatusCode.Forbidden, (await UploadAsync(Laura, Point(DateTimeOffset.UtcNow.AddMinutes(-1), HomeLat, HomeLon))).StatusCode);
        Assert.Equal(HttpStatusCode.Unauthorized, (await UploadAsync(null!, Point(DateTimeOffset.UtcNow.AddMinutes(-1), HomeLat, HomeLon))).StatusCode);
    }

    // ---- Reading the position ----

    [Fact]
    public async Task A_caregiver_sees_the_latest_position_and_whether_it_is_inside_the_zone()
    {
        var circle = await CircleWithZoneAsync();
        await UploadAsync(Elder, Point(DateTimeOffset.UtcNow.AddMinutes(-8), HomeLat + 0.001, HomeLon));

        var location = await (await GetAsync($"/api/patients/{circle}/location", Laura)).Content.ReadFromJsonAsync<JsonElement>(Ct);

        Assert.True(location.GetProperty("insideZone").GetBoolean());
        Assert.InRange(location.GetProperty("ageMinutes").GetInt32(), 7, 9);
        Assert.Equal("Casa", location.GetProperty("zone").GetProperty("label").GetString());
        Assert.Equal(20, location.GetProperty("accuracyMeters").GetInt32());
    }

    [Fact]
    public async Task Without_a_reading_there_is_nothing_to_show()
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura);

        Assert.Equal(HttpStatusCode.NoContent, (await GetAsync($"/api/patients/{circle}/location", Laura)).StatusCode);
    }

    [Fact]
    public async Task A_withdrawn_consent_hides_the_position()
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura);
        await UploadAsync(Elder, Point(DateTimeOffset.UtcNow.AddMinutes(-2), HomeLat, HomeLon));
        await RevokeConsentAsync(Elder, HealthDataType.Location);

        Assert.Equal(HttpStatusCode.NoContent, (await GetAsync($"/api/patients/{circle}/location", Laura)).StatusCode);
        Assert.Equal(HttpStatusCode.Forbidden, (await UploadAsync(Elder, Point(DateTimeOffset.UtcNow.AddMinutes(-1), HomeLat, HomeLon))).StatusCode);
    }

    [Fact]
    public async Task Strangers_and_the_elder_get_404()
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura);
        await SeedUserAsync("stranger", Veiller.Api.Auth.Role.Caregiver);

        Assert.Equal(HttpStatusCode.NotFound, (await GetAsync($"/api/patients/{circle}/location", "stranger")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await GetAsync($"/api/patients/{circle}/location", Elder)).StatusCode);
    }

    // ---- Zone ----

    [Theory]
    [InlineData(91.0, -74.0, 500)]
    [InlineData(4.6, -74.0, 50)]
    [InlineData(4.6, -74.0, 9000)]
    public async Task An_invalid_zone_is_400(double lat, double lon, int radius)
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura);

        var response = await SendJsonAsync(HttpMethod.Put, $"/api/circles/{circle}/zone", Laura, new { latitude = lat, longitude = lon, radiusMeters = radius });

        Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
    }

    [Fact]
    public async Task Only_the_admin_or_the_owner_can_change_the_zone()
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura, "juan");

        var asCaregiver = await SendJsonAsync(HttpMethod.Put, $"/api/circles/{circle}/zone", "juan", new { latitude = HomeLat, longitude = HomeLon });
        var asOwner = await SendJsonAsync(HttpMethod.Put, $"/api/circles/{circle}/zone", Elder, new { latitude = HomeLat, longitude = HomeLon });

        Assert.Equal(HttpStatusCode.Forbidden, asCaregiver.StatusCode);
        Assert.Equal(HttpStatusCode.OK, asOwner.StatusCode);
    }

    [Fact]
    public async Task Clearing_the_zone_removes_it()
    {
        var circle = await CircleWithZoneAsync();

        Assert.Equal(HttpStatusCode.NoContent, (await SendJsonAsync(HttpMethod.Delete, $"/api/circles/{circle}/zone", Laura, null)).StatusCode);

        using var _ = Factory.CreateDbScope(out var db);
        Assert.Null((await db.Circles.SingleAsync(c => c.Id == circle, Ct)).ZoneLatitude);
    }

    // ---- Out of zone alert ----

    [Fact]
    public async Task Staying_outside_the_zone_long_enough_opens_an_alert()
    {
        var circle = await CircleWithZoneAsync();
        var now = DateTimeOffset.UtcNow;

        await UploadAsync(Elder, Point(now.AddMinutes(-20), FarLat, FarLon), Point(now.AddMinutes(-1), FarLat, FarLon));

        var alert = Assert.Single(await StoredAlertsAsync(circle));
        Assert.Equal(AlertType.OutOfZone, alert.Type);
        Assert.InRange(alert.Value!.Value, 18, 20);
    }

    [Fact]
    public async Task A_short_excursion_opens_nothing()
    {
        var circle = await CircleWithZoneAsync();
        var now = DateTimeOffset.UtcNow;

        await UploadAsync(Elder, Point(now.AddMinutes(-30), HomeLat, HomeLon), Point(now.AddMinutes(-2), FarLat, FarLon));

        Assert.Empty(await StoredAlertsAsync(circle));
    }

    [Fact]
    public async Task Coming_back_closes_the_alert_automatically()
    {
        var circle = await CircleWithZoneAsync();
        var now = DateTimeOffset.UtcNow;
        await UploadAsync(Elder, Point(now.AddMinutes(-30), FarLat, FarLon), Point(now.AddMinutes(-10), FarLat, FarLon));
        Assert.Single(await StoredAlertsAsync(circle));

        await UploadAsync(Elder, Point(now.AddMinutes(-1), HomeLat, HomeLon));

        var alert = Assert.Single(await StoredAlertsAsync(circle));
        Assert.Equal(AlertStatus.Resolved, alert.Status);
        Assert.Equal(AlertResolution.Auto, alert.Resolution);
    }

    [Fact]
    public async Task Without_a_zone_there_is_no_out_of_zone_alert()
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura);
        var now = DateTimeOffset.UtcNow;

        await UploadAsync(Elder, Point(now.AddMinutes(-40), FarLat, FarLon), Point(now.AddMinutes(-1), FarLat, FarLon));

        Assert.Empty(await StoredAlertsAsync(circle));
    }

    // ---- Ask for help ----

    [Fact]
    public async Task The_elder_asking_for_help_opens_one_critical_alert_and_notifies_caregivers()
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura);
        await AddDeviceTokenAsync(Laura, "tok-laura");

        var first = await SendJsonAsync(HttpMethod.Post, "/api/elder/alert", Elder, new { latitude = HomeLat, longitude = HomeLon, accuracyMeters = 15 });
        var second = await SendJsonAsync(HttpMethod.Post, "/api/elder/alert", Elder, null);

        Assert.Equal(HttpStatusCode.OK, first.StatusCode);
        Assert.True((await first.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("created").GetBoolean());
        Assert.False((await second.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("created").GetBoolean());
        var alert = Assert.Single(await StoredAlertsAsync(circle));
        Assert.Equal(AlertType.Manual, alert.Type);
        Assert.Equal("Critical", (await AlertsOfAsync(circle, Laura))[0].GetProperty("severity").GetString());
        Assert.Single(Factory.Push.Sent);
        using var _ = Factory.CreateDbScope(out var db);
        Assert.Equal(1, await db.LocationReadings.CountAsync(Ct));
    }

    [Fact]
    public async Task After_it_is_resolved_the_elder_can_ask_again()
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura);
        await SendJsonAsync(HttpMethod.Post, "/api/elder/alert", Elder, null);
        var id = FirstId(await AlertsOfAsync(circle, Laura));
        await SendJsonAsync(HttpMethod.Post, $"/api/circles/{circle}/alerts/{id}/resolve", Laura, null);

        var again = await SendJsonAsync(HttpMethod.Post, "/api/elder/alert", Elder, null);

        Assert.True((await again.Content.ReadFromJsonAsync<JsonElement>(Ct)).GetProperty("created").GetBoolean());
        Assert.Equal(2, (await StoredAlertsAsync(circle)).Count);
    }

    [Fact]
    public async Task Caregivers_cannot_use_the_help_button()
    {
        await SeedAdminCircleAsync(Elder, Laura);

        Assert.Equal(HttpStatusCode.Forbidden, (await SendJsonAsync(HttpMethod.Post, "/api/elder/alert", Laura, null)).StatusCode);
    }

    [Fact]
    public async Task The_position_is_not_stored_without_the_consent_but_the_alert_still_opens()
    {
        var circle = await SeedAdminCircleAsync(Elder, Laura);
        await RevokeConsentAsync(Elder, HealthDataType.Location);

        await SendJsonAsync(HttpMethod.Post, "/api/elder/alert", Elder, new { latitude = HomeLat, longitude = HomeLon });

        Assert.Single(await StoredAlertsAsync(circle));
        using var _ = Factory.CreateDbScope(out var db);
        Assert.Equal(0, await db.LocationReadings.CountAsync(Ct));
    }
}
