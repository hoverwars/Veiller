using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;
using Veiller.Api.Auth;
using Veiller.Api.Circles;
using Veiller.Api.Data;
using Veiller.Api.Data.Entities;
using Veiller.Api.Health;

namespace Veiller.Api.Demo;

/// <summary>Creates the demo accounts, circles and measurements. Safe to run again: it restores the documented state.</summary>
public sealed class DemoSeeder(
    VeillerDbContext db,
    IFirebaseAdmin admin,
    IFirebaseIdentityClient identity,
    TimeProvider clock,
    IOptions<DemoSeedOptions> options)
{
    private const string Origin = "demo-seed";
    private const string PurchaseToken = "demo-seed";
    private const int HistoryDays = 30;

    /// <summary>The demo personas live in Colombia: nights are built in that offset.</summary>
    private static readonly TimeSpan LocalOffset = TimeSpan.FromHours(-5);

    public async Task SeedAsync(CancellationToken ct)
    {
        var ids = new Dictionary<string, string>();
        foreach (var account in DemoData.Accounts) ids[account.Email] = await EnsureAccountAsync(account, ct);
        await RestoreCirclesAsync(ids, ct);
        await RefreshMeasurementsAsync(ct);
    }

    /// <summary>Rebuilds the demo measurements relative to now.</summary>
    public async Task RefreshMeasurementsAsync(CancellationToken ct)
    {
        foreach (var circle in DemoData.Circles)
        {
            db.ChangeTracker.Clear();
            var elderId = await db.Users.Where(u => u.Email == circle.OwnerEmail).Select(u => u.Id).SingleOrDefaultAsync(ct);
            if (elderId is null) continue;
            await ReplaceMeasurementsAsync(elderId, circle, ct);
        }
    }

    private async Task<string> EnsureAccountAsync(DemoAccount account, CancellationToken ct)
    {
        var password = options.Value.Password;
        FirebaseUser user;
        try
        {
            user = await admin.CreateUserAsync(account.Email, password, account.FullName, ct);
        }
        catch (EmailAlreadyExistsException)
        {
            user = await admin.GetUserByEmailAsync(account.Email, ct);
            // Updating a password signs the account out everywhere: only do it when somebody changed it.
            try
            {
                await identity.SignInWithPasswordAsync(account.Email, password, ct);
            }
            catch (AuthFailureException e) when (e.Failure == AuthFailure.InvalidCredentials)
            {
                await admin.UpdatePasswordAsync(user.Uid, password, ct);
            }
        }

        await admin.SetCustomClaimsAsync(user.Uid, new Dictionary<string, object>
        {
            ["role"] = account.Role.ToString().ToLowerInvariant(),
            ["onboardingCompleted"] = true,
        }, ct);

        // A row left behind by a deleted Firebase account would block the unique email.
        await db.Users.Where(u => u.Email == account.Email && u.Id != user.Uid).ExecuteDeleteAsync(ct);

        var row = await db.Users.SingleOrDefaultAsync(u => u.Id == user.Uid, ct);
        if (row is null)
        {
            row = new User
            {
                Id = user.Uid,
                Email = account.Email,
                FullName = account.FullName,
                Role = account.Role,
                CreatedAt = clock.GetUtcNow(),
            };
            db.Users.Add(row);
        }
        row.FullName = account.FullName;
        row.Phone = account.Phone;
        row.Relation = account.Relation;
        row.BirthDate = account.Age is { } age
            ? DateOnly.FromDateTime(clock.GetUtcNow().UtcDateTime).AddYears(-age).AddDays(-100)
            : null;
        await db.SaveChangesAsync(ct);
        return user.Uid;
    }

    /// <summary>Resets what the demo accounts did to the demo circles. Other accounts that joined them are left alone.</summary>
    private async Task RestoreCirclesAsync(IReadOnlyDictionary<string, string> ids, CancellationToken ct)
    {
        foreach (var circle in DemoData.Circles)
            await CircleService.EnsureOwnCircleAsync(db, ids[circle.OwnerEmail], clock, ct);

        var demoUserIds = ids.Values.ToList();
        var ownerIds = DemoData.Circles.Select(c => ids[c.OwnerEmail]).ToList();
        var circleIds = await db.Circles.Where(c => ownerIds.Contains(c.OwnerUserId)).ToDictionaryAsync(c => c.OwnerUserId, c => c.Id, ct);
        var allCircleIds = circleIds.Values.ToList();

        await using var transaction = await db.Database.BeginTransactionAsync(ct);
        await db.CircleMembers
            .Where(m => demoUserIds.Contains(m.UserId) && m.Role != MemberRole.DataOwner)
            .ExecuteDeleteAsync(ct);
        await db.JoinRequests.Where(r => demoUserIds.Contains(r.UserId)).ExecuteDeleteAsync(ct);
        await db.Consents.Where(c => ownerIds.Contains(c.UserId)).ExecuteDeleteAsync(ct);
        await db.InviteCodes.Where(c => allCircleIds.Contains(c.CircleId) || c.Code == DemoData.RosaInviteCode).ExecuteDeleteAsync(ct);
        db.ChangeTracker.Clear();

        var now = clock.GetUtcNow();
        foreach (var circle in DemoData.Circles)
        {
            var circleId = circleIds[ids[circle.OwnerEmail]];
            var row = await db.Circles.SingleAsync(c => c.Id == circleId, ct);
            row.Plan = circle.Plan;
            row.PlanPurchaseToken = circle.Plan == PlanTier.Premium ? PurchaseToken : null;

            // Join order is the display order.
            foreach (var (member, index) in circle.Members.Select((m, i) => (m, i)))
            {
                db.CircleMembers.Add(new CircleMember
                {
                    CircleId = circleId,
                    UserId = ids[member.Email],
                    Role = member.Role,
                    IsSponsor = member.Role == MemberRole.Admin,
                    JoinedAt = now.AddDays(-HistoryDays).AddMinutes(index),
                });
            }
        }

        var (caregiver, elder) = DemoData.PendingRequest;
        db.JoinRequests.Add(new JoinRequest { CircleId = circleIds[ids[elder]], UserId = ids[caregiver], CreatedAt = now });

        db.InviteCodes.Add(new InviteCode
        {
            CircleId = circleIds[ids[DemoData.Rosa]],
            Code = DemoData.RosaInviteCode,
            CreatedAt = now,
            ExpiresAt = now.AddDays(30),
        });

        // Carlos shares his ECG, to tell his consents apart from the defaults.
        db.Consents.Add(new Consent
        {
            UserId = ids[DemoData.Carlos], Type = Consents.HealthDataType.Ecg, Granted = true, GrantedAt = now, UpdatedAt = now,
        });

        await db.SaveChangesAsync(ct);
        await transaction.CommitAsync(ct);
    }

    private async Task ReplaceMeasurementsAsync(string elderId, DemoCircle circle, CancellationToken ct)
    {
        var now = clock.GetUtcNow().UtcDateTime;
        var lastSync = now - circle.LastSync;

        await using var transaction = await db.Database.BeginTransactionAsync(ct);
        await db.HeartRateRecords.Where(r => r.ElderId == elderId && r.Origin == Origin).ExecuteDeleteAsync(ct);
        await db.SleepSessions.Where(s => s.ElderId == elderId && s.Origin == Origin).ExecuteDeleteAsync(ct);

        if (circle.HeartRate is { } latest) AddHeartRate(elderId, latest, lastSync, now);
        if (circle.LastNightMinutes is { } lastNight) AddSleep(elderId, lastNight, now);
        await ReplaceVitalsAsync(elderId, circle, lastSync, now, ct);

        var status = await db.HealthSyncStatuses.SingleOrDefaultAsync(s => s.ElderId == elderId, ct);
        if (status is null)
        {
            status = new HealthSyncStatus { ElderId = elderId };
            db.HealthSyncStatuses.Add(status);
        }
        status.LastUploadAt = lastSync;
        status.WatchLastSeenAt = lastSync;

        await db.SaveChangesAsync(ct);
        await transaction.CommitAsync(ct);
    }

    /// <summary>Blood oxygen, blood pressure, screen time and position of the demo elder, rebuilt like the rest.</summary>
    private async Task ReplaceVitalsAsync(string elderId, DemoCircle circle, DateTime lastSync, DateTime now, CancellationToken ct)
    {
        await db.Spo2Samples.Where(s => s.ElderId == elderId).ExecuteDeleteAsync(ct);
        await db.BloodPressureSamples.Where(s => s.ElderId == elderId).ExecuteDeleteAsync(ct);
        await db.ScreenTimeDays.Where(s => s.ElderId == elderId).ExecuteDeleteAsync(ct);
        await db.LocationReadings.Where(s => s.ElderId == elderId).ExecuteDeleteAsync(ct);

        if (circle.Spo2 is { } spo2) db.Spo2Samples.Add(new Spo2Sample { ElderId = elderId, Time = lastSync, Percent = spo2 });
        if (circle.BloodPressure is { } bp) db.BloodPressureSamples.Add(new BloodPressureSample { ElderId = elderId, Time = lastSync, Systolic = bp.Systolic, Diastolic = bp.Diastolic });
        if (circle.ScreenMinutes is { } screen)
        {
            var today = DateOnly.FromDateTime(now + LocalOffset);
            for (var d = 0; d <= 7; d++)
                db.ScreenTimeDays.Add(new ScreenTimeDay { ElderId = elderId, Date = today.AddDays(-d), Minutes = d == 0 ? screen.Today : screen.Usual, UpdatedAt = now });
        }
        if (circle.MetersNorthOfHome is { } meters)
        {
            // One degree of latitude is about 111 km.
            db.LocationReadings.Add(new LocationReading
            {
                ElderId = elderId, Time = lastSync, Latitude = DemoData.HomeLatitude + meters / 111_000.0, Longitude = DemoData.HomeLongitude, AccuracyMeters = 20,
            });
            var home = await db.Circles.SingleAsync(c => c.OwnerUserId == elderId, ct);
            if (home.ZoneRadiusMeters < Location.Geo.MinZoneRadius) home.ZoneRadiusMeters = 500;
            if (home.ZoneLatitude is null)
            {
                home.ZoneLatitude = DemoData.HomeLatitude;
                home.ZoneLongitude = DemoData.HomeLongitude;
                home.ZoneLabel = "Casa";
            }
        }
    }

    /// <summary>One sample per hour over the last 30 days, calmer at night, ending on <paramref name="latest"/>.</summary>
    private void AddHeartRate(string elderId, int latest, DateTime lastSync, DateTime now)
    {
        var samples = Enumerable.Range(1, HistoryDays * 24)
            .Select(hoursBack => lastSync.AddHours(-hoursBack))
            .Select(time =>
            {
                var localHour = (time + LocalOffset).Hour;
                var baseline = localHour is >= 23 or < 7 ? 62 : 74;
                // Deterministic wobble, so that a refresh does not reshuffle the charts.
                var wobble = (time.DayOfYear * 7 + localHour * 3) % 9 - 4;
                return (Time: time, Bpm: baseline + wobble);
            })
            .Append((Time: lastSync, Bpm: latest));

        foreach (var day in samples.GroupBy(s => DateOnly.FromDateTime(s.Time)))
        {
            var id = $"demo-hr-{day.Key:yyyyMMdd}";
            db.HeartRateRecords.Add(new HeartRateRecord
            {
                ElderId = elderId,
                HcRecordId = id,
                Start = day.Min(s => s.Time),
                End = day.Max(s => s.Time),
                Origin = Origin,
                UpdatedAt = now,
                Samples = day.Select(s => new HeartRateSample { ElderId = elderId, HcRecordId = id, Time = s.Time, Bpm = s.Bpm }).ToList(),
            });
        }
    }

    /// <summary>One night per day, ending at 06:30 local time; the most recent one lasts <paramref name="lastNight"/>.</summary>
    private void AddSleep(string elderId, int lastNight, DateTime now)
    {
        var wakeUp = (now + LocalOffset).Date.AddHours(6.5) - LocalOffset;
        if (wakeUp > now) wakeUp = wakeUp.AddDays(-1);

        for (var night = 0; night < HistoryDays; night++)
        {
            var end = wakeUp.AddDays(-night);
            var minutes = night == 0 ? lastNight : 390 + (end.DayOfYear * 17) % 60;
            db.SleepSessions.Add(new SleepSession
            {
                ElderId = elderId,
                HcRecordId = $"demo-sleep-{end:yyyyMMdd}",
                Start = end.AddMinutes(-minutes),
                End = end,
                ZoneOffset = "-05:00",
                Origin = Origin,
                UpdatedAt = now,
            });
        }
    }
}
