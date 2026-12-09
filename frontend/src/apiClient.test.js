import assert from 'node:assert/strict'
import { afterEach, beforeEach, test } from 'node:test'

import {
  clearAuthSession,
  getAuthSession,
  getAnalyticsSummary,
  login,
} from './apiClient.js'

class MemoryStorage {
  values = new Map()

  getItem(key) {
    return this.values.get(key) ?? null
  }

  setItem(key, value) {
    this.values.set(key, String(value))
  }

  removeItem(key) {
    this.values.delete(key)
  }
}

function makeToken(claims) {
  const payload = btoa(JSON.stringify(claims))
    .replace(/=/g, '')
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
  return `header.${payload}.signature`
}

const originalFetch = globalThis.fetch
const originalStorage = globalThis.localStorage
const originalWindow = globalThis.window

beforeEach(() => {
  globalThis.localStorage = new MemoryStorage()
})

afterEach(() => {
  clearAuthSession()
  globalThis.fetch = originalFetch
  globalThis.localStorage = originalStorage
  if (originalWindow === undefined) {
    delete globalThis.window
  } else {
    globalThis.window = originalWindow
  }
})

test('staff login stores both tokens and reads the role from the access token', async () => {
  const accessToken = makeToken({
    sub: 'admin@example.test',
    role: 'COMMAND_ADMIN',
    exp: Math.floor(Date.now() / 1000) + 900,
  })
  const refreshToken = 'refresh-token-value'
  globalThis.fetch = async (url, options) => {
    assert.equal(url, 'http://127.0.0.1:8080/api/auth/login')
    assert.equal(options.method, 'POST')
    assert.deepEqual(JSON.parse(options.body), {
      email: 'admin@example.test',
      password: 'a-valid-password',
    })
    return new Response(JSON.stringify({ accessToken, refreshToken }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    })
  }

  const session = await login({
    email: 'admin@example.test',
    password: 'a-valid-password',
  })

  assert.equal(session.user.email, 'admin@example.test')
  assert.equal(session.user.role, 'COMMAND_ADMIN')
  assert.equal(globalThis.localStorage.getItem('accessToken'), accessToken)
  assert.equal(globalThis.localStorage.getItem('refreshToken'), refreshToken)
})

test('a citizen token is not treated as a login session', () => {
  const citizenToken = makeToken({
    sub: 'citizen@example.test',
    role: 'CITIZEN',
    exp: Math.floor(Date.now() / 1000) + 900,
  })
  globalThis.localStorage.setItem('accessToken', citizenToken)

  assert.equal(getAuthSession(), null)
})

test('public check-in lookup is sent without an authorization token', async () => {
  const { lookupPublicCheckIn } = await import('./apiClient.js')
  globalThis.fetch = async (url, options) => {
    assert.equal(url, 'http://127.0.0.1:8080/api/public/check-ins/lookup')
    assert.equal(options.method, 'POST')
    assert.equal(options.headers.has('Authorization'), false)
    assert.deepEqual(JSON.parse(options.body), {
      reference_id: 'reference-123',
      phone_number: '+15551234567',
    })
    return new Response(JSON.stringify({
      found: true,
      shelter_name: 'Community Shelter',
      checked_in_at: '2026-07-01T12:00:00Z',
    }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    })
  }

  const result = await lookupPublicCheckIn({
    referenceId: 'reference-123',
    phoneNumber: '+15551234567',
  })

  assert.equal(result.found, true)
  assert.equal(result.shelter_name, 'Community Shelter')
})

test('exact-name check-in lookup is sent without an authorization token', async () => {
  const { lookupPublicCheckIn } = await import('./apiClient.js')
  globalThis.fetch = async (_url, options) => {
    assert.equal(options.headers.has('Authorization'), false)
    assert.deepEqual(JSON.parse(options.body), {
      name: 'Asha Patil',
      phone_number: '+15551234567',
    })
    return new Response(JSON.stringify({ found: false }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    })
  }

  const result = await lookupPublicCheckIn({
    name: ' Asha Patil ',
    phoneNumber: '+15551234567',
  })

  assert.equal(result.found, false)
})

test('a 401 refreshes the stored JWT and retries the original endpoint once', async () => {
  const oldAccessToken = makeToken({
    sub: 'admin@example.test',
    role: 'COMMAND_ADMIN',
    exp: Math.floor(Date.now() / 1000) - 1,
  })
  const newAccessToken = makeToken({
    sub: 'admin@example.test',
    role: 'COMMAND_ADMIN',
    exp: Math.floor(Date.now() / 1000) + 900,
  })
  globalThis.localStorage.setItem('accessToken', oldAccessToken)
  globalThis.localStorage.setItem('refreshToken', 'old-refresh-token')
  const calls = []

  globalThis.fetch = async (url, options) => {
    calls.push({ url, options })
    if (url.endsWith('/api/auth/refresh')) {
      return new Response(JSON.stringify({
        accessToken: newAccessToken,
        refreshToken: 'rotated-refresh-token',
      }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      })
    }
    if (calls.length === 1) {
      return new Response(JSON.stringify({ message: 'Expired token' }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' },
      })
    }
    return new Response(JSON.stringify({ total_stations: 93 }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    })
  }

  const result = await getAnalyticsSummary()

  assert.equal(result.total_stations, 93)
  assert.equal(calls.length, 3)
  assert.equal(calls[0].options.headers.get('Authorization'), `Bearer ${oldAccessToken}`)
  assert.equal(calls[1].options.headers.has('Authorization'), false)
  assert.equal(
    JSON.parse(calls[1].options.body).refreshToken,
    'old-refresh-token',
  )
  assert.equal(calls[2].options.headers.get('Authorization'), `Bearer ${newAccessToken}`)
  assert.equal(
    globalThis.localStorage.getItem('refreshToken'),
    'rotated-refresh-token',
  )
  assert.equal(getAuthSession().user.role, 'COMMAND_ADMIN')
})

test('a failed refresh clears stored tokens and signals that the session expired', async () => {
  const accessToken = makeToken({
    sub: 'admin@example.test',
    role: 'COMMAND_ADMIN',
    exp: Math.floor(Date.now() / 1000) - 1,
  })
  globalThis.localStorage.setItem('accessToken', accessToken)
  globalThis.localStorage.setItem('refreshToken', 'invalid-refresh-token')
  const eventTarget = new EventTarget()
  let sessionExpired = false
  eventTarget.addEventListener('auth:expired', () => {
    sessionExpired = true
  })
  globalThis.window = eventTarget
  globalThis.fetch = async () => new Response(
    JSON.stringify({ message: 'Invalid token' }),
    {
      status: 401,
      headers: { 'Content-Type': 'application/json' },
    },
  )

  await assert.rejects(
    getAnalyticsSummary(),
    { message: 'Your session expired. Please sign in again.' },
  )

  assert.equal(globalThis.localStorage.getItem('accessToken'), null)
  assert.equal(globalThis.localStorage.getItem('refreshToken'), null)
  assert.equal(sessionExpired, true)
})
