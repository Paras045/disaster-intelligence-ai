import { useCallback, useEffect, useState } from 'react'

import {
  createShelter,
  deleteShelter,
  getShelters,
  updateShelter,
} from './apiClient'
import './Operations.css'

const EMPTY_FORM = {
  name: '',
  address: '',
  latitude: '',
  longitude: '',
  capacity: '',
  availableBeds: '',
  managerId: '',
  foodPacketsCurrent: '',
  foodPacketsCapacity: '',
  medicalKitsCurrent: '',
  medicalKitsCapacity: '',
}

function nullableInteger(value) {
  return value === '' ? null : Number(value)
}

function shelterRequest(form) {
  return {
    name: form.name.trim(),
    address: form.address.trim(),
    latitude: Number(form.latitude),
    longitude: Number(form.longitude),
    capacity: Number(form.capacity),
    availableBeds: Number(form.availableBeds),
    managerId: form.managerId.trim() || null,
    foodPacketsCurrent: nullableInteger(form.foodPacketsCurrent),
    foodPacketsCapacity: nullableInteger(form.foodPacketsCapacity),
    medicalKitsCurrent: nullableInteger(form.medicalKitsCurrent),
    medicalKitsCapacity: nullableInteger(form.medicalKitsCapacity),
  }
}

function formFromShelter(shelter) {
  return Object.fromEntries(
    Object.keys(EMPTY_FORM).map((field) => [
      field,
      shelter[field] == null ? '' : String(shelter[field]),
    ]),
  )
}

function ShelterManagementPage() {
  const [shelters, setShelters] = useState([])
  const [form, setForm] = useState(EMPTY_FORM)
  const [editingId, setEditingId] = useState(null)
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  const loadShelters = useCallback(async (signal) => {
    try {
      setShelters(await getShelters({ signal }))
    } catch (requestError) {
      if (requestError.name !== 'AbortError') {
        setError(requestError.message)
      }
    } finally {
      if (!signal?.aborted) {
        setLoading(false)
      }
    }
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    getShelters({ signal: controller.signal })
      .then(setShelters)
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

  function updateField(event) {
    const { name, value } = event.target
    setForm((current) => ({ ...current, [name]: value }))
  }

  function cancelEdit() {
    setEditingId(null)
    setForm(EMPTY_FORM)
  }

  async function saveShelter(event) {
    event.preventDefault()
    setSaving(true)
    setError('')
    try {
      const request = shelterRequest(form)
      if (editingId) {
        await updateShelter(editingId, request)
      } else {
        await createShelter(request)
      }
      cancelEdit()
      setLoading(true)
      await loadShelters()
    } catch (requestError) {
      setError(requestError.message)
    } finally {
      setSaving(false)
    }
  }

  async function removeShelter(shelter) {
    if (!window.confirm(`Delete ${shelter.name}?`)) {
      return
    }
    setError('')
    try {
      await deleteShelter(shelter.id)
      setLoading(true)
      await loadShelters()
    } catch (requestError) {
      setError(requestError.message)
    }
  }

  return (
    <div className="page-content">
      <div className="welcome-section">
        <div>
          <h2>Shelter management</h2>
          <p>Manage shelter locations, bed capacity, and optional inventory counts.</p>
        </div>
        <span className="page-data-label">Manager access</span>
      </div>

      <article className="panel operations-panel">
        <div className="panel-heading">
          <div>
            <h3>{editingId ? 'Update shelter' : 'Add shelter'}</h3>
            <p>Fields are sent to the existing shelter CRUD endpoints.</p>
          </div>
        </div>
        <form className="operations-form shelter-form" onSubmit={saveShelter}>
          <label>
            Shelter name
            <input name="name" value={form.name} onChange={updateField} maxLength={200} required />
          </label>
          <label>
            Address
            <input name="address" value={form.address} onChange={updateField} required />
          </label>
          <label>
            Latitude
            <input name="latitude" type="number" min="-90" max="90" step="any" value={form.latitude} onChange={updateField} required />
          </label>
          <label>
            Longitude
            <input name="longitude" type="number" min="-180" max="180" step="any" value={form.longitude} onChange={updateField} required />
          </label>
          <label>
            Bed capacity
            <input name="capacity" type="number" min="0" step="1" value={form.capacity} onChange={updateField} required />
          </label>
          <label>
            Available beds
            <input name="availableBeds" type="number" min="0" step="1" value={form.availableBeds} onChange={updateField} required />
          </label>
          <label>
            Manager user ID (optional)
            <input name="managerId" value={form.managerId} onChange={updateField} />
          </label>
          <label>
            Food packets: current
            <input name="foodPacketsCurrent" type="number" min="0" step="1" value={form.foodPacketsCurrent} onChange={updateField} />
          </label>
          <label>
            Food packets: capacity
            <input name="foodPacketsCapacity" type="number" min="0" step="1" value={form.foodPacketsCapacity} onChange={updateField} />
          </label>
          <label>
            Medical kits: current
            <input name="medicalKitsCurrent" type="number" min="0" step="1" value={form.medicalKitsCurrent} onChange={updateField} />
          </label>
          <label>
            Medical kits: capacity
            <input name="medicalKitsCapacity" type="number" min="0" step="1" value={form.medicalKitsCapacity} onChange={updateField} />
          </label>

          {error && <p className="form-error wide-field" role="alert">{error}</p>}
          <div className="wide-field form-actions">
            <button type="submit" className="primary-button" disabled={saving}>
              {saving ? 'Saving...' : editingId ? 'Save changes' : 'Create shelter'}
            </button>
            {editingId && (
              <button type="button" className="secondary-button" onClick={cancelEdit}>
                Cancel
              </button>
            )}
          </div>
        </form>
      </article>

      <article className="panel shelter-list-panel">
        <div className="panel-heading">
          <div>
            <h3>Shelters</h3>
            <p>Capacity and inventory are shown only when provided by the service.</p>
          </div>
        </div>
        {loading ? (
          <p>Loading shelters...</p>
        ) : shelters.length > 0 ? (
          <div className="shelter-table-wrap">
            <table className="shelter-table">
              <thead>
                <tr>
                  <th scope="col">Shelter</th>
                  <th scope="col">Beds open</th>
                  <th scope="col">Food packets</th>
                  <th scope="col">Medical kits</th>
                  <th scope="col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {shelters.map((shelter) => (
                  <tr key={shelter.id}>
                    <td>
                      <strong>{shelter.name}</strong>
                      <span>{shelter.address}</span>
                    </td>
                    <td>
                      {shelter.availableBeds} / {shelter.capacity}
                      <progress max={Math.max(shelter.capacity, 1)} value={shelter.availableBeds} />
                    </td>
                    <td>
                      {shelter.foodPacketsCurrent == null || shelter.foodPacketsCapacity == null
                        ? 'Unavailable'
                        : `${shelter.foodPacketsCurrent} / ${shelter.foodPacketsCapacity}`}
                    </td>
                    <td>
                      {shelter.medicalKitsCurrent == null || shelter.medicalKitsCapacity == null
                        ? 'Unavailable'
                        : `${shelter.medicalKitsCurrent} / ${shelter.medicalKitsCapacity}`}
                    </td>
                    <td className="table-actions">
                      <button
                        type="button"
                        className="secondary-button"
                        onClick={() => {
                          setEditingId(shelter.id)
                          setForm(formFromShelter(shelter))
                        }}
                      >
                        Edit
                      </button>
                      <button
                        type="button"
                        className="danger-button"
                        onClick={() => removeShelter(shelter)}
                      >
                        Delete
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <p>No shelters were returned by the service.</p>
        )}
      </article>
    </div>
  )
}

export default ShelterManagementPage
