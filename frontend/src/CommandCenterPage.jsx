import { useState } from 'react'

import { getIncident, updateIncidentStatus } from './apiClient'
import NotAvailableYet from './NotAvailableYet'
import { useAuth } from './auth/useAuth'
import './Operations.css'

const ADMIN_TRANSITIONS = {
  SOS_RECEIVED: ['TRIAGED', 'FALSE_ALARM'],
  TRIAGED: ['TEAM_DISPATCHED', 'FALSE_ALARM'],
  TEAM_DISPATCHED: ['RESCUED', 'FALSE_ALARM'],
}

function availableTransitions(status, role) {
  if (role === 'COMMAND_ADMIN') {
    return ADMIN_TRANSITIONS[status] ?? []
  }
  if (role === 'RESCUE_TEAM' && status === 'TEAM_DISPATCHED') {
    return ['RESCUED', 'FALSE_ALARM']
  }
  return []
}

function CommandCenterPage() {
  const { session } = useAuth()
  const [incidentId, setIncidentId] = useState('')
  const [incident, setIncident] = useState(null)
  const [assignedTeamId, setAssignedTeamId] = useState('')
  const [note, setNote] = useState('')
  const [loading, setLoading] = useState(false)
  const [updating, setUpdating] = useState(false)
  const [error, setError] = useState('')

  async function findIncident(event) {
    event.preventDefault()
    setLoading(true)
    setError('')
    setIncident(null)
    try {
      setIncident(await getIncident(incidentId.trim()))
    } catch (requestError) {
      setError(requestError.message)
    } finally {
      setLoading(false)
    }
  }

  async function changeStatus(status) {
    if (status === 'FALSE_ALARM' && !note.trim()) {
      setError('A reason is required before marking an incident as a false alarm.')
      return
    }
    if (status === 'TEAM_DISPATCHED' && !assignedTeamId.trim()) {
      setError('Enter the UUID of the assigned rescue-team user.')
      return
    }

    setUpdating(true)
    setError('')
    try {
      const updated = await updateIncidentStatus(incident.id, {
        status,
        assigned_team_id:
          status === 'TEAM_DISPATCHED' ? assignedTeamId.trim() : null,
        note: note.trim() || null,
      })
      setIncident(updated)
      setNote('')
      setAssignedTeamId('')
    } catch (requestError) {
      setError(requestError.message)
    } finally {
      setUpdating(false)
    }
  }

  const transitions = incident
    ? availableTransitions(incident.status, session.user.role)
    : []

  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>Command center</h2>
          <p>Inspect a known incident and submit permitted status transitions.</p>
        </div>
        <span className="page-data-label">{session.user.role.replaceAll('_', ' ')}</span>
      </div>

      <NotAvailableYet
        feature="Incident queue"
        explanation="The core service does not provide an incident-list endpoint yet. This page does not request or invent queue data; individual incidents can still be looked up by ID."
      />

      <article className="panel operations-panel">
        <div className="panel-heading">
          <div>
            <h3>Find an individual incident</h3>
            <p>Uses the existing authenticated incident-detail endpoint.</p>
          </div>
        </div>
        <form className="lookup-form" onSubmit={findIncident}>
          <label htmlFor="incident-id">Incident ID</label>
          <input
            id="incident-id"
            value={incidentId}
            onChange={(event) => setIncidentId(event.target.value)}
            placeholder="Paste an incident UUID"
            required
          />
          <button type="submit" className="primary-button" disabled={loading}>
            {loading ? 'Loading...' : 'Look up'}
          </button>
        </form>

        {error && <p className="form-error" role="alert">{error}</p>}

        {incident && (
          <section className="incident-detail">
            <div className="incident-heading">
              <div>
                <h3>{incident.category.replaceAll('_', ' ')}</h3>
                <p>{incident.id}</p>
              </div>
              <div className={`incident-urgency ${incident.urgency.toLowerCase()}`}>
                {incident.urgency}
              </div>
            </div>
            <dl className="incident-facts">
              <div><dt>Status</dt><dd>{incident.status.replaceAll('_', ' ')}</dd></div>
              <div><dt>Affected count</dt><dd>{incident.affectedCount}</dd></div>
              <div><dt>Coordinates</dt><dd>{incident.latitude}, {incident.longitude}</dd></div>
              <div><dt>Assigned team</dt><dd>{incident.assignedTeamId || 'None'}</dd></div>
            </dl>

            {transitions.length > 0 ? (
              <div className="incident-update">
                {transitions.includes('TEAM_DISPATCHED') && (
                  <label>
                    Assigned rescue-team user UUID
                    <input
                      value={assignedTeamId}
                      onChange={(event) => setAssignedTeamId(event.target.value)}
                      placeholder="Required to dispatch"
                    />
                  </label>
                )}
                {transitions.includes('FALSE_ALARM') && (
                  <label>
                    Transition note
                    <textarea
                      value={note}
                      onChange={(event) => setNote(event.target.value)}
                      maxLength={1000}
                      rows={3}
                      placeholder="A reason is required for a false alarm"
                    />
                  </label>
                )}
                <div className="form-actions">
                  {transitions.map((status) => (
                    <button
                      type="button"
                      key={status}
                      className={status === 'FALSE_ALARM' ? 'danger-button' : 'primary-button'}
                      disabled={updating}
                      onClick={() => changeStatus(status)}
                    >
                      {updating ? 'Updating...' : status.replaceAll('_', ' ')}
                    </button>
                  ))}
                </div>
                {session.user.role === 'RESCUE_TEAM' && (
                  <p className="data-source-note">
                    The service verifies that a rescue-team account is assigned
                    to this incident before accepting a transition.
                  </p>
                )}
              </div>
            ) : (
              <p className="data-source-note">
                No status transitions are available for this incident state and role.
              </p>
            )}
          </section>
        )}
      </article>
    </div>
  )
}

export default CommandCenterPage
