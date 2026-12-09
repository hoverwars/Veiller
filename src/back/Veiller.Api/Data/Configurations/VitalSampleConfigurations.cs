using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;
using Veiller.Api.Data.Entities;

namespace Veiller.Api.Data.Configurations;

public sealed class Spo2SampleConfiguration : IEntityTypeConfiguration<Spo2Sample>
{
    public void Configure(EntityTypeBuilder<Spo2Sample> builder)
    {
        builder.ToTable("spo2_samples");
        builder.HasKey(s => new { s.ElderId, s.Time });
        builder.Property(s => s.ElderId).HasMaxLength(128);
        builder.HasOne<User>().WithMany().HasForeignKey(s => s.ElderId).OnDelete(DeleteBehavior.Cascade);
    }
}

public sealed class BloodPressureSampleConfiguration : IEntityTypeConfiguration<BloodPressureSample>
{
    public void Configure(EntityTypeBuilder<BloodPressureSample> builder)
    {
        builder.ToTable("blood_pressure_samples");
        builder.HasKey(s => new { s.ElderId, s.Time });
        builder.Property(s => s.ElderId).HasMaxLength(128);
        builder.HasOne<User>().WithMany().HasForeignKey(s => s.ElderId).OnDelete(DeleteBehavior.Cascade);
    }
}

public sealed class LocationReadingConfiguration : IEntityTypeConfiguration<LocationReading>
{
    public void Configure(EntityTypeBuilder<LocationReading> builder)
    {
        builder.ToTable("location_readings");
        builder.HasKey(s => new { s.ElderId, s.Time });
        builder.Property(s => s.ElderId).HasMaxLength(128);
        builder.HasOne<User>().WithMany().HasForeignKey(s => s.ElderId).OnDelete(DeleteBehavior.Cascade);
    }
}

public sealed class ScreenTimeDayConfiguration : IEntityTypeConfiguration<ScreenTimeDay>
{
    public void Configure(EntityTypeBuilder<ScreenTimeDay> builder)
    {
        builder.ToTable("screen_time_days");
        builder.HasKey(s => new { s.ElderId, s.Date });
        builder.Property(s => s.ElderId).HasMaxLength(128);
        builder.HasOne<User>().WithMany().HasForeignKey(s => s.ElderId).OnDelete(DeleteBehavior.Cascade);
    }
}
