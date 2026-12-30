const API_BASE = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/+$/, '')
export const AUTH_STORAGE_KEY = 'vehicle_rental_auth'
export const LEGACY_STORAGE_KEY = 'vehicle_rental_user'

export function getStoredToken() {
  try {
    const raw = localStorage.getItem(AUTH_STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed.token === 'string' && parsed.token ? parsed.token : null
  } catch {
    return null
  }
}

function buildQuery(params) {
  if (!params) return ''
  const entries = Object.entries(params).filter(([, v]) => v !== undefined && v !== null && v !== '')
  if (!entries.length) return ''
  return '?' + new URLSearchParams(entries).toString()
}

async function request(path, options = {}) {
  const token = getStoredToken()
  const headers = {
    'Content-Type': 'application/json',
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
    ...(options.headers || {}),
  }

  let response
  try {
    response = await fetch(`${API_BASE}${path}`, {
      ...options,
      headers,
    })
  } catch {
    throw new Error('Unable to reach the backend server. Check that the Gateway and services are running.')
  }

  const rawText = await response.text()
  let parsed = null
  if (rawText) {
    try {
      parsed = JSON.parse(rawText)
    } catch {
      parsed = rawText
    }
  }

  if (!response.ok) {
    if (response.status === 401 && !path.startsWith('/auth/')) {
      localStorage.removeItem(AUTH_STORAGE_KEY)
      window.dispatchEvent(new Event('auth:unauthorized'))
    }
    const serverMessage =
      (parsed && typeof parsed === 'object' && (parsed.message || parsed.error)) ||
      (typeof parsed === 'string' ? parsed : '')
    const fallbackMessage =
      response.status === 404
        ? `Record not found (404) on ${path}.`
        : response.status === 403
          ? 'You do not have permission to perform this action.'
          : response.status === 401
            ? 'Please sign in to continue.'
            : `Request failed (${response.status}) on ${path}.`

    const err = new Error(serverMessage || fallbackMessage)
    err.status = response.status
    if (parsed && typeof parsed === 'object' && parsed.code) {
      err.code = parsed.code
    }
    throw err
  }

  return parsed
}

export const authApi = {
  login: (body) => request('/auth/login', { method: 'POST', body: JSON.stringify(body) }),
  register: (body) => request('/auth/register', { method: 'POST', body: JSON.stringify(body) }),
  setPassword: (body) =>
    request('/auth/set-password', { method: 'POST', body: JSON.stringify(body) }),
}

export const customersApi = {
  getMe: () => request('/customers/me'),
  updateMe: (body) => request('/customers/me', { method: 'PUT', body: JSON.stringify(body) }),
  getAll: async () => (await request('/customers')) || [],
  getById: (id) => request(`/customers/${id}`),
  create: (body) => request('/customers', { method: 'POST', body: JSON.stringify(body) }),
  update: (id, body) => request(`/customers/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  remove: (id) => request(`/customers/${id}`, { method: 'DELETE' }),
}

export const vehiclesApi = {
  getAll: async () => (await request('/vehicles')) || [],
  getById: (id) => request(`/vehicles/${id}`),
  create: (body) => request('/vehicles', { method: 'POST', body: JSON.stringify(body) }),
  update: (id, body) => request(`/vehicles/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  remove: (id) => request(`/vehicles/${id}`, { method: 'DELETE' }),
}

export const driversApi = {
  getAll: async () => (await request('/drivers')) || [],
  getById: (id) => request(`/drivers/${id}`),
  create: (body) => request('/drivers', { method: 'POST', body: JSON.stringify(body) }),
  update: (id, body) => request(`/drivers/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  remove: (id) => request(`/drivers/${id}`, { method: 'DELETE' }),
}

export const bookingsApi = {
  getAll: async () => (await request('/books')) || [],
  getById: (id) => request(`/books/${id}`),
  create: (vehicleid, { startDate, durationDays }) =>
    request(`/books${buildQuery({ vehicleid })}`, {
      method: 'POST',
      body: JSON.stringify({ startDate, durationDays }),
    }),
  update: (id, { startDate, durationDays }) =>
    request(`/books/${id}`, {
      method: 'PUT',
      body: JSON.stringify({ startDate, durationDays }),
    }),
  cancel: (id) =>
    request(`/books/${id}/cancel`, {
      method: 'POST',
    }),
  remove: (id) => request(`/books/${id}`, { method: 'DELETE' }),
}

export const paymentsApi = {
  getAll: async () => (await request('/payments')) || [],
  getById: (id) => request(`/payments/${id}`),
  createPending: (bookingid) =>
    request(`/payments${buildQuery({ bookingid })}`, {
      method: 'POST',
    }),
  createOrder: (bookingid) =>
    request(`/payments/orders${buildQuery({ bookingid })}`, {
      method: 'POST',
    }),
  verifyRazorpay: (body) =>
    request('/payments/verify', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  refund: (id) =>
    request(`/payments/${id}/refund`, {
      method: 'POST',
    }),
  syncRefund: (id) =>
    request(`/payments/${id}/refund/sync`, {
      method: 'POST',
    }),
  remove: (id) => request(`/payments/${id}`, { method: 'DELETE' }),
}

export const tripsApi = {
  getAll: async () => (await request('/trips')) || [],
  getById: (id) => request(`/trips/${id}`),
  create: (driverid, vehicleid, body) =>
    request(`/trips${buildQuery({ driverid, vehicleid })}`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  update: (id, body) => request(`/trips/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  remove: (id) => request(`/trips/${id}`, { method: 'DELETE' }),
}

export const feedbackApi = {
  getAll: async () => (await request('/feedbacks')) || [],
  getById: (id) => request(`/feedbacks/${id}`),
  create: (bookingid, tripid, body) =>
    request(`/feedbacks${buildQuery({ bookingid, tripid })}`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  update: (id, body) => request(`/feedbacks/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  remove: (id) => request(`/feedbacks/${id}`, { method: 'DELETE' }),
}
