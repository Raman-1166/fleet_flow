import { useState } from 'react'
import { ConfirmDialog } from './ConfirmDialog'
import { validateIntRange } from '../utils/validators'

export function DeleteByIdBar({
  entityName,
  onDeleteId,
  onConflictAlternative,
  alternativeLabel = 'Cancel Instead',
}) {
  const [idInput, setIdInput] = useState('')
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const [altBusy, setAltBusy] = useState(false)
  const [error, setError] = useState('')
  const [conflictId, setConflictId] = useState(null)

  const titleLabel = entityName.charAt(0).toUpperCase() + entityName.slice(1)

  function handleSubmit(e) {
    e.preventDefault()
    setError('')
    setConflictId(null)
    const err = validateIntRange(idInput, `${titleLabel} ID`, { min: 1 })
    if (err) {
      setError(err)
      return
    }
    setConfirmOpen(true)
  }

  async function confirmDelete() {
    const id = Number(idInput)
    setBusy(true)
    setError('')
    setConflictId(null)
    try {
      await onDeleteId(id)
      setIdInput('')
      setConfirmOpen(false)
    } catch (err) {
      setConfirmOpen(false)
      setError(err.message)
      if (err.status === 409 && onConflictAlternative) {
        setConflictId(id)
      }
    } finally {
      setBusy(false)
    }
  }

  async function runAlternative() {
    if (!conflictId || !onConflictAlternative) return
    setAltBusy(true)
    try {
      await onConflictAlternative(conflictId)
      setConflictId(null)
      setError('')
      setIdInput('')
    } catch (err) {
      setError(err.message)
    } finally {
      setAltBusy(false)
    }
  }

  return (
    <section className="card delete-id-card" aria-label={`Delete ${entityName} by ID`}>
      <form onSubmit={handleSubmit} className="delete-id-form" noValidate>
        <div className="delete-id-copy">
          <strong>Delete {titleLabel} by ID</strong>
          <span className="muted">
            Blocked if other records depend on the {entityName}.
          </span>
        </div>
        <div className="delete-id-controls">
          <input
            type="number"
            min="1"
            step="1"
            className="delete-id-input"
            placeholder={`Enter ${entityName} ID...`}
            aria-label={`${titleLabel} ID to delete`}
            value={idInput}
            onChange={(e) => {
              setIdInput(e.target.value)
              if (error) setError('')
            }}
          />
          <button type="submit" className="btn btn-danger">
            Delete by ID
          </button>
        </div>
      </form>

      {error && (
        <div className="alert alert-error delete-id-alert" role="alert">
          <span>{error}</span>
          {conflictId !== null && onConflictAlternative && (
            <button
              type="button"
              className="btn btn-sm btn-secondary"
              disabled={altBusy}
              onClick={runAlternative}
            >
              {altBusy ? 'Processing...' : alternativeLabel}
            </button>
          )}
        </div>
      )}

      <ConfirmDialog
        open={confirmOpen}
        title={`Delete ${titleLabel} #${idInput}`}
        message={`Are you sure you want to delete ${entityName} #${idInput}? Deletion will be blocked if dependent records exist.`}
        confirmLabel={`Delete ${titleLabel}`}
        cancelLabel="Cancel"
        busy={busy}
        onConfirm={confirmDelete}
        onCancel={() => setConfirmOpen(false)}
      />
    </section>
  )
}