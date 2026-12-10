const VALID_TRIGGER_LEVELS = new Set([
  'NONE',
  'TRIGGER_1',
  'TRIGGER_2',
  'TRIGGER_3',
  'INSUFFICIENT_DATA',
])
const ELEVATED_TRIGGER_LEVELS = new Set(['TRIGGER_2', 'TRIGGER_3'])

function isValidTriggerLevel(level) {
  return VALID_TRIGGER_LEVELS.has(level)
}

export function countDroughtTriggerTargets(response) {
  if (response?.hazard !== 'DROUGHT' || !Array.isArray(response.districts)) {
    throw new Error('The public drought trigger response is invalid.')
  }

  let districtCount = 0
  const elevatedStations = new Set()

  for (const district of response.districts) {
    if (
      !district ||
      !isValidTriggerLevel(district.trigger_level) ||
      !Array.isArray(district.stations)
    ) {
      throw new Error('The public drought district data is invalid.')
    }

    if (ELEVATED_TRIGGER_LEVELS.has(district.trigger_level)) {
      districtCount += 1
    }

    for (const station of district.stations) {
      if (
        !station ||
        typeof station.station_id !== 'string' ||
        !station.station_id.trim() ||
        !isValidTriggerLevel(station.trigger_level)
      ) {
        throw new Error('The public drought station data is invalid.')
      }

      if (ELEVATED_TRIGGER_LEVELS.has(station.trigger_level)) {
        elevatedStations.add(station.station_id)
      }
    }
  }

  return {
    districtCount,
    stationCount: elevatedStations.size,
  }
}

export async function loadOverviewAlertCount({
  isStaff,
  getActiveAlerts,
  getDistrictDroughtTriggers,
  signal,
}) {
  if (isStaff) {
    const alerts = await getActiveAlerts({ signal })
    if (!Array.isArray(alerts)) {
      throw new Error('The staff alert list response is invalid.')
    }
    return {
      value: alerts.length,
      detail: 'Active alerts from the staff alert list',
    }
  }

  const response = await getDistrictDroughtTriggers({ signal })
  const { districtCount, stationCount } = countDroughtTriggerTargets(response)
  return {
    value: `${districtCount} / ${stationCount}`,
    detail:
      'Districts / stations at TRIGGER_2 or TRIGGER_3 · drought advisory, not official',
  }
}
