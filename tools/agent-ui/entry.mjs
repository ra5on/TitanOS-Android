import './src/app.css'
import { mount, tick } from 'svelte'
import Workspace from './src/lib/personal-agent/Workspace.svelte'
import { session, page } from './adapter.svelte.ts'
import { visibility } from './src/lib/embedded.ts'
import { setLocale, loadLocale } from './src/lib/i18n/index.svelte.ts'

const waiting = new Map()
let sequence = 0
const call = window.nativeCall = (op, args = {}, signal) => new Promise((resolve, reject) => {
    signal?.throwIfAborted()
    const id = ++sequence
    const cancel = () => {
        waiting.delete(id)
        AgentHost.postMessage(JSON.stringify({ op: 'cancel', id }))
        reject(signal.reason)
    }
    waiting.set(id, m => {
        signal?.removeEventListener('abort', cancel)
        if (m.error) reject(new TypeError('Network error'))
        else resolve(m.result)
    })
    signal?.addEventListener('abort', cancel, { once: true })
    AgentHost.postMessage(JSON.stringify({ id, op, ...args }))
})
AgentHost.onmessage = e => {
    const m = JSON.parse(e.data)
    waiting.get(m.id)?.(m)
    waiting.delete(m.id)
}

function base64(blob) {
    if (blob.size > 20 * 1024 * 1024) throw new Error('File too large')
    return new Promise((resolve, reject) => {
        const reader = new FileReader()
        reader.onerror = () => reject(reader.error)
        reader.onload = () => resolve(reader.result.split(',')[1])
        reader.readAsDataURL(blob)
    })
}
const fetchBlob = window.fetch.bind(window)
window.fetch = async (input, init) => {
    const request = new Request(input, init)
    const url = new URL(request.url)
    if (url.protocol === 'blob:') return fetchBlob(request)
    if (url.origin !== location.origin || !url.pathname.startsWith('/api/v1/')) throw new TypeError()
    const headers = request.headers
    const result = await call('api', {
        path: url.pathname + url.search, method: request.method,
        mime: headers.get('Content-Type')?.split(';')[0] || '',
        record: headers.get('X-TitanOS-Use-Recording') === 'yes',
        play: headers.get('X-TitanOS-Play-Reply') === 'yes',
        body: request.body ? await base64(await request.blob()) : ''
    }, request.signal)
    const raw = atob(result.body)
    const bytes = new Uint8Array(raw.length)
    for (let i = 0; i < raw.length; i++) bytes[i] = raw.charCodeAt(i)
    return new Response(raw.length ? bytes : null, {status: result.status, headers: result.headers})
}
window.showPdf = async (url, page) => {
    const response = await fetch(url)
    if (!response.ok) throw new Error()
    return call('pdf', { body: await base64(await response.blob()), page })
}
window.open = href => {
    const url = new URL(href, location.origin)
    if (url.origin === location.origin && url.pathname.startsWith('/api/v1/'))
        window.showPdf(url.href, Number(url.hash.slice(6)) || 1).catch(() => call('error'))
    return null
}
document.addEventListener('click', async event => {
    const a = event.target.closest?.('a[download]')
    if (!a || !a.href.startsWith('blob:')) return
    event.preventDefault()
    try {
        await call('export', { name: a.download, body: await base64(await (await fetchBlob(a.href)).blob()) })
    } catch { call('error') }
}, true)

async function boot() {
    const config = await call('boot')
    window.accountKey = config.account
    session.data = { user: config.user }
    document.documentElement.lang = config.locale
    document.documentElement.classList.toggle('light', !config.dark)
    await loadLocale(config.locale)
    setLocale(config.locale)
    const app = mount(Workspace, { target: document.querySelector('main') })
    window.androidState = (hidden, calm) => {
        window.androidCalm = calm
        document.documentElement.classList.toggle('calm', calm)
        app.androidMotion(calm)
        visibility(hidden)
        if (hidden) window.dispatchEvent(new Event('pagehide'))
    }
    window.androidBack = () => app.androidBack()
    window.androidInput = config => {
        window.androidSettings = config.settings
        app.androidInput(config.link, config)
    }
    await tick()
    await call('ready')
}
boot().catch(() => call('failed'))
