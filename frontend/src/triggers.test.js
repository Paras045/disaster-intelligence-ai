import assert from 'node:assert/strict'
import test from 'node:test'

import {
  TRIGGER_LEVELS,
  triggerPresentation,
  triggerReasonText,
} from './triggers.js'

test('shared trigger levels use the documented labels and colours', () => {
  assert.deepEqual(
    TRIGGER_LEVELS.map(({ level, label, color }) => [level, label, color]),
    [
      ['NONE', 'None', '#64748b'],
      ['TRIGGER_1', 'Trigger 1 · Watch', '#eab308'],
      ['TRIGGER_2', 'Trigger 2 · Warning', '#f97316'],
      ['TRIGGER_3', 'Trigger 3 · Severe', '#dc2626'],
      ['INSUFFICIENT_DATA', 'Insufficient data', '#94a3b8'],
    ],
  )
  assert.equal(triggerPresentation('unknown').level, 'INSUFFICIENT_DATA')
})

test('drought reasons are readable and preserve their values', () => {
  assert.equal(
    triggerReasonText({
      trigger_level: 'TRIGGER_2',
      reason_values: [
        { name: 'spi', value: -1.7 },
        { name: 'seasonal_rainfall_deficit_pct', value: 44 },
        { name: 'dry_spell_days', value: 16 },
      ],
    }),
    'SPI -1.7, Deficit 44%, Dry spell 16 days',
  )
})

test('insufficient data explains missing inputs', () => {
  assert.equal(
    triggerReasonText({
      trigger_level: 'INSUFFICIENT_DATA',
      missing_inputs: ['spi_baseline_years', 'fresh_observations'],
    }),
    'Missing: spi baseline years, fresh observations',
  )
})
