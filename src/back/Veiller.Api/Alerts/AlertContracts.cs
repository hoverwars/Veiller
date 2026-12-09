using Veiller.Api.Data.Entities;

namespace Veiller.Api.Alerts;

/// <summary>
/// <c>Value</c> is the measure that crossed the threshold (bpm, percent, systolic mmHg, minutes). <c>Notified</c> lists the first names
/// of the caregivers who received the push; <c>PatientPhone</c> is the elder's own phone, for the "call" button.
/// </summary>
public sealed record AlertDto(
    Guid Id,
    Guid CircleId,
    AlertType Type,
    AlertStatus Status,
    DateTimeOffset OpenedAt,
    DateTimeOffset? ResolvedAt,
    int? Value,
    AlertSeverity Severity,
    AlertResolution? Resolution,
    string? ResolvedByName,
    string PatientName,
    string? PatientPhone,
    IReadOnlyList<string> Notified);

/// <summary><c>Resolution</c> is <c>attended</c> (default) or <c>falseAlarm</c>.</summary>
public sealed record ResolveAlertRequest(string? Resolution);

public sealed record AlertRuleDto(AlertType Type, bool Enabled, int Threshold, string Unit);

public sealed record AlertRulesDto(IReadOnlyList<AlertRuleDto> Rules);

/// <summary>Members are nullable so that a missing one is a 400 from the validator, not a failed deserialization.</summary>
public sealed record SaveAlertRulesRequest(List<AlertRuleItem?>? Rules);

public sealed record AlertRuleItem(AlertType? Type, bool? Enabled, int? Threshold);

public sealed record RegisterDeviceRequest(string? Token, string? Platform);

public sealed record UnregisterDeviceRequest(string? Token);
