import { useEffect, useMemo, useState } from 'react'
import { GeoJSON, MapContainer, TileLayer } from 'react-leaflet'

import {
  getDistrictBoundaries,
  getDistrictDroughtTriggers,
} from './apiClient'
import { TriggerDetails, TriggerLegend, TriggerBadge } from './TriggerUI'
import { triggerReasonText } from './triggers'
import 'leaflet/dist/leaflet.css'
import './DistrictDroughtPage.css'

const INSUFFICIENT_TRIGGER = {
  trigger_level: 'INSUFFICIENT_DATA',
  missing_inputs: ['district_trigger_unavailable'],
  reason_values: [],
  label: 'drought trigger, indicator only, not an official drought declaration',
}

function DistrictDroughtPage() {
  const [boundaries, setBoundaries] = useState(null)
  const [assessments, setAssessments] = useState([])
  const [selectedShapeId, setSelectedShapeId] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([
      getDistrictBoundaries({ signal: controller.signal }),
      getDistrictDroughtTriggers({ signal: controller.signal }),
    ])
      .then(([geoJson, triggerResponse]) => {
        setBoundaries(geoJson)
        setAssessments(
          Array.isArray(triggerResponse?.districts)
            ? triggerResponse.districts
            : [],
        )
      })
      .catch((requestError) => {
        if (requestError.name !== 'AbortError') {
          setError(requestError.message)
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false)
        }
      })
    return () => controller.abort()
  }, [])

  const assessmentByShape = useMemo(
    () => new Map(assessments.map((item) => [item.shape_id, item])),
    [assessments],
  )
  const selectedAssessment = assessmentByShape.get(selectedShapeId)
  const features = boundaries?.features ?? []

  function styleDistrict(feature) {
    const assessment = assessmentByShape.get(feature.properties.shape_id)
    const color = assessment?.color ?? '#94a3b8'
    return {
      color: '#475569',
      weight: 1,
      fillColor: color,
      fillOpacity: 0.68,
    }
  }

  function attachDistrictEvents(feature, layer) {
    const shapeId = feature.properties.shape_id
    layer.bindTooltip(feature.properties.display_label, { sticky: true })
    layer.on('click', () => setSelectedShapeId(shapeId))
  }

  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>District drought indicators</h2>
          <p>
            District rainfall uses grid-cell centres inside the 2021 district
            boundaries. Missing cells remain missing.
          </p>
        </div>
        <span className="page-data-label">Indicator only · not an official declaration</span>
      </div>

      <TriggerLegend />

      {error && <p className="api-error" role="alert">{error}</p>}
      {loading ? (
        <p>Loading district boundaries and drought indicators...</p>
      ) : boundaries && (
        <>
          <article className="panel district-drought-panel">
            <div className="panel-heading">
              <div>
                <h3>Maharashtra district map</h3>
                <p>Select a district to inspect its trigger reasons and baseline years.</p>
              </div>
            </div>
            <MapContainer
              center={[19.5, 76.5]}
              zoom={6}
              scrollWheelZoom
              className="district-drought-map"
            >
              <TileLayer
                attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
                url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
              />
              <GeoJSON
                data={boundaries}
                style={styleDistrict}
                onEachFeature={attachDistrictEvents}
              />
            </MapContainer>
            <p className="data-source-note">
              The current 2024 rainfall series is shorter than the 30-year SPI
              and 10-year seasonal-deficit baselines, so it may report
              insufficient data.
            </p>
          </article>

          <article className="panel district-drought-panel">
            <div className="panel-heading">
              <div>
                <h3>Selected district</h3>
                <p>{selectedAssessment?.display_label ?? 'Choose a district on the map or list.'}</p>
              </div>
            </div>
            <TriggerDetails
              trigger={selectedAssessment ?? INSUFFICIENT_TRIGGER}
              title={selectedAssessment?.display_label ?? 'No district selected'}
            />
          </article>

          <article className="panel district-drought-panel">
            <div className="panel-heading">
              <div>
                <h3>All districts</h3>
                <p>Source names are shown beside verified display aliases.</p>
              </div>
            </div>
            <div className="district-drought-list">
              {features.map((feature) => {
                const shapeId = feature.properties.shape_id
                const assessment = assessmentByShape.get(shapeId)
                const trigger = assessment ?? INSUFFICIENT_TRIGGER
                return (
                  <button
                    type="button"
                    className="district-drought-row"
                    key={shapeId}
                    onClick={() => setSelectedShapeId(shapeId)}
                  >
                    <span>{feature.properties.display_label}</span>
                    <TriggerBadge level={trigger.trigger_level} />
                    <span className="district-drought-reason">
                      {triggerReasonText(trigger)}
                    </span>
                  </button>
                )
              })}
            </div>
          </article>
        </>
      )}
    </div>
  )
}

export default DistrictDroughtPage
