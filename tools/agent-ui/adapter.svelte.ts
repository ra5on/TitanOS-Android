export const session = $state({ data: null })
export const page = $state({ url: new URL(location.href) })
export const browser = true
export const inWindow = false
export const windowView = () => true
export function openProgram(_, opts) { return goto(opts.href) }
export function openInProgram(path) { return goto(path) }
export async function goto(path) {
    const url = new URL(path, location.href)
    if (url.origin !== location.origin) return
    if (url.pathname === '/agent') page.url = url
    else await window.nativeCall('navigate', { path: url.pathname + url.search + url.hash })
}
export const phoneView = () => window.innerWidth < 710
export const mode = { desktop: false }
