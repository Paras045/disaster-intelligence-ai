import { useState } from 'react'

import { lookupPublicCheckIn } from './apiClient'
import './Operations.css'

function CheckInPage() {
  const [referenceId, setReferenceId] = useState('')
  const [name, setName] = useState('')
  const [phoneNumber, setPhoneNumber] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [result, setResult] = useState(null)

  async function handleLookup(event) {
    event.preventDefault()
    const reference = referenceId.trim()
    const exactName = name.trim()
    if (Boolean(reference) === Boolean(exactName)) {
      setError('Enter either the check-in reference or the exact name.')
      setResult(null)
      return
    }

    setLoading(true)
    setError('')
    setResult(null)
    try {
      setResult(await lookupPublicCheckIn({
        referenceId: reference,
        name: exactName,
        phoneNumber: phoneNumber.trim(),
      }))
    } catch (requestError) {
      setError(requestError.status === 404
        ? 'No matching check-in was found. Check the name or reference and phone number.'
        : requestError.message)
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>Check-in lookup</h2>
          <p>Confirm a check-in using its reference or exact name and phone number.</p>
        </div>
      </div>
      <article className="panel operations-panel">
        <form className="operations-form" onSubmit={handleLookup}>
          <label>
            Check-in reference (or use exact name)
            <input
              name="referenceId"
              value={referenceId}
              onChange={(event) => setReferenceId(event.target.value)}
              maxLength={36}
              autoComplete="off"
            />
          </label>
          <label>
            Exact name (or use reference)
            <input
              name="name"
              value={name}
              onChange={(event) => setName(event.target.value)}
              maxLength={160}
              autoComplete="name"
            />
          </label>
          <label>
            Phone number
            <input
              name="phoneNumber"
              type="tel"
              autoComplete="tel"
              value={phoneNumber}
              onChange={(event) => setPhoneNumber(event.target.value)}
              pattern="^\+?[0-9][0-9() .-]{5,30}$"
              maxLength={32}
              required
            />
          </label>
          {error && <p className="form-error wide-field" role="alert">{error}</p>}
          {result && (
            <div className="form-success wide-field" role="status">
              <strong>{result.found ? 'Check-in found' : 'No check-in found'}</strong>
              {result.found && (
                <p>
                  Shelter: {result.shelter_name || 'Not recorded'}
                  {' · '}Checked in: {new Date(result.checked_in_at).toLocaleString('en-IN')}
                </p>
              )}
            </div>
          )}
          <div className="wide-field form-actions">
            <button type="submit" className="primary-button" disabled={loading}>
              {loading ? 'Looking up...' : 'Look up check-in'}
            </button>
          </div>
        </form>
      </article>
      <p className="data-source-note">
        The lookup is rate-limited and uses hashes; it never returns the submitted name, phone number, or reference.
      </p>
    </div>
  )
}

export default CheckInPage
