import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { bookingsApi, paymentsApi, vehiclesApi } from '../api/client'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { DeleteByIdBar } from '../components/DeleteByIdBar'
import { EmptyState, ErrorState, LoadingState, StatusBadge } from '../components/StateViews'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { formatCurrency } from '../utils/validators'

function ensureRazorpayLoaded() {
  if (typeof window !== 'undefined' && typeof window.Razorpay === 'function') {
    return Promise.resolve(window.Razorpay)
  }
  return new Promise((resolve, reject) => {
    const existing = document.querySelector('script[src*="checkout.razorpay.com"]')
    if (existing) {
      existing.addEventListener('load', () => {
        if (typeof window.Razorpay === 'function') resolve(window.Razorpay)
        else reject(new Error('Razorpay Checkout SDK did not initialize.'))
      })
      existing.addEventListener('error', () =>
        reject(new Error('Unable to load Razorpay Checkout SDK. Check internet connectivity.')),
      )
      return
    }
    const script = document.createElement('script')
    script.src = 'https://checkout.razorpay.com/v1/checkout.js'
    script.async = true
    script.onload = () => {
      if (typeof window.Razorpay === 'function') resolve(window.Razorpay)
      else reject(new Error('Razorpay Checkout SDK did not initialize.'))
    }
    script.onerror = () =>
      reject(new Error('Unable to load Razorpay Checkout SDK. Check internet connectivity.'))
    document.head.appendChild(script)
  })
}

export function PaymentsPage() {
  const { user, isAdmin } = useAuth()
  const { showToast } = useToast()

  const [payments, setPayments] = useState([])
  const [bookings, setBookings] = useState([])
  const [vehicles, setVehicles] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const [selectedBookingId, setSelectedBookingId] = useState('')
  const [payError, setPayError] = useState('')
  const [paying, setPaying] = useState(false)
  const [busyRowId, setBusyRowId] = useState(null)

  const [deleteTarget, setDeleteTarget] = useState(null)
  const [deleting, setDeleting] = useState(false)

  const fetchAll = useCallback(async () => {
    const [allPayments, allBookings, allVehicles] = await Promise.all([
      paymentsApi.getAll(),
      bookingsApi.getAll(),
      vehiclesApi.getAll(),
    ])
    setPayments(allPayments)
    setBookings(allBookings)
    setVehicles(allVehicles)
    return { allPayments, allBookings }
  }, [])

  const load = useCallback(async () => {
    setLoading(true)
    setError('')
    try {
      await fetchAll()
    } catch (err) {
      setError(err.message)
    } finally {
      setLoading(false)
    }
  }, [fetchAll])

  useEffect(() => {
    load()
  }, [load])

  // If a booking was just created, give Kafka consumer a moment to materialize its PENDING payment
  useEffect(() => {
    if (loading || error) return
    const paymentBookingIds = new Set(
      payments.filter((p) => p.customerid === user.id).map((p) => p.bookingid),
    )
    const awaitingSync = bookings.some(
      (b) =>
        b.customerid === user.id &&
        String(b.status).toUpperCase() !== 'CANCELLED' &&
        !paymentBookingIds.has(b.id),
    )
    if (!awaitingSync) return

    const timer = setTimeout(() => {
      fetchAll().catch(() => {})
    }, 1500)
    return () => clearTimeout(timer)
  }, [loading, error, bookings, payments, user.id, fetchAll])

  const vehicleMap = useMemo(() => new Map(vehicles.map((v) => [v.id, v])), [vehicles])
  const bookingMap = useMemo(() => new Map(bookings.map((b) => [b.id, b])), [bookings])

  const visiblePayments = useMemo(
    () =>
      [...payments]
        .filter((p) => isAdmin || p.customerid === user.id)
        .sort((a, b) => b.id - a.id),
    [payments, user.id, isAdmin],
  )

  const unpaidBookings = useMemo(() => {
    const settledStatuses = new Set(['PAID', 'REFUNDED', 'REFUND_PENDING'])
    const settledBookingIds = new Set(
      visiblePayments
        .filter((p) => settledStatuses.has(String(p.status).toUpperCase()))
        .map((p) => p.bookingid),
    )
    const pendingByBooking = new Map(
      visiblePayments
        .filter((p) => String(p.status).toUpperCase() === 'PENDING')
        .map((p) => [p.bookingid, p]),
    )
    return bookings
      .filter(
        (b) =>
          (isAdmin || b.customerid === user.id) &&
          String(b.status).toUpperCase() !== 'CANCELLED' &&
          !settledBookingIds.has(b.id),
      )
      .map((b) => {
        const vehicle = vehicleMap.get(b.vehicleid)
        const pendingPayment = pendingByBooking.get(b.id) || null
        const serverTotal =
          b.totalAmount !== null && b.totalAmount !== undefined
            ? Number(b.totalAmount)
            : vehicle
              ? Number(vehicle.dailyFee) * b.durationDays
              : null
        const amount =
          pendingPayment && Number(pendingPayment.amount) > 0
            ? Number(pendingPayment.amount)
            : serverTotal
        return { booking: b, vehicle, pendingPayment, amount }
      })
      .filter((item) => item.amount !== null)
  }, [bookings, visiblePayments, user.id, isAdmin, vehicleMap])

  useEffect(() => {
    if (!unpaidBookings.length) {
      if (selectedBookingId !== '') setSelectedBookingId('')
    } else if (!unpaidBookings.some((u) => String(u.booking.id) === String(selectedBookingId))) {
      setSelectedBookingId(String(unpaidBookings[0].booking.id))
    }
  }, [unpaidBookings, selectedBookingId])

  const activeChoice = unpaidBookings.find(
    (u) => String(u.booking.id) === String(selectedBookingId),
  )

  async function startRazorpayPayment(bookingId, onBusyChange) {
    setPayError('')
    onBusyChange(true)
    try {
      const order = await paymentsApi.createOrder(bookingId)
      const Razorpay = await ensureRazorpayLoaded()

      await new Promise((resolve, reject) => {
        const rzp = new Razorpay({
          key: order.keyId,
          amount: order.amountInPaise,
          currency: order.currency || 'INR',
          name: 'FleetFlow Vehicle Rentals',
          description: `Booking #${order.bookingId}`,
          order_id: order.orderId,
          prefill: {
            name: user.name || '',
            email: user.email || '',
            contact: user.mobile || '',
          },
          theme: { color: '#2563eb' },
          modal: {
            ondismiss: () => resolve(false),
          },
          handler: async (rzpResponse) => {
            try {
              await paymentsApi.verifyRazorpay({
                paymentId: order.paymentId,
                bookingId: order.bookingId,
                razorpayOrderId: rzpResponse.razorpay_order_id,
                razorpayPaymentId: rzpResponse.razorpay_payment_id,
                razorpaySignature: rzpResponse.razorpay_signature,
              })
              resolve(true)
            } catch (verifyErr) {
              reject(verifyErr)
            }
          },
        })
        rzp.on('payment.failed', (failure) => {
          const reason = failure?.error?.description || 'Razorpay test payment failed.'
          reject(new Error(reason))
        })
        rzp.open()
      }).then(async (verified) => {
        if (verified) {
          showToast(
            `Razorpay payment (${formatCurrency(order.amount)}) verified for booking #${bookingId}.`,
          )
          await load()
        } else {
          showToast('Checkout closed. Payment remains PENDING.')
        }
      })
    } catch (err) {
      setPayError(err.message)
      showToast(err.message, 'error')
    } finally {
      onBusyChange(false)
    }
  }

  async function handlePay(e) {
    e.preventDefault()
    if (!activeChoice) return setPayError('Select an unpaid booking.')
    await startRazorpayPayment(activeChoice.booking.id, setPaying)
  }

  async function handleRefund(payment) {
    setBusyRowId(payment.id)
    try {
      const updated = await paymentsApi.refund(payment.id)
      showToast(`Payment #${payment.id} status: ${updated.status}.`)
      await load()
    } catch (err) {
      showToast(err.message, 'error')
    } finally {
      setBusyRowId(null)
    }
  }

  async function handleSyncRefund(payment) {
    setBusyRowId(payment.id)
    try {
      const updated = await paymentsApi.syncRefund(payment.id)
      showToast(`Refund status synced: ${updated.status}.`)
      await load()
    } catch (err) {
      showToast(err.message, 'error')
    } finally {
      setBusyRowId(null)
    }
  }

  async function deletePaymentById(id) {
    await paymentsApi.remove(id)
    showToast(`Deleted payment #${id}.`)
    await load()
  }

  async function confirmDelete() {
    if (!deleteTarget) return
    setDeleting(true)
    try {
      await deletePaymentById(deleteTarget.id)
      setDeleteTarget(null)
    } catch (err) {
      showToast(err.message, 'error')
      setDeleteTarget(null)
    } finally {
      setDeleting(false)
    }
  }

  if (loading) return <LoadingState message="Loading payments..." />
  if (error) return <ErrorState message={error} onRetry={load} />

  return (
    <div className="page-stack">
      <div className="page-header">
        <div>
          <h2>{isAdmin ? 'All Payments (INR)' : 'My Payments (INR)'}</h2>
          <p className="muted">
            Pay securely with Razorpay (Test Mode). Amounts and payment verification are enforced on
            the server.
          </p>
        </div>
        <button type="button" className="btn btn-secondary" onClick={load}>
          Refresh
        </button>
      </div>

      {isAdmin && <DeleteByIdBar entityName="payment" onDeleteId={deletePaymentById} />}

      <section className="card">
        <h3>Pay for an Unpaid Booking</h3>
        {unpaidBookings.length === 0 ? (
          <EmptyState
            title="All caught up!"
            description="You have no active unpaid bookings."
            action={
              <Link to="/bookings" className="btn btn-secondary">
                Go to My Bookings
              </Link>
            }
          />
        ) : (
          <form onSubmit={handlePay} className="pay-form" noValidate>
            <div className="field">
              <label htmlFor="pay-booking">Unpaid Booking</label>
              <select
                id="pay-booking"
                value={selectedBookingId}
                onChange={(e) => setSelectedBookingId(e.target.value)}
                required
              >
                {unpaidBookings.map(({ booking, vehicle, amount }) => (
                  <option key={booking.id} value={booking.id}>
                    #{booking.id} — {vehicle ? vehicle.vehicleName : `Vehicle #${booking.vehicleid}`} (
                    {booking.durationDays} days
                    {vehicle ? ` × ${formatCurrency(vehicle.dailyFee)}` : ''} = {formatCurrency(amount)})
                  </option>
                ))}
              </select>
            </div>

            {activeChoice && (
              <div className="summary-total">
                <span>
                  {activeChoice.vehicle
                    ? `Server Total (${activeChoice.booking.durationDays} × ${formatCurrency(activeChoice.vehicle.dailyFee)} INR):`
                    : `Server Total (${activeChoice.booking.durationDays} days INR):`}
                </span>
                <strong>{formatCurrency(activeChoice.amount)}</strong>
              </div>
            )}

            {payError && (
              <div className="alert alert-error" role="alert">
                {payError}
              </div>
            )}

            <div>
              <button type="submit" className="btn btn-primary" disabled={paying}>
                {paying ? 'Opening Razorpay...' : 'Pay with Razorpay (INR)'}
              </button>
            </div>
          </form>
        )}
      </section>

      <section className="card">
        <h3>Payment History</h3>
        {visiblePayments.length === 0 ? (
          <EmptyState
            title="No payment records yet"
            description="Payments you make for your bookings will appear here."
          />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Booking & Vehicle</th>
                  <th>Amount (INR)</th>
                  <th>Gateway Reference</th>
                  <th>Date</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {visiblePayments.map((p) => {
                  const booking = bookingMap.get(p.bookingid)
                  const vehicle = booking ? vehicleMap.get(booking.vehicleid) : null
                  const upperStatus = String(p.status).toUpperCase()
                  const isBookingCancelled =
                    booking && String(booking.status).toUpperCase() === 'CANCELLED'
                  const canRefund =
                    upperStatus === 'PAID' &&
                    Boolean(p.razorpayPaymentId) &&
                    (isAdmin || isBookingCancelled)
                  const canSyncRefund =
                    upperStatus === 'REFUND_PENDING' && Boolean(p.razorpayRefundId)
                  const canQuickPay =
                    upperStatus === 'PENDING' && (!booking || !isBookingCancelled)

                  return (
                    <tr key={p.id}>
                      <td>#{p.id}</td>
                      <td>
                        <div>
                          <strong>Booking #{p.bookingid}</strong>
                          <div className="cell-sub">
                            {vehicle
                              ? `${vehicle.vehicleName} (${booking.durationDays} days)`
                              : booking
                                ? `${booking.durationDays} days`
                                : 'Booking details unavailable'}
                          </div>
                        </div>
                      </td>
                      <td>
                        <strong>{formatCurrency(p.amount)}</strong>
                        <div className="cell-sub">{p.currency || 'INR'}</div>
                      </td>
                      <td>
                        <div className="cell-sub">
                          {p.razorpayPaymentId
                            ? `Pay: ${p.razorpayPaymentId}`
                            : p.razorpayOrderId
                              ? `Order: ${p.razorpayOrderId}`
                              : '—'}
                        </div>
                        {p.razorpayRefundId && (
                          <div className="cell-sub">Refund: {p.razorpayRefundId}</div>
                        )}
                      </td>
                      <td>{p.paymentDate || '—'}</td>
                      <td>
                        <StatusBadge status={p.status} />
                      </td>
                      <td>
                        <div className="row-actions">
                          {canQuickPay && (
                            <button
                              type="button"
                              className="btn btn-sm btn-primary"
                              disabled={busyRowId === p.id}
                              onClick={() =>
                                startRazorpayPayment(p.bookingid, (busy) =>
                                  setBusyRowId(busy ? p.id : null),
                                )
                              }
                            >
                              {busyRowId === p.id ? 'Processing...' : 'Pay with Razorpay'}
                            </button>
                          )}
                          {canRefund && (
                            <button
                              type="button"
                              className="btn btn-sm btn-secondary"
                              disabled={busyRowId === p.id}
                              onClick={() => handleRefund(p)}
                            >
                              {busyRowId === p.id ? 'Refunding...' : 'Request Refund'}
                            </button>
                          )}
                          {canSyncRefund && (
                            <button
                              type="button"
                              className="btn btn-sm btn-secondary"
                              disabled={busyRowId === p.id}
                              onClick={() => handleSyncRefund(p)}
                            >
                              {busyRowId === p.id ? 'Checking...' : 'Check Refund'}
                            </button>
                          )}
                          {isAdmin && (
                            <button
                              type="button"
                              className="btn btn-sm btn-danger"
                              onClick={() => setDeleteTarget(p)}
                            >
                              Delete
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        title={deleteTarget ? `Delete Payment #${deleteTarget.id}` : 'Delete Payment'}
        message={
          deleteTarget
            ? `Are you sure you want to delete payment #${deleteTarget.id}? Paid/refunded records and payments linked to active bookings cannot be deleted.`
            : ''
        }
        confirmLabel="Delete Payment"
        cancelLabel="Cancel"
        busy={deleting}
        onConfirm={confirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  )
}
