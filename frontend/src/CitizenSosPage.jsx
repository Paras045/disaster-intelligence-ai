import { useState } from 'react'

import { submitSos } from './apiClient'
import NotAvailableYet from './NotAvailableYet'
import './Operations.css'

const CATEGORIES = ['MEDICAL', 'TRAPPED_FLOOD', 'FOOD_WATER', 'POWER_DOWN']

function CitizenSosPage() {
  const [form, setForm] = useState({
    category: 'MEDICAL',
    lat: '',
    lng: '',
    peopleInGroup: '1',
    phoneNumber: '',
    notes: '',
  })
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [accepted, setAccepted] = useState(null)

  function updateField(event) {
    const { name, value } = event.target
    setForm((current) => ({ ...current, [name]: value }))
  }

  async function handleSubmit(event) {
    event.preventDefault()
    setSubmitting(true)
    setError('')
    setAccepted(null)

    try {
      const response = await submitSos({
        category: form.category,
        lat: Number(form.lat),
        lng: Number(form.lng),
        people_in_group: Number(form.peopleInGroup),
        phone_number: form.phoneNumber.trim(),
        notes: form.notes.trim() || null,
      })
      setAccepted(response)
    } catch (requestError) {
      setError(requestError.message)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>Request assistance</h2>
          <p>Submit an SOS report without creating an account.</p>
        </div>
        <span className="page-data-label">Public report</span>
      </div>

      <div className="demo-notice">
        This coordination prototype is not a replacement for emergency number
        112. For immediate danger, contact local emergency services. Anonymous
        reports require a contact phone number and are marked unverified.
      </div>

      <article className="panel operations-panel">
        <form className="operations-form" onSubmit={handleSubmit}>
          <label>
            Category
            <select
              name="category"
              value={form.category}
              onChange={updateField}
              required
            >
              {CATEGORIES.map((category) => (
                <option key={category} value={category}>
                  {category.replaceAll('_', ' ')}
                </option>
              ))}
            </select>
          </label>

          <label>
            Phone number
            <input
              name="phoneNumber"
              type="tel"
              autoComplete="tel"
              value={form.phoneNumber}
              onChange={updateField}
              pattern="^\+?[0-9][0-9() .-]{5,30}$"
              maxLength={32}
              required
            />
          </label>

          <label>
            Latitude
            <input
              name="lat"
              type="number"
              min="-90"
              max="90"
              step="any"
              value={form.lat}
              onChange={updateField}
              required
            />
          </label>

          <label>
            Longitude
            <input
              name="lng"
              type="number"
              min="-180"
              max="180"
              step="any"
              value={form.lng}
              onChange={updateField}
              required
            />
          </label>

          <label>
            People in group
            <input
              name="peopleInGroup"
              type="number"
              min="1"
              step="1"
              value={form.peopleInGroup}
              onChange={updateField}
              required
            />
          </label>

          <label className="wide-field">
            Notes (optional)
            <textarea
              name="notes"
              maxLength={4000}
              value={form.notes}
              onChange={updateField}
              rows={4}
            />
          </label>

          <div className="wide-field">
            <label htmlFor="sos-photo">Photo (optional)</label>
            <input
              id="sos-photo"
              type="file"
              accept="image/*"
              disabled
              aria-describedby="sos-photo-status"
            />
            <NotAvailableYet
              feature="Photo upload"
              explanation="A pre-signed S3 upload endpoint is not available in core-service. No file is uploaded or attached to this report."
            />
            <span id="sos-photo-status" className="visually-hidden">
              Photo upload is not available yet.
            </span>
          </div>

          {error && <p className="form-error wide-field" role="alert">{error}</p>}
          {accepted && (
            <p className="form-success wide-field" role="status">
              Report accepted by the service. Reference: {accepted.reportId}.
              Status: {accepted.status}.
            </p>
          )}

          <div className="wide-field form-actions">
            <button type="submit" className="primary-button" disabled={submitting}>
              {submitting ? 'Submitting...' : 'Submit SOS'}
            </button>
          </div>
        </form>
      </article>
    </div>
  )
}

export default CitizenSosPage
