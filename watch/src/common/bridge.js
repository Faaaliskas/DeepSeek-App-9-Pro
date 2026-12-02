import fetch from '@system.fetch'
import interconnect from '@system.interconnect'
import device from '@system.device'
import storage from '@system.storage'

const BASE_URL = 'http://127.0.0.1:18766'
const CACHE_KEY = 'ds_state_cache'

let fetchInFlight = false
let lastFetchTime = 0
let lastRawState = ''
let icClient = null
let deviceSent = false

export function initInterconnect(onUpdate) {
  if (icClient) return
  try {
    icClient = interconnect.instance()
    icClient.onmessage = (res) => {
      if (res && res.data) {
        try {
          const parsed = typeof res.data === 'string' ? JSON.parse(res.data) : res.data
          if (onUpdate) onUpdate(parsed)
        } catch (e) {
          console.error('ic parse error', e)
        }
      }
    }
  } catch (e) {
    console.error('interconnect init error', e)
  }
}

export function reportDeviceInfo() {
  if (deviceSent) return
  deviceSent = true
  try {
    device.getInfo({
      success: (info) => {
        const model = (info && (info.model || info.product || info.brand)) || 'Mi Band 9 Pro'
        sendCommand({ action: 'DEVICE_INFO', model: String(model) })
      },
      fail: () => {
        deviceSent = false
      }
    })
  } catch (e) {
    deviceSent = false
  }
}

export function loadCachedState(cb) {
  storage.get({
    key: CACHE_KEY,
    default: '',
    success: (val) => {
      if (val) {
        try {
          cb(JSON.parse(val))
          return
        } catch (e) {
          console.error('cache parse err', e)
        }
      }
      cb(null)
    },
    fail: () => cb(null)
  })
}

function saveCachedState(raw) {
  storage.set({
    key: CACHE_KEY,
    value: raw,
    fail: () => {}
  })
}

export function fetchState(onSuccess, onFail) {
  const now = Date.now()
  if (fetchInFlight && now - lastFetchTime < 4000) return
  fetchInFlight = true
  lastFetchTime = now

  fetch.fetch({
    url: `${BASE_URL}/state`,
    method: 'GET',
    responseType: 'text',
    success: (res) => {
      fetchInFlight = false
      if (res && res.data) {
        const raw = typeof res.data === 'string' ? res.data : JSON.stringify(res.data)
        if (raw !== lastRawState) {
          lastRawState = raw
          saveCachedState(raw)
        }
        try {
          onSuccess(JSON.parse(raw))
        } catch (e) {
          console.error('state json error', e)
          if (onFail) onFail()
        }
      } else if (onFail) {
        onFail()
      }
    },
    fail: (data, code) => {
      fetchInFlight = false
      console.error('fetchState fail', code)
      if (onFail) onFail(code)
    }
  })
}

export function sendCommand(payload, onSuccess, onFail) {
  fetch.fetch({
    url: `${BASE_URL}/cmd`,
    method: 'POST',
    data: JSON.stringify(payload),
    header: { 'Content-Type': 'application/json' },
    responseType: 'text',
    success: (res) => {
      if (res && res.data) {
        try {
          const raw = typeof res.data === 'string' ? res.data : JSON.stringify(res.data)
          lastRawState = raw
          saveCachedState(raw)
          if (onSuccess) onSuccess(JSON.parse(raw))
        } catch (e) {
          console.error('cmd parse error', e)
          if (onFail) onFail()
        }
      } else if (onSuccess) {
        onSuccess(null)
      }
    },
    fail: (data, code) => {
      console.error('sendCommand fail', code)
      if (onFail) onFail(code)
    }
  })

  if (icClient) {
    try {
      icClient.send({
        data: payload,
        success: () => {},
        fail: () => {}
      })
    } catch (e) {
      console.error('ic send err', e)
    }
  }
}

export function resetStateCache() {
  lastRawState = ''
}
