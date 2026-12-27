import { useCallback, useEffect, useState } from 'react'
import { customersApi } from '../api/client'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { DeleteByIdBar } from '../components/DeleteByIdBar'
import { Modal } from '../components/Modal'
import { EmptyState, ErrorState, LoadingState } from '../components/StateViews'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { validateEmail, validateMobile } from '../utils/validators'

const EMPTY_FORM = { name: '', email: '', mobile: '', password: '', role: 'CUSTOMER' }

export function CustomersPage() {
  const { user } = useAuth()
  const { showToast } = useToast()

  const [customers, setCustomers] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const [createOpen, setCreateOpen] = useState(false)
  const [form, setForm] = useState(EMPTY_FORM)
  const [formError, setFormError] = useState('')
  const [saving, setSaving] = useState(false)

  const [deleteTarget, setDeleteTarget] = useState(null)
  const [deleting, setDeleting] = useState(false)

  const load = useCallback(async () => {
    setLoading(true)
    setError('')
    try {
      setCustomers(await customersApi.getAll())
    } catch (err) {
      setError(err.message)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  async function handleCreate(e) {
    e.preventDefault()
    setFormError('')

    if (!form.name.trim()) return setFormError('Name is required.')
    const emailErr = validateEmail(form.email)
    if (emailErr) return setFormError(emailErr)
    const mobileErr = validateMobile(form.mobile)
    if (mobileErr) return setFormError(mobileErr)
    if (form.password && form.password.length < 8) {
      return setFormError('Password must be at least 8 characters if provided.')
    }

    setSaving(true)
    try {
      const created = await customersApi.create({
        name: form.name.trim(),
        email: form.email.trim(),
        mobile: form.mobile.trim(),
        password: form.password || undefined,
        role: form.role,
      })
      showToast(`Created customer #${created.id} (${created.name}).`)
      setCreateOpen(false)
      setForm(EMPTY_FORM)
      await load()
    } catch (err) {
      setFormError(err.message)
    } finally {
      setSaving(false)
    }
  }

  async function deleteCustomerById(id) {
    await customersApi.remove(id)
    showToast(`Deleted customer #${id}.`)
    await load()
  }

  async function confirmDelete() {
    if (!deleteTarget) return
    setDeleting(true)
    try {
      await deleteCustomerById(deleteTarget.id)
      setDeleteTarget(null)
    } catch (err) {
      showToast(err.message, 'error')
      setDeleteTarget(null)
    } finally {
      setDeleting(false)
    }
  }

  if (loading) return <LoadingState message="Loading customers..." />
  if (error) return <ErrorState message={error} onRetry={load} />

  return (
    <div className="page-stack">
      <div className="page-header">
        <div>
          <h2>Customers (Admin)</h2>
          <p className="muted">
            Manage registered customer and admin accounts. Accounts with bookings, payments, or
            feedback cannot be deleted.
          </p>
        </div>
        <button
          type="button"
          className="btn btn-primary"
          onClick={() => {
            setForm(EMPTY_FORM)
            setFormError('')
            setCreateOpen(true)
          }}
        >
          + Add Customer
        </button>
      </div>

      <DeleteByIdBar entityName="customer" onDeleteId={deleteCustomerById} />

      <section className="card">
        {customers.length === 0 ? (
          <EmptyState title="No customers found" description="Create a customer account to begin." />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Name</th>
                  <th>Email</th>
                  <th>Mobile</th>
                  <th>Role</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {customers.map((c) => (
                  <tr key={c.id}>
                    <td>#{c.id}</td>
                    <td>
                      <strong>{c.name}</strong>
                    </td>
                    <td>{c.email}</td>
                    <td>{c.mobile}</td>
                    <td>
                      <span className="badge badge-info">{c.role || 'CUSTOMER'}</span>
                    </td>
                    <td>
                      <button
                        type="button"
                        className="btn btn-sm btn-danger"
                        disabled={c.id === user?.id}
                        title={c.id === user?.id ? 'Cannot delete current admin account' : ''}
                        onClick={() => setDeleteTarget(c)}
                      >
                        Delete
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <Modal open={createOpen} title="Add Customer" onClose={() => setCreateOpen(false)}>
        <form onSubmit={handleCreate} className="form-stack" noValidate>
          <div className="field">
            <label htmlFor="cust-name">Full Name</label>
            <input
              id="cust-name"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="cust-email">Email</label>
            <input
              id="cust-email"
              type="email"
              value={form.email}
              onChange={(e) => setForm({ ...form, email: e.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="cust-mobile">Mobile Number</label>
            <input
              id="cust-mobile"
              inputMode="numeric"
              value={form.mobile}
              onChange={(e) => setForm({ ...form, mobile: e.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="cust-password">Password (Optional)</label>
            <input
              id="cust-password"
              type="password"
              placeholder="At least 8 characters"
              value={form.password}
              onChange={(e) => setForm({ ...form, password: e.target.value })}
            />
          </div>
          <div className="field">
            <label htmlFor="cust-role">Role</label>
            <select
              id="cust-role"
              value={form.role}
              onChange={(e) => setForm({ ...form, role: e.target.value })}
            >
              <option value="CUSTOMER">CUSTOMER</option>
              <option value="ADMIN">ADMIN</option>
            </select>
          </div>

          {formError && (
            <div className="alert alert-error" role="alert">
              {formError}
            </div>
          )}

          <div className="modal-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setCreateOpen(false)}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Creating...' : 'Create Customer'}
            </button>
          </div>
        </form>
      </Modal>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title={deleteTarget ? `Delete Customer #${deleteTarget.id}` : 'Delete Customer'}
        message={
          deleteTarget
            ? `Are you sure you want to delete "${deleteTarget.name}"? Deletion is blocked if dependent bookings, payments, or feedback exist.`
            : ''
        }
        confirmLabel="Delete Customer"
        cancelLabel="Cancel"
        busy={deleting}
        onConfirm={confirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  )
}