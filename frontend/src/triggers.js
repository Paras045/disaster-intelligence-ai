export const TRIGGER_LEVELS = [
  { level: 'NONE', label: 'None', color: '#64748b' },
  { level: 'TRIGGER_1', label: 'Trigger 1 · Watch', color: '#eab308' },
  { level: 'TRIGGER_2', label: 'Trigger 2 · Warning', color: '#f97316' },
  { level: 'TRIGGER_3', label: 'Trigger 3 · Severe', color: '#dc2626' },
  {
    level: 'INSUFFICIENT_DATA',
    label: 'Insufficient data',
    color: '#94a3b8',
  },
]

export function triggerPresentation(level) {
  return TRIGGER_LEVELS.find((item) => item.level === level)
    ?? TRIGGER_LEVELS.find((item) => item.level === 'INSUFFICIENT_DATA')
}

export function triggerMapColor(level) {
  return triggerPresentation(level).color
}

function number(value, digits = 1) {
  return Number.isFinite(Number(value))
    ? Number(value).toLocaleString('en-IN', {
        maximumFractionDigits: digits,
      })
    : 'Unavailable'
}

export function formatTriggerReason(reason) {
  if (!reason || typeof reason !== 'object') {
    return 'Unavailable reason'
  }

  switch (reason.name) {
    case 'spi':
      return `SPI ${number(reason.value)}`
    case 'seasonal_rainfall_deficit_pct':
      return `Deficit ${number(reason.value)}%`
    case 'dry_spell_days':
      return `Dry spell ${number(reason.value, 0)} days`
    case 'forecast_discharge_m3s':
      return `Forecast discharge ${number(reason.value)} m³/s`
    case 'forecast_rainfall_mm_24h':
      return `Forecast rainfall ${number(reason.value)} mm/24h`
    case 'station_current_discharge_m3s':
    case 'current_discharge_m3s':
      return `Station discharge ${number(reason.value)} m³/s`
    default:
      return `${String(reason.name ?? 'Trigger value').replaceAll('_', ' ')}: ${number(reason.value)}`
  }
}

export function triggerReasonText(trigger) {
  const reasons = Array.isArray(trigger?.reason_values)
    ? trigger.reason_values.map(formatTriggerReason)
    : []
  if (reasons.length > 0) {
    return reasons.join(', ')
  }
  if (trigger?.trigger_level === 'INSUFFICIENT_DATA') {
    return Array.isArray(trigger.missing_inputs) && trigger.missing_inputs.length > 0
      ? `Missing: ${trigger.missing_inputs.join(', ').replaceAll('_', ' ')}`
      : 'Required data is unavailable or too short.'
  }
  return 'No trigger criteria exceeded.'
}

export function triggerFromAlert(alert) {
  if (!String(alert?.alertType ?? alert?.alert_type ?? '').endsWith('_TRIGGER')) {
    return null
  }

  const level = String(alert.title ?? '').match(/TRIGGER_[123]/)?.[0]
  if (!level) {
    return null
  }

  const marker = '. Trigger reason values: '
  const description = String(alert.description ?? '')
  const markerIndex = description.indexOf(marker)
  const label = markerIndex >= 0
    ? description.slice(0, markerIndex)
    : description
  let reasonValues = []
  if (markerIndex >= 0) {
    try {
      const parsed = JSON.parse(description.slice(markerIndex + marker.length))
      reasonValues = Array.isArray(parsed) ? parsed : []
    } catch {
      reasonValues = []
    }
  }

  return {
    trigger_level: level,
    trigger_label: triggerPresentation(level).label,
    reason_values: reasonValues,
    label,
  }
}
