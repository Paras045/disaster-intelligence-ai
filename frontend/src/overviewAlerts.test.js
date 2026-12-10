import assert from 'node:assert/strict'
import { test } from 'node:test'

import {
  countDroughtTriggerTargets,
  loadOverviewAlertCount,
} from './overviewAlerts.js'

function district(triggerLevel, stations = []) {
  return { trigger_level: triggerLevel, stations }
}

function station(stationId, triggerLevel) {
  return { station_id: stationId, trigger_level: triggerLevel }
}

test('counts elevated districts and unique elevated stations only', () => {
  const counts = countDroughtTriggerTargets({
    hazard: 'DROUGHT',
    districts: [
      district('TRIGGER_2', [
        station('Station A', 'TRIGGER_3'),
        station('Station B', 'TRIGGER_1'),
      ]),
      district('TRIGGER_3', [
        station('Station A', 'NONE'),
        station('Station C', 'TRIGGER_2'),
      ]),
      district('NONE', [station('Station D', 'TRIGGER_3')]),
      district('INSUFFICIENT_DATA', [station('Station E', 'INSUFFICIENT_DATA')]),
    ],
  })

  assert.deepEqual(counts, { districtCount: 2, stationCount: 3 })
})

test('uses the staff alert list for logged-in staff', async () => {
  let publicEndpointCalled = false
  const result = await loadOverviewAlertCount({
    isStaff: true,
    getActiveAlerts: async () => [{ id: 1 }, { id: 2 }],
    getDistrictDroughtTriggers: async () => {
      publicEndpointCalled = true
      return { hazard: 'DROUGHT', districts: [] }
    },
  })

  assert.equal(result.value, 2)
  assert.equal(publicEndpointCalled, false)
})

test('uses public drought trigger data for visitors', async () => {
  let staffEndpointCalled = false
  const result = await loadOverviewAlertCount({
    isStaff: false,
    getActiveAlerts: async () => {
      staffEndpointCalled = true
      return []
    },
    getDistrictDroughtTriggers: async () => ({
      hazard: 'DROUGHT',
      districts: [district('TRIGGER_2', [station('Station A', 'TRIGGER_3')])],
    }),
  })

  assert.equal(result.value, '1 / 1')
  assert.match(result.detail, /advisory, not official/)
  assert.equal(staffEndpointCalled, false)
})

test('rejects malformed or unavailable trigger data instead of reporting zero', async () => {
  assert.throws(
    () => countDroughtTriggerTargets({ hazard: 'DROUGHT' }),
    /response is invalid/,
  )

  await assert.rejects(
    loadOverviewAlertCount({
      isStaff: false,
      getDistrictDroughtTriggers: async () => {
        throw new Error('Backend unavailable')
      },
    }),
    /Backend unavailable/,
  )
})
