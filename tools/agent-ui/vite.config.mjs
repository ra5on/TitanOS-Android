import { svelte } from '@sveltejs/vite-plugin-svelte'
import { resolve } from 'node:path'

const adapter = resolve('adapter.svelte.ts')
const hooks = {
    name: 'android-host',
    enforce: 'pre',
    transform(code, file) {
        if (file.endsWith("/lib/api.ts"))
            return code.replace("host?.body.append(link)", "(host ?? document).body.append(link)").replace("if (host) link.remove()", "link.remove()")
        if (file.endsWith('/lib/embedded.ts'))
            return code + '\nexport function visibility(hidden) { parked = hidden; document.dispatchEvent(new Event(PAGE_VISIBILITY)) }'
        if (file.endsWith('/personal-agent/SourcePreview.svelte'))
            return code.replace("url = objectURL + '#page=' + page;", "await window.showPdf(objectURL, page); onclose();")
        if (file.endsWith('/personal-agent/notices.ts'))
            return code.replaceAll('Item(KEY', 'Item(KEY + window.accountKey')
        if (file.endsWith('/components/PushDevices.svelte'))
            return code.replace("t(window.isSecureContext ? 'push.unsupported' : 'push.needsHttps')",
                "document.documentElement.lang === 'de' ? 'Mitteilungen für dieses Gerät richtest du in der TitanOS-App unter Konto ein.' : 'Set up notifications for this device in the TitanOS app under Account.'")
        if (!file.endsWith('/personal-agent/Workspace.svelte')) {
            if (file.includes('/personal-agent/') && file.endsWith('.svelte'))
                return code.replace(/(\.toLocale(?:Time|Date)?String\()(undefined|(?=\)))/g, '$1document.documentElement.lang')
            return
        }
        return code.replace('reduced = media.matches', 'reduced = media.matches || window.androidCalm')
            .replace('(snapshot?.chats ?? []).toReversed()', '(snapshot?.chats ?? []).toReversed().sort((a,b) => (Date.parse(b.created)||0) - (Date.parse(a.created)||0))')
            .replace('</script>', `
    export function androidInput(link, initial) {
        if(initial.settings || initial.ask || link) advanced = true;
        if (initial.settings) show('settings');
        else if (initial.ask) {
            show('chat'); chatId = ''; clearContext(); prompt = initial.ask.text;
            if (initial.ask.voice) sheet = 'voice';
        }
        lastContext = '';
        page.url = new URL('/agent' + link, location.origin);
    }
    export function androidBack() {
        if(!advanced){const child=document.querySelector(".kyframe")?.contentDocument;if(child?.querySelector("dialog[open]")){child.defaultView.postMessage({kyce:true,back:true},location.origin);return true}}
        const modal = [...document.querySelectorAll('dialog[open]')].at(-1);
        if (modal) {
            if (modal.dispatchEvent(new Event('cancel', {cancelable:true}))) modal.close();
            return true;
        }
        const dialogs = document.querySelectorAll('[aria-modal="true"]');
        if (dialogs.length) {
            dialogs[dialogs.length-1].dispatchEvent(new KeyboardEvent('keydown', { key:'Escape', bubbles:true }));
        } else if (openedSource) openedSource = null;
        else if (sheet) sheet = '';
        else if (detailId) detailId = '';
        else if (tab !== 'chat' && !window.androidSettings) show('chat');
        else return false;
        return true;
    }
    export function androidMotion(disabled) {
        reduced = disabled || matchMedia('(prefers-reduced-motion: reduce)').matches;
    }
</script>`)
    }
}
export default {
    plugins: [hooks, svelte({ configFile: false })],
    resolve: { alias: [
        { find: /^(?:#lib\/|\.\.\/)(?:session\.svelte|agent\/open|desktop\/(?:mode\.svelte|programs\.svelte))\.ts$/, replacement: adapter },
        { find: /^\$app\/(?:state|navigation|environment)$/, replacement: adapter }
    ] },
    define: { 'process.env.NODE_ENV': '"production"' },
    build: {
        target: 'chrome120',
        lib: { entry: 'entry.mjs', name: 'Agent', formats: ['iife'], fileName: () => 'agent.js', cssFileName: 'agent' },
        rolldownOptions: { output: { codeSplitting: false } },
        license: { fileName: 'agent.licenses.txt' }
    }
}
