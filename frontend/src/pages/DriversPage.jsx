import { useCallback, useEffect, useState } from 'react'
import { driversApi } from '../api/client'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { Modal } from '../components/Modal'
import { EmptyState, ErrorState, LoadingState } from '../components/StateViews'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { validateEmail, validateLicenseNumber } from '../utils/validators'

const EMPTY_DRIVER = { name: '', email: '', licenseNumber: '', specialization: '' }

export function DriversPage() {
  const { isAdmin } = useAuth()
  const { showToast } = useToast()

  const [drivers, setDrivers] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const [formOpen, setFormOpen] = useState(false)
  const [editingDriver, setEditingDriver] = useState(null)
  const [form, setForm] = useState(EMPTY_DRIVER)
  const [formError, setFormError] = useState('')
  const [saving, setSaving] = useState(false)

  const [deleteTarget, setDeleteTarget] = useState(null)
  const [deleting, setDeleting] = useState(false)

  const load = useCallback(async () => {
    setLoading(true)
    setError('')
    try {
      setDrivers(await driversApi.getAll())
    } catch (err) {
      setError(err.message)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  function openAdd() {
    setEditingDriver(null)
    setForm(EMPTY_DRIVER)
    setFormError('')
    setFormOpen(true)
  }

  function openEdit(driver) {
    setEditingDriver(driver)
    setForm({
      name: driver.name || '',
      email: driver.email || '',
      licenseNumber: String(driver.licenseNumber ?? ''),
      specialization: driver.specialization || '',
    })
    setFormError('')
    setFormOpen(true)
  }

  async function handleSave(e) {
    e.preventDefault()
    setFormError('')

    if (!form.name.trim()) return setFormError('Driver name is required.')
    const emailErr = validateEmail(form.email)
    if (emailErr) return setFormError(emailErr)
    const licErr = validateLicenseNumber(form.licenseNumber)
    if (licErr) return setFormError(licErr)
    if (!form.specialization.trim()) return setFormError('Specialization is required.')

    const payload = {
      name: form.name.trim(),
      email: form.email.trim(),
      licenseNumber: form.licenseNumber.trim(),
      specialization: form.specialization.trim(),
    }

    setSaving(true)
    try {
      if (editingDriver) {
        await driversApi.update(editingDriver.id, payload)
        showToast(`Updated driver ${payload.name}.`)
      } else {
        await driversApi.create(payload)
        showToast(`Added driver ${payload.name}.`)
      }
      setFormOpen(false)
      await load()
    } catch (err) {
      setFormError(err.message)
    } finally {
      setSaving(false)
    }
  }

  async function confirmDelete() {
    if (!deleteTarget) return
    setDeleting(true)
    try {
      await driversApi.remove(deleteTarget.id)
      showToast(`Deleted driver ${deleteTarget.name}.`)
      setDeleteTarget(null)
      await load()
    } catch (err) {
      showToast(err.message, 'error')
    } finally {
      setDeleting(false)
    }
  }

  if (loading) return <LoadingState message="Loading drivers..." />
  if (error) return <ErrorState message={error} onRetry={load} />

  return (
    <div className="page-stack">
      <div className="page-header">
        <div>
          <h2>Drivers</h2>
          <p className="muted">View registered drivers and their specializations.</p>
        </div>
        {isAdmin && (
          <button type="button" className="btn btn-primary" onClick={openAdd}>
            + Add Driver
          </button>
        )}
      </div>

      <section className="card">
        {drivers.length === 0 ? (
          <EmptyState
            title="No drivers registered"
            description={
              isAdmin
                ? 'Add a driver so you can assign them to trips.'
                : 'No drivers are currently listed in the roster.'
            }
            action={
              isAdmin && (
                <button type="button" className="btn btn-primary" onClick={openAdd}>
                  Add Driver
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
                  <th>Name</th>
                  <th>Email</th>
                  <th>License #</th>
                  <th>Specialization</th>
                  {isAdmin && <th>Actions</th>}
                </tr>
              </thead>
              <tbody>
                {drivers.map((d) => (
                  <tr key={d.id}>
                    <td>#{d.id}</td>
                    <td>
                      <strong>{d.name}</strong>
                    </td>
                    <td>{d.email}</td>
                    <td>{d.licenseNumber}</td>
                    <td>
                      <span className="badge badge-neutral">{d.specialization}</span>
                    </td>
                    {isAdmin && (
                      <td>
                        <div className="row-actions">
                          <button
                            type="button"
                            className="btn btn-sm btn-secondary"
                            onClick={() => openEdit(d)}
                          >
                            Edit
                          </button>
                          <button
                            type="button"
                            className="btn btn-sm btn-danger"
                            onClick={() => setDeleteTarget(d)}
                          >
                            Delete
                          </button>
                        </div>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <Modal
        open={formOpen}
        title={editingDriver ? `Edit Driver #${editingDriver.id}` : 'Add Driver'}
        onClose={() => setFormOpen(false)}
      >
        <form onSubmit={handleSave} className="form-stack" noValidate>
          <div className="field">
            <label htmlFor="drv-name">Full Name</label>
            <input
              id="drv-name"
              placeholder="Sam Patel"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="drv-email">Email</label>
            <input
              id="drv-email"
              type="email"
              placeholder="sam@example.com"
              value={form.email}
              onChange={(e) => setForm({ ...form, email: e.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="drv-lic">License Number</label>
            <input
              id="drv-lic"
              type="text"
              placeholder="DL-14-2026-AB"
              value={form.licenseNumber}
              onChange={(e) => setForm({ ...form, licenseNumber: e.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="drv-spec">Specialization</label>
            <input
              id="drv-spec"
              placeholder="EV / Highway / Luxury"
              value={form.specialization}
              onChange={(e) => setForm({ ...form, specialization: e.target.value })}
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
              {saving ? 'Saving...' : editingDriver ? 'Update Driver' : 'Add Driver'}
            </button>
          </div>
        </form>
      </Modal>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title="Delete Driver"
        message={
          deleteTarget
            ? `Are you sure you want to delete driver "${deleteTarget.name}"? This cannot be undone.`
            : ''
        }
        confirmLabel="Delete Driver"
        cancelLabel="Cancel"
        busy={deleting}
        onConfirm={confirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  )
}
