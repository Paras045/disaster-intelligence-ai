import { useCallback, useEffect, useRef, useState } from 'react'
import {
  CircleMarker,
  MapContainer,
  Popup,
  TileLayer,
  useMap,
  useMapEvents,
} from 'react-leaflet'
import MarkerClusterGroup from 'react-leaflet-cluster'

import {
  getDroughtStationTrigger,
  getFloodStationTrigger,
  getLiveStation,
  getNearbyShelters,
  getShelters,
  getStationForecast,
  getStations,
} from './apiClient'
import NotAvailableYet from './NotAvailableYet'
import { TriggerDetails, TriggerLegend } from './TriggerUI'
import { formatTriggerReason, triggerMapColor } from './triggers'
import 'leaflet/dist/leaflet.css'
import './RiskMap.css'

const MAP_CENTER = [19.5, 76.5]
const NEARBY_RADIUS_METERS = 100_000
const COORDINATE_ROLES = ['SHELTER_MANAGER', 'COMMAND_ADMIN']

function formatAge(seconds) {
  if (!Number.isFinite(seconds)) {
    return 'Unavailable'
  }
  if (seconds < 3600) {
    return `${Math.floor(seconds / 60)} min`
  }
  return `${Math.floor(seconds / 3600)} h`
}

function formatValue(value, unit) {
  return Number.isFinite(value)
    ? `${Number(value).toLocaleString('en-IN')} ${unit}`
    : 'Unavailable'
}

function stationId(station) {
  return station.station ?? station.station_id
}

function RiskStationMarker({ station }) {
  const [details, setDetails] = useState(null)
  const [loading, setLoading] = useState(false)
  const [errors, setErrors] = useState([])
  const requested = useRef(false)

  async function loadDetails() {
    if (requested.current) {
      return
    }
    requested.current = true
    setLoading(true)
    const id = stationId(station)
    const [liveResult, forecastResult, floodResult, droughtResult] = await Promise.allSettled([
      getLiveStation(id),
      getStationForecast(id),
      getFloodStationTrigger(id),
      getDroughtStationTrigger(id),
    ])
    const nextErrors = []
    const nextDetails = {}

    if (liveResult.status === 'fulfilled') {
      nextDetails.live = liveResult.value
    } else {
      nextErrors.push(`Latest observation: ${liveResult.reason.message}`)
    }
    if (forecastResult.status === 'fulfilled') {
      nextDetails.forecast = forecastResult.value
    } else {
      nextErrors.push(`7-day forecast: ${forecastResult.reason.message}`)
    }
    if (floodResult.status === 'fulfilled') {
      nextDetails.floodTrigger = floodResult.value
    } else {
      nextErrors.push(`Flood trigger: ${floodResult.reason.message}`)
    }
    if (droughtResult.status === 'fulfilled') {
      nextDetails.droughtTrigger = droughtResult.value
    } else {
      nextErrors.push(`Drought trigger: ${droughtResult.reason.message}`)
    }

    setDetails(nextDetails)
    setErrors(nextErrors)
    setLoading(false)
  }

  const live = details?.live
  const forecast = details?.forecast
  const predictions = Array.isArray(forecast?.forecasts)
    ? forecast.forecasts
    : []

  return (
    <CircleMarker
      center={[station.latitude, station.longitude]}
      radius={7}
      pathOptions={{
        color: '#ffffff',
        weight: 2,
        fillColor: details?.floodTrigger
          ? triggerMapColor(details.floodTrigger.trigger_level)
          : '#1684c7',
        fillOpacity: 0.9,
      }}
      eventHandlers={{ click: loadDetails }}
    >
      <Popup>
        <div className="risk-map-popup">
          <strong>{stationId(station) || 'Unnamed station'}</strong>
          <p>District: {station.district || 'Unavailable'}</p>
          <p>River: {station.river || 'Unavailable'}</p>
          {loading && <p>Loading latest data and forecast...</p>}
          {errors.map((error) => (
            <p className="risk-map-error" key={error}>{error}</p>
          ))}
          {live && (
            <section>
              <strong>Latest data</strong>
              <p>
                Model/reanalysis rainfall:{' '}
                {formatValue(
                  live.model_reanalysis_rainfall?.rainfall_mm,
                  'mm',
                )}
                {' · age '}
                {formatAge(
                  live.data_age_seconds?.model_reanalysis_rainfall,
                )}
              </p>
              <p>
                Simulated GloFAS discharge:{' '}
                {formatValue(live.simulated_discharge?.discharge, 'm³/s')}
                {' · age '}
                {formatAge(live.data_age_seconds?.simulated_discharge)}
              </p>
            </section>
          )}
          {forecast && (
            <section>
              <strong>7-day flood trigger forecast</strong>
              {forecast.status === 'insufficient_current_data' ? (
                <p>Insufficient current data; no discharge forecast is shown.</p>
              ) : predictions.length > 0 ? (
                predictions.map((item) => (
                  <p key={item.forecast_date}>
                    {item.forecast_date}: {formatValue(item.discharge_m3s, 'm³/s')}
                    {' · '}
                    {item.trigger_level ?? 'Unavailable'}
                    {' · data age '}
                    {formatAge(forecast.current_data?.data_age_seconds)}
                    {item.reason_values?.length > 0 && (
                      <span> · {item.reason_values.map(formatTriggerReason).join(', ')}</span>
                    )}
                  </p>
                ))
              ) : (
                <p>No forecast values are available.</p>
              )}
              <small>
                Model-based advisory, not a flood warning.{' '}
                {forecast.model?.version
                  ? `Model ${forecast.model.version}.`
                  : ''}
              </small>
            </section>
          )}
          {details?.floodTrigger && (
            <TriggerDetails trigger={details.floodTrigger} title="Flood trigger" />
          )}
          {details?.droughtTrigger && (
            <TriggerDetails trigger={details.droughtTrigger} title="District drought trigger" />
          )}
          {!details && !loading && (
            <p>Select the station marker to load current data.</p>
          )}
        </div>
      </Popup>
    </CircleMarker>
  )
}

function ShelterMarker({ shelter }) {
  const availability = shelter.capacity > 0
    ? shelter.availableBeds / shelter.capacity
    : 0
  const fillColor = availability >= 0.5
    ? '#16956b'
    : availability > 0
      ? '#df9b24'
      : '#8b98a8'

  return (
    <CircleMarker
      center={[shelter.latitude, shelter.longitude]}
      radius={9}
      pathOptions={{
        color: '#ffffff',
        weight: 2,
        fillColor,
        fillOpacity: 0.95,
      }}
    >
      <Popup>
        <div className="risk-map-popup">
          <strong>{shelter.name}</strong>
          <p>{shelter.address}</p>
          <label>
            Open beds: {shelter.availableBeds} / {shelter.capacity}
            <progress
              max={Math.max(shelter.capacity, 1)}
              value={shelter.availableBeds}
            />
          </label>
        </div>
      </Popup>
    </CircleMarker>
  )
}

function NearbyShelterResults({
  onResults,
  onError,
  onLoading,
}) {
  const map = useMap()
  const latestRequest = useRef(0)

  const loadNearbyShelters = useCallback(async () => {
    const requestId = latestRequest.current + 1
    latestRequest.current = requestId
    const center = map.getCenter()
    onLoading(true)
    onError('')

    try {
      const shelters = await getNearbyShelters({
        latitude: center.lat,
        longitude: center.lng,
        radiusMeters: NEARBY_RADIUS_METERS,
      })
      if (latestRequest.current === requestId) {
        onResults(shelters)
      }
    } catch (error) {
      if (latestRequest.current === requestId) {
        onError(error.message)
      }
    } finally {
      if (latestRequest.current === requestId) {
        onLoading(false)
      }
    }
  }, [map, onError, onLoading, onResults])

  useMapEvents({
    moveend: loadNearbyShelters,
  })

  useEffect(() => {
    loadNearbyShelters()
  }, [loadNearbyShelters])

  return null
}

function RiskMap({ role }) {
  const [stations, setStations] = useState([])
  const [stationError, setStationError] = useState('')
  const [shelters, setShelters] = useState([])
  const [nearbyShelters, setNearbyShelters] = useState([])
  const [shelterError, setShelterError] = useState('')
  const [shelterLoading, setShelterLoading] = useState(false)
  const canMapAllShelters = COORDINATE_ROLES.includes(role)

  useEffect(() => {
    const controller = new AbortController()
    getStations({ signal: controller.signal })
      .then(setStations)
      .catch((error) => {
        if (error.name !== 'AbortError') {
          setStationError(error.message)
        }
      })
    return () => controller.abort()
  }, [])

  useEffect(() => {
    if (!canMapAllShelters) {
      return undefined
    }

    const controller = new AbortController()
    getShelters({ signal: controller.signal })
      .then(setShelters)
      .catch((error) => {
        if (error.name !== 'AbortError') {
          setShelterError(error.message)
        }
      })
    return () => controller.abort()
  }, [canMapAllShelters])

  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>Risk Map</h2>
          <p>River station data, open shelter capacity, and current API availability.</p>
        </div>
        <span className="page-data-label">Live API data when available</span>
      </div>

      <NotAvailableYet
        feature="SOS incident pins"
        explanation="The core service does not provide an incident-list endpoint yet, so no incident markers are requested or displayed."
      />

      {stationError && <p className="api-error">{stationError}</p>}
      {shelterError && <p className="api-error">{shelterError}</p>}
      {!canMapAllShelters && (
        <NotAvailableYet
          feature="Public shelter map pins"
          explanation="The public nearby-shelter response omits coordinates. Open-bed results are shown below as a list; markers are shown only to manager/admin roles whose existing endpoint returns locations."
        />
      )}

      <article className="panel risk-map-panel">
        <MapContainer
          center={MAP_CENTER}
          zoom={6}
          scrollWheelZoom
          className="risk-map"
        >
          <TileLayer
            attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
            url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
          />
          {!canMapAllShelters && (
            <NearbyShelterResults
              onResults={setNearbyShelters}
              onError={setShelterError}
              onLoading={setShelterLoading}
            />
          )}
          <MarkerClusterGroup chunkedLoading>
            {stations
              .filter(
                (station) =>
                  Number.isFinite(station.latitude) &&
                  Number.isFinite(station.longitude),
              )
              .map((station, index) => (
                <RiskStationMarker
                  key={`${stationId(station)}-${index}`}
                  station={station}
                />
              ))}
            {canMapAllShelters &&
              shelters.map((shelter) => (
                <ShelterMarker key={shelter.id} shelter={shelter} />
              ))}
          </MarkerClusterGroup>
        </MapContainer>
        <div className="risk-map-legend" aria-label="Map legend">
          <span><i className="legend-station" /> River station</span>
          {canMapAllShelters && (
            <span><i className="legend-shelter" /> Shelter capacity</span>
          )}
        </div>
      </article>

      <TriggerLegend />

      {!canMapAllShelters && (
        <article className="panel">
          <div className="panel-heading">
            <div>
              <h3>Nearby shelters with open beds</h3>
              <p>Within 100 km of the map center · results update when the map moves</p>
            </div>
          </div>
          {shelterLoading ? (
            <p>Loading nearby shelters...</p>
          ) : shelterError ? (
            <p className="api-error">{shelterError}</p>
          ) : nearbyShelters.length > 0 ? (
            <div className="nearby-shelter-list">
              {nearbyShelters.map((shelter) => (
                <div className="nearby-shelter" key={shelter.id}>
                  <div>
                    <strong>{shelter.name}</strong>
                    <span>{(shelter.distanceMeters / 1000).toFixed(1)} km away</span>
                  </div>
                  <label>
                    {shelter.availableBeds} / {shelter.capacity} beds open
                    <progress
                      max={Math.max(shelter.capacity, 1)}
                      value={shelter.availableBeds}
                    />
                  </label>
                </div>
              ))}
            </div>
          ) : (
            <p>No nearby shelters with open beds were returned by the service.</p>
          )}
        </article>
      )}

      <p className="data-source-note">
        Station popups show model/reanalysis or simulated values exactly as
        identified by the API, their data age, shared trigger levels, and
        reason values. Flood triggers are model-based advisories, not flood
        warnings; drought triggers are not official declarations.
      </p>
    </div>
  )
}

export default RiskMap
