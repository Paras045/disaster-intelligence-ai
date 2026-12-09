const API_BASE_URL = (
  import.meta.env?.VITE_API_BASE_URL || 'http://127.0.0.1:8080'
).replace(/\/+$/, '')

const ACCESS_TOKEN_KEY = 'accessToken'
const REFRESH_TOKEN_KEY = 'refreshToken'
const STAFF_ROLES = ['COMMAND_ADMIN', 'RESCUE_TEAM', 'SHELTER_MANAGER']

let refreshInFlight = null

export class ApiError extends Error {
  constructor(message, status, body) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.body = body
  }
}

function storage() {
  return globalThis.localStorage
}

function decodeToken(token) {
  try {
    const payload = token.split('.')[1]
    const base64 = payload.replace(/-/g, '+').replace(/_/g, '/')
    return JSON.parse(atob(base64))
  } catch {
    return null
  }
}

function saveTokens(tokens) {
  if (!tokens?.accessToken || !tokens?.refreshToken) {
    throw new Error('The authentication response did not contain both tokens.')
  }

  storage().setItem(ACCESS_TOKEN_KEY, tokens.accessToken)
  storage().setItem(REFRESH_TOKEN_KEY, tokens.refreshToken)
  return tokens
}

export function getStoredTokens() {
  return {
    accessToken: storage().getItem(ACCESS_TOKEN_KEY),
    refreshToken: storage().getItem(REFRESH_TOKEN_KEY),
  }
}

export function getAuthSession() {
  const { accessToken, refreshToken } = getStoredTokens()
  const claims = accessToken ? decodeToken(accessToken) : null
  if (!claims?.sub || !STAFF_ROLES.includes(claims.role)) {
    return null
  }

  return {
    accessToken,
    refreshToken,
    expiresAt: Number.isFinite(claims.exp) ? claims.exp * 1000 : null,
    user: {
      email: claims.sub,
      role: claims.role,
    },
  }
}

export function clearAuthSession() {
  storage().removeItem(ACCESS_TOKEN_KEY)
  storage().removeItem(REFRESH_TOKEN_KEY)
}

function notifySessionExpired() {
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new Event('auth:expired'))
  }
}

async function readResponse(response) {
  if (response.status === 204) {
    return null
  }

  const text = await response.text()
  let body = null
  if (text) {
    try {
      body = JSON.parse(text)
    } catch {
      body = text
    }
  }

  if (!response.ok) {
    const message =
      body && typeof body === 'object'
        ? body.message || body.detail || body.error
        : body
    throw new ApiError(
      message || `Request failed with status ${response.status}.`,
      response.status,
      body,
    )
  }

  return body
}

function requestOptions(method, body, signal, accessToken) {
  const headers = new Headers()
  const options = { method, headers, signal }

  if (body !== undefined) {
    headers.set('Content-Type', 'application/json')
    options.body = JSON.stringify(body)
  }
  if (accessToken) {
    headers.set('Authorization', `Bearer ${accessToken}`)
  }
  return options
}

async function requestWithoutRefresh(path, method, body, signal, accessToken) {
  const response = await fetch(
    `${API_BASE_URL}${path}`,
    requestOptions(method, body, signal, accessToken),
  )
  return readResponse(response)
}

async function performRefresh() {
  const { refreshToken } = getStoredTokens()
  if (!refreshToken) {
    return null
  }

  const response = await fetch(
    `${API_BASE_URL}/api/auth/refresh`,
    requestOptions('POST', { refreshToken }, undefined, null),
  )
  if (!response.ok) {
    clearAuthSession()
    notifySessionExpired()
    return null
  }

  return saveTokens(await readResponse(response))
}

export function refreshAuthSession() {
  if (!refreshInFlight) {
    refreshInFlight = performRefresh().finally(() => {
      refreshInFlight = null
    })
  }
  return refreshInFlight
}

async function request(path, { method = 'GET', body, signal } = {}) {
  const accessToken = getStoredTokens().accessToken
  const response = await fetch(
    `${API_BASE_URL}${path}`,
    requestOptions(method, body, signal, accessToken),
  )

  if (response.status !== 401 || !accessToken) {
    return readResponse(response)
  }

  const refreshed = await refreshAuthSession()
  if (!refreshed) {
    throw new ApiError('Your session expired. Please sign in again.', 401)
  }

  const retryResponse = await fetch(
    `${API_BASE_URL}${path}`,
    requestOptions(method, body, signal, refreshed.accessToken),
  )
  if (retryResponse.status === 401) {
    clearAuthSession()
    notifySessionExpired()
  }
  return readResponse(retryResponse)
}

async function authenticate(path, credentials) {
  const tokens = await requestWithoutRefresh(
    path,
    'POST',
    credentials,
    undefined,
    null,
  )
  saveTokens(tokens)
  const session = getAuthSession()
  if (!session) {
    clearAuthSession()
    throw new Error('The access token did not contain a user role.')
  }
  return session
}

export function login(credentials) {
  return authenticate('/api/auth/login', credentials)
}

export function getAnalyticsSummary(options = {}) {
  return request('/api/analytics/summary', options)
}

export function getRecentDischarge(limit = 5, options = {}) {
  const query = new URLSearchParams({ limit: String(limit) })
  return request(`/api/analytics/discharge/recent?${query}`, options)
}

export function getRainfallSummary(options = {}) {
  return request('/api/analytics/rainfall/summary', options)
}

export function getMonthlyRainfall(options = {}) {
  return request('/api/analytics/rainfall/monthly', options)
}

export function getDailyRainfall(options = {}) {
  return request('/api/analytics/rainfall/daily', options)
}

export function getStations(options = {}) {
  return request('/api/analytics/stations', options)
}

export function getStationHistory(stationId, options = {}) {
  return request(
    `/api/analytics/stations/${encodeURIComponent(stationId)}`,
    options,
  )
}

export function getLiveStation(stationId, options = {}) {
  return request(
    `/api/analytics/live/stations/${encodeURIComponent(stationId)}`,
    options,
  )
}

export function getStationForecast(stationId, options = {}) {
  return request(
    `/api/analytics/predict/stations/${encodeURIComponent(stationId)}`,
    { ...options, method: 'POST' },
  )
}

export function getFloodStationTrigger(stationId, options = {}) {
  return request(
    `/api/analytics/triggers/flood/stations/${encodeURIComponent(stationId)}`,
    options,
  )
}

export function getDroughtStationTrigger(stationId, options = {}) {
  return request(
    `/api/analytics/triggers/drought/stations/${encodeURIComponent(stationId)}`,
    options,
  )
}

export function getDistrictDroughtTriggers(options = {}) {
  return request('/api/analytics/triggers/drought/districts', options)
}

export function getDistrictBoundaries(options = {}) {
  return request('/api/analytics/districts', options)
}

export function getActiveAlerts(options = {}) {
  return request('/api/alerts', options)
}

export function lookupPublicCheckIn(
  { referenceId, name, phoneNumber },
  options = {},
) {
  const reference = referenceId?.trim()
  const exactName = name?.trim()
  return request('/api/public/check-ins/lookup', {
    ...options,
    method: 'POST',
    body: {
      ...(reference ? { reference_id: reference } : {}),
      ...(exactName ? { name: exactName } : {}),
      phone_number: phoneNumber,
    },
  })
}

export function getNearbyShelters(
  { latitude, longitude, radiusMeters = 100000 },
  options = {},
) {
  const query = new URLSearchParams({
    latitude: String(latitude),
    longitude: String(longitude),
    radiusMeters: String(radiusMeters),
  })
  return request(`/api/shelters/nearby?${query}`, options)
}

export function getShelters(options = {}) {
  return request('/api/shelters', options)
}

export function createShelter(shelter, options = {}) {
  return request('/api/shelters', { ...options, method: 'POST', body: shelter })
}

export function updateShelter(id, shelter, options = {}) {
  return request(`/api/shelters/${encodeURIComponent(id)}`, {
    ...options,
    method: 'PUT',
    body: shelter,
  })
}

export function deleteShelter(id, options = {}) {
  return request(`/api/shelters/${encodeURIComponent(id)}`, {
    ...options,
    method: 'DELETE',
  })
}

export function reserveShelterBeds(id, count, options = {}) {
  return request(
    `/api/shelters/${encodeURIComponent(id)}/reserve-beds`,
    { ...options, method: 'POST', body: { count } },
  )
}

export function submitSos(report, options = {}) {
  return request('/api/sos', { ...options, method: 'POST', body: report })
}

export function getIncident(id, options = {}) {
  return request(`/api/sos/incidents/${encodeURIComponent(id)}`, options)
}

export function updateIncidentStatus(id, update, options = {}) {
  return request(`/api/sos/incidents/${encodeURIComponent(id)}/status`, {
    ...options,
    method: 'PATCH',
    body: update,
  })
}
