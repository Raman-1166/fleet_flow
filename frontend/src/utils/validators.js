export function validateEmail(value) {
  const trimmed = String(value || '').trim()
  if (!trimmed) return 'Email is required.'
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmed)) {
    return 'Enter a valid email address.'
  }
  return ''
}

export function validateMobile(value) {
  const trimmed = String(value || '').trim()
  if (!trimmed) return 'Mobile number is required.'
  if (!/^\d+$/.test(trimmed)) {
    return 'Mobile number must contain digits only.'
  }
  if (trimmed.length < 7 || trimmed.length > 15) {
    return 'Mobile number should be between 7 and 15 digits.'
  }
  return ''
}

export function validateIntRange(value, label, { min = 1, max = 2147483647 } = {}) {
  const raw = String(value ?? '').trim()
  if (!raw) return `${label} is required.`
  if (!/^-?\d+$/.test(raw)) return `${label} must be a whole number.`
  const num = Number(raw)
  if (num < min) return `${label} must be at least ${min}.`
  if (num > max) return `${label} must be at most ${max}.`
  return ''
}

export function validateDecimalPositive(value, label, { min = 0.01, max = 10000000 } = {}) {
  const raw = String(value ?? '').trim()
  if (!raw) return `${label} is required.`
  if (!/^\d+(\.\d{1,2})?$/.test(raw)) {
    return `${label} must be a valid amount with up to 2 decimal places.`
  }
  const num = Number(raw)
  if (Number.isNaN(num) || num < min) return `${label} must be at least ₹${min}.`
  if (num > max) return `${label} must be at most ₹${max}.`
  return ''
}

export function validateLicenseNumber(value) {
  const trimmed = String(value || '').trim()
  if (!trimmed) return 'License number is required.'
  if (!/^[A-Za-z0-9\- ]{4,32}$/.test(trimmed)) {
    return 'License number must be 4 to 32 alphanumeric characters (dashes/spaces allowed).'
  }
  return ''
}

export function todayIsoDate() {
  const now = new Date()
  const year = now.getFullYear()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

export function formatCurrency(amount) {
  if (amount === null || amount === undefined || Number.isNaN(Number(amount))) return '—'
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: 'INR',
    minimumFractionDigits: 0,
    maximumFractionDigits: 2,
  }).format(Number(amount))
}
