import { useCallback, useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { bookingsApi, vehiclesApi } from '../api/client'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { DeleteByIdBar } from '../components/DeleteByIdBar'
import { Modal } from '../components/Modal'
import { EmptyState, ErrorState, LoadingState } from '../components/StateViews'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { formatCurrency, todayIsoDate, validateDecimalPositive, validateIntRange } from '../utils/validators'

const EMPTY_VEHICLE = { vehicleName: '', model: '', type: '', dailyFee: '' }

export function VehiclesPage() {
  const { isAdmin } = useAuth()
  const { showToast } = useToast()
  const navigate = useNavigate()

  const [vehicles, setVehicles] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [search, setSearch] = useState('')

  const [formOpen, setFormOpen] = useState(false)
  const [editingVehicle, setEditingVehicle] = useState(null)
  const [form, setForm] = useState(EMPTY_VEHICLE)
  const [formError, setFormError] = useState('')
  const [saving, setSaving] = useState(false)

  const [bookVehicle, setBookVehicle] = useState(null)
  const [startDate, setStartDate] = useState(todayIsoDate)
  const [durationDays, setDurationDays] = useState('1')
  const [bookError, setBookError] = useState('')
  const [bookingBusy, setBookingBusy] = useState(false)

  const [deleteTarget, setDeleteTarget] = useState(null)
  const [deleting, setDeleting] = useState(false)

  const load = useCallback(async () => {
    setLoading(true)
    setError('')
    try {
      setVehicles(await vehiclesApi.getAll())
    } catch (err) {
      setError(err.message)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase()
    if (!q) return vehicles
    return vehicles.filter(
      (v) =>
        String(v.id).includes(q) ||
        v.vehicleName?.toLowerCase().includes(q) ||
        v.model?.toLowerCase().includes(q) ||
        v.type?.toLowerCase().includes(q),
    )
  }, [vehicles, search])

  function openAdd() {
    setEditingVehicle(null)
    setForm(EMPTY_VEHICLE)
    setFormError('')
    setFormOpen(true)
  }

  function openEdit(vehicle) {
    setEditingVehicle(vehicle)
    setForm({
      vehicleName: vehicle.vehicleName || '',
      model: vehicle.model || '',
      type: vehicle.type || '',
      dailyFee: String(vehicle.dailyFee ?? ''),
    })
    setFormError('')
    setFormOpen(true)
  }

  async function handleSaveVehicle(e) {
    e.preventDefault()
    setFormError('')

    if (!form.vehicleName.trim()) return setFormError('Vehicle name is required.')
    if (!form.model.trim()) return setFormError('Model is required.')
    if (!form.type.trim()) return setFormError('Type is required.')
    const feeErr = validateDecimalPositive(form.dailyFee, 'Daily fee (INR)', { min: 1 })
    if (feeErr) return setFormError(feeErr)

    const payload = {
      vehicleName: form.vehicleName.trim(),
      model: form.model.trim(),
      type: form.type.trim(),
      dailyFee: Number(Number(form.dailyFee).toFixed(2)),
    }

    setSaving(true)
    try {
      if (editingVehicle) {
        await vehiclesApi.update(editingVehicle.id, payload)
        showToast(`Updated ${payload.vehicleName}.`)
      } else {
        await vehiclesApi.create(payload)
        showToast(`Added ${payload.vehicleName}.`)
      }
      setFormOpen(false)
      await load()
    } catch (err) {
      setFormError(err.message)
    } finally {
      setSaving(false)
    }
  }

  async function handleBookNow(e) {
    e.preventDefault()
    setBookError('')
    const today = todayIsoDate()
    if (!startDate) return setBookError('Start date is required.')
    if (startDate < today) return setBookError('Start date cannot be in the past.')
    const daysErr = validateIntRange(durationDays, 'Duration (days)', { min: 1, max: 365 })
    if (daysErr) return setBookError(daysErr)

    setBookingBusy(true)
    try {
      const created = await bookingsApi.create(bookVehicle.id, {
        startDate,
        durationDays: Number(durationDays),
      })
      showToast(
        `Booking #${created.id} created for ${bookVehicle.vehicleName} (${formatCurrency(created.totalAmount)}).`,
      )
      setBookVehicle(null)
      setStartDate(todayIsoDate())
      setDurationDays('1')
      navigate('/bookings')
    } catch (err) {
      setBookError(err.message)
    } finally {
      setBookingBusy(false)
    }
  }

  async function deleteVehicleById(id) {
    await vehiclesApi.remove(id)
    showToast(`Deleted vehicle #${id}.`)
    await load()
  }

  async function confirmDelete() {
    if (!deleteTarget) return
    setDeleting(true)
    try {
      await deleteVehicleById(deleteTarget.id)
      setDeleteTarget(null)
    } catch (err) {
      showToast(err.message, 'error')
      setDeleteTarget(null)
    } finally {
      setDeleting(false)
    }
  }

  if (loading) return <LoadingState message="Loading vehicles..." />
  if (error) return <ErrorState message={error} onRetry={load} />

  return (
    <div className="page-stack">
      <div className="page-header">
        <div>
          <h2>Vehicles</h2>
          <p className="muted">Search the fleet, browse availability, and book directly.</p>
        </div>
        {isAdmin && (
          <button type="button" className="btn btn-primary" onClick={openAdd}>
            + Add Vehicle
          </button>
        )}
      </div>

      <div className="toolbar card">
        <input
          type="search"
          className="search-input"
          placeholder="Search by vehicle name, model, type, or ID..."
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          aria-label="Search vehicles"
        />
        <span className="muted">
          Showing {filtered.length} of {vehicles.length} vehicles
        </span>
      </div>

      {isAdmin && <DeleteByIdBar entityName="vehicle" onDeleteId={deleteVehicleById} />}

      <section className="card">
        {filtered.length === 0 ? (
          <EmptyState
            title={vehicles.length === 0 ? 'No vehicles yet' : 'No matching vehicles'}
            description={
              vehicles.length === 0
                ? 'Add your first vehicle to make it available for bookings and trips.'
                : 'Try adjusting your search query.'
            }
            action={
              isAdmin &&
              vehicles.length === 0 && (
                <button type="button" className="btn btn-primary" onClick={openAdd}>
                  Add Vehicle
                </button>
              )
            }
          />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Vehicle Name</th>
                  <th>Model</th>
                  <th>Type</th>
                  <th>Daily Fee</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((v) => (
                  <tr key={v.id}>
                    <td>#{v.id}</td>
                    <td>
                      <strong>{v.vehicleName}</strong>
                    </td>
                    <td>{v.model}</td>
                    <td>
                      <span className="badge badge-neutral">{v.type}</span>
                    </td>
                    <td>{formatCurrency(v.dailyFee)} / day</td>
                    <td>
                      <div className="row-actions">
                        {isAdmin && (
                          <button
                            type="button"
                            className="btn btn-sm btn-secondary"
                            onClick={() => openEdit(v)}
                          >
                            Edit
                          </button>
                        )}
                        {isAdmin && (
                          <button
                            type="button"
                            className="btn btn-sm btn-danger"
                            onClick={() => setDeleteTarget(v)}
                          >
                            Delete
                          </button>
                        )}
                        <button
                          type="button"
                          className="btn btn-sm btn-primary"
                          onClick={() => {
                            setBookVehicle(v)
                            setStartDate(todayIsoDate())
                            setDurationDays('1')
                            setBookError('')
                          }}
                        >
                          Book Now
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <Modal
        open={formOpen}
        title={editingVehicle ? `Edit Vehicle #${editingVehicle.id}` : 'Add Vehicle'}
        onClose={() => setFormOpen(false)}
      >
        <form onSubmit={handleSaveVehicle} className="form-stack" noValidate>
          <div className="field">
            <label htmlFor="veh-name">Vehicle Name</label>
            <input
              id="veh-name"
              placeholder="Neo Comfort"
              value={form.vehicleName}
              onChange={(e) => setForm({ ...form, vehicleName: e.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="veh-model">Model</label>
            <input
              id="veh-model"
              placeholder="Model C"
              value={form.model}
              onChange={(e) => setForm({ ...form, model: e.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="veh-type">Type</label>
            <input
              id="veh-type"
              placeholder="comfort / go / black / SUV"
              value={form.type}
              onChange={(e) => setForm({ ...form, type: e.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="veh-fee">Daily Fee (INR)</label>
            <input
              id="veh-fee"
              type="number"
              min="1"
              step="0.01"
              placeholder="1500.00"
              value={form.dailyFee}
              onChange={(e) => setForm({ ...form, dailyFee: e.target.value })}
              required
            />
          </div>

          {formError && (
            <div className="alert alert-error" role="alert">
              {formError}
            </div>
          )}

          <div className="modal-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setFormOpen(false)}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Saving...' : editingVehicle ? 'Update Vehicle' : 'Add Vehicle'}
            </button>
          </div>
        </form>
      </Modal>

      <Modal
        open={Boolean(bookVehicle)}
        title={bookVehicle ? `Book ${bookVehicle.vehicleName}` : 'Book Vehicle'}
        onClose={() => setBookVehicle(null)}
      >
        {bookVehicle && (
          <form onSubmit={handleBookNow} className="form-stack" noValidate>
            <div className="summary-banner">
              <div>
                <strong>{bookVehicle.vehicleName}</strong> ({bookVehicle.model})
              </div>
              <span>{formatCurrency(bookVehicle.dailyFee)} / day</span>
            </div>

            <div className="field">
              <label htmlFor="book-now-start">Start Date</label>
              <input
                id="book-now-start"
                type="date"
                min={todayIsoDate()}
                value={startDate}
                onChange={(e) => setStartDate(e.target.value)}
                required
              />
            </div>

            <div className="field">
              <label htmlFor="book-now-days">Duration (Days)</label>
              <input
                id="book-now-days"
                type="number"
                min="1"
                max="365"
                value={durationDays}
                onChange={(e) => setDurationDays(e.target.value)}
                required
              />
            </div>

            <div className="summary-total">
              <span>Estimated Total (INR, finalized by server):</span>
              <strong>
                {Number(durationDays) > 0
                  ? formatCurrency(Number(bookVehicle.dailyFee) * Number(durationDays))
                  : '—'}
              </strong>
            </div>

            {bookError && (
              <div className="alert alert-error" role="alert">
                {bookError}
              </div>
            )}

            <div className="modal-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setBookVehicle(null)}
              >
                Cancel
              </button>
              <button type="submit" className="btn btn-primary" disabled={bookingBusy}>
                {bookingBusy ? 'Booking...' : 'Confirm Booking'}
              </button>
            </div>
          </form>
        )}
      </Modal>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title={deleteTarget ? `Delete Vehicle #${deleteTarget.id}` : 'Delete Vehicle'}
        message={
          deleteTarget
            ? `Are you sure you want to delete "${deleteTarget.vehicleName}"? Deletion is blocked if bookings or trips depend on this vehicle.`
            : ''
        }
        confirmLabel="Delete Vehicle"
        cancelLabel="Cancel"
        busy={deleting}
        onConfirm={confirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  )
}
