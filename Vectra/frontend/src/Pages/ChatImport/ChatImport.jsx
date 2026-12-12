import React, { useMemo, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Bot, CheckCircle2, Gem, Link2, LoaderCircle, Sparkles } from 'lucide-react'
import { API_BASE } from '../../config'
import { getCsrfHeaders } from '../../lib/csrf'
import ChatManager from '../Chat/Components/ChatManager'

const providerFromUrl = (value) => {
  if (!value.trim()) return null
  try {
    const url = new URL(value.trim())
    const path = url.pathname
    if (url.protocol !== 'https:') return 'invalid'
    if (url.hostname === 'chatgpt.com' && /^\/share\/[a-f\d-]+\/?$/i.test(path)) return 'CHATGPT'
    if (url.hostname === 'claude.ai' && /^\/share\/[a-f\d-]+\/?$/i.test(path)) return 'CLAUDE'
    if ((url.hostname === 'gemini.google.com' && /^\/share\/[\w-]+\/?$/.test(path)) || (url.hostname === 'share.gemini.google' && /^\/[\w-]+\/?$/.test(path)) || (url.hostname === 'g.co' && /^\/gemini\/share\/[\w-]+\/?$/.test(path))) return 'GEMINI'
    return 'invalid'
  } catch {
    return 'invalid'
  }
}

const providers = [
  { id: 'CHATGPT', name: 'ChatGPT', icon: Bot, detail: 'Public share links' },
  { id: 'CLAUDE', name: 'Claude', icon: Sparkles, detail: 'Public share links' },
  { id: 'GEMINI', name: 'Gemini', icon: Gem, detail: 'Public share links' },
]

const ChatImport = () => {
  const navigate = useNavigate()
  const [shareUrl, setShareUrl] = useState('')
  const [pasteText, setPasteText] = useState('')
  const [method, setMethod] = useState('url')
  const [selectedProvider, setSelectedProvider] = useState('CHATGPT')
  const [importing, setImporting] = useState(false)
  const [error, setError] = useState('')
  const [result, setResult] = useState(null)
  const submitting = useRef(false)

  const detectedProvider = useMemo(() => providerFromUrl(shareUrl), [shareUrl])
  const provider = detectedProvider && detectedProvider !== 'invalid' ? detectedProvider : selectedProvider
  const validUrl = detectedProvider && detectedProvider !== 'invalid'

  const submit = async (event) => {
    event.preventDefault()
    if ((method === 'url' ? !validUrl : !pasteText.trim()) || submitting.current) return
    submitting.current = true
    setImporting(true)
    setError('')
    setResult(null)
    try {
      const csrfHeaders = await getCsrfHeaders()
      const response = await fetch(`${API_BASE}${method === 'url' ? '/api/chats/import' : '/api/chats/import/text'}`, {
        method: 'POST',
        credentials: 'include',
        headers: { 'Content-Type': 'application/json', ...csrfHeaders },
        body: JSON.stringify(method === 'url' ? { shareUrl: shareUrl.trim() } : { text: pasteText }),
      })
      const data = await response.json().catch(() => ({}))
      if (!response.ok) throw new Error(data.detail || data.message || data.error || 'Could not import this conversation.')
      setResult(data)
    } catch (requestError) {
      setError(requestError.message || 'Could not import this conversation.')
    } finally {
      submitting.current = false
      setImporting(false)
    }
  }

  const openConversation = () => {
    if (!result?.conversationId) return
    navigate('/chat', {
      state: {
        conversation: {
          id: result.conversationId,
          title: result.title || 'Imported conversation',
          subtitle: `${result.messageCount ?? 0} messages`,
          persisted: true,
        },
      },
    })
  }

  return (
    <div className="flex h-screen w-full overflow-hidden bg-black text-white">
      <aside className="h-full w-[300px] shrink-0 border-r border-white/[0.08]">
        <ChatManager
          className="h-full w-full"
          activeView="import"
          onNewConversation={() => navigate('/chat')}
          onSelectConversation={(conversation) => navigate('/chat', { state: { conversation } })}
          onOpenLibrary={() => navigate('/chat', { state: { view: 'library' } })}
          onOpenConversations={() => navigate('/chat')}
          onOpenImageGeneration={() => navigate('/chat', { state: { view: 'image-generation' } })}
          onOpenImport={() => navigate('/chat/import')}
        />
      </aside>

      <main className="min-w-0 flex-1 overflow-y-auto bg-[#050505]">
        <div className="mx-auto flex min-h-full w-full max-w-4xl flex-col px-6 py-10 sm:px-10 lg:py-16">
          <header className="border-b border-white/[0.08] pb-8">
            <div className="mb-4 flex h-10 w-10 items-center justify-center rounded-xl border border-white/[0.12] bg-white/[0.04] text-white/80"><Link2 size={18} /></div>
            <p className="text-[10px] font-semibold uppercase tracking-[0.18em] text-white/35">Workspace tools</p>
            <h1 className="mt-2 text-3xl font-medium tracking-tight text-white sm:text-4xl">Chat Import</h1>
            <p className="mt-3 max-w-xl text-sm leading-relaxed text-white/45">Bring your conversations from other AI platforms into Vectra.</p>
          </header>

          <section className="mt-8 rounded-xl border border-white/[0.1] bg-white/[0.025] p-5 sm:p-7">
            <div className="flex items-center justify-between gap-4"><div><h2 className="text-sm font-medium text-white/90">Choose a source</h2><p className="mt-1 text-xs text-white/40">Your link is detected automatically.</p></div><span className="text-[10px] uppercase tracking-[0.14em] text-white/30">Public links only</span></div>
            <div className="mt-5 grid gap-3 sm:grid-cols-3">
              {providers.map(({ id, name, icon: Icon, detail, unavailable }) => {
                const active = provider === id
                return <button key={id} type="button" onClick={() => setSelectedProvider(id)} className={`flex items-center gap-3 rounded-lg border px-4 py-3 text-left transition ${active ? 'border-white/30 bg-white/[0.1] text-white' : 'border-white/[0.08] bg-black/20 text-white/60 hover:border-white/[0.18] hover:bg-white/[0.05]'}`}>
                  <Icon size={17} className={active ? 'text-white' : 'text-white/40'} /><span className="min-w-0"><span className="block text-xs font-medium">{name}</span><span className="mt-0.5 block text-[10px] text-white/35">{detail}</span></span>{unavailable && <span className="ml-auto text-[9px] text-white/30">Soon</span>}
                </button>
              })}
            </div>
          </section>

          <section className="mt-4 rounded-xl border border-white/[0.1] bg-white/[0.025] p-5 sm:p-7">
            <div className="flex gap-2 border-b border-white/[0.08] pb-4">
              <button type="button" onClick={() => setMethod('url')} className={`rounded-md px-3 py-2 text-xs ${method === 'url' ? 'bg-white text-black' : 'text-white/55'}`}>Public link</button>
              <button type="button" onClick={() => setMethod('paste')} className={`rounded-md px-3 py-2 text-xs ${method === 'paste' ? 'bg-white text-black' : 'text-white/55'}`}>Paste text</button>
            </div>
            {method === 'paste' ? <form onSubmit={submit} className="mt-5"><label className="text-[11px] font-medium text-white/55" htmlFor="paste-text">Conversation text</label><p className="mt-1 text-xs text-white/40">Use User: and Assistant: labels. Continuation lines are preserved.</p><textarea id="paste-text" value={pasteText} maxLength={2 * 1024 * 1024} onChange={(event) => { setPasteText(event.target.value); setError(''); setResult(null) }} rows={12} placeholder={'User: How does DNS work?\n\nAssistant: DNS translates domain names...'} className="mt-2 w-full rounded-lg border border-white/[0.12] bg-black px-4 py-3 text-sm text-white outline-none placeholder:text-white/25 focus:border-white/35" /><div className="mt-2 flex items-center justify-between text-xs text-white/35"><span>{pasteText.length.toLocaleString()} / 2,097,152 characters</span><button type="button" onClick={() => setPasteText('')} className="text-white/55 hover:text-white">Clear</button></div><button type="submit" disabled={!pasteText.trim() || importing} className="mt-4 inline-flex items-center gap-2 rounded-lg bg-white px-5 py-3 text-xs font-semibold text-black disabled:opacity-35">{importing ? 'Importing…' : 'Import pasted conversation'}</button></form> : null}
          </section>

          <section className="mt-4 rounded-xl border border-white/[0.1] bg-white/[0.025] p-5 sm:p-7">
            <h2 className="text-sm font-medium text-white/90">Public conversation URL</h2>
            <p className="mt-1 text-xs text-white/40">No API key, provider account, or model is required.</p>
            <form onSubmit={submit} className="mt-5">
              <label className="text-[11px] font-medium text-white/55" htmlFor="share-url">Share URL</label>
              <div className="mt-2 flex flex-col gap-3 sm:flex-row">
                <input id="share-url" type="url" value={shareUrl} onChange={(event) => { setShareUrl(event.target.value); setError(''); setResult(null) }} placeholder="Paste your public conversation link..." className="min-w-0 flex-1 rounded-lg border border-white/[0.12] bg-black px-4 py-3 text-sm text-white outline-none placeholder:text-white/25 focus:border-white/35" />
                <button type="submit" disabled={!validUrl || importing} className="inline-flex items-center justify-center gap-2 rounded-lg bg-white px-5 py-3 text-xs font-semibold text-black transition hover:bg-white/85 disabled:cursor-not-allowed disabled:opacity-35">
                  {importing ? <LoaderCircle size={15} className="animate-spin" /> : <Link2 size={15} />}{importing ? 'Importing conversation…' : 'Import Conversation'}
                </button>
              </div>
              <div className="mt-3 flex min-h-5 items-center gap-2 text-xs">
                {shareUrl && !validUrl && <span className="text-red-300">Enter a supported ChatGPT, Claude, or Gemini public share URL.</span>}
                {validUrl && <><CheckCircle2 size={14} className="text-emerald-300" /><span className="text-emerald-200/80">Detected source: {provider === 'CHATGPT' ? 'ChatGPT' : provider === 'CLAUDE' ? 'Claude' : 'Gemini'}</span></>}
              </div>
            </form>
          </section>

          {error && <div className="mt-4 rounded-xl border border-red-400/20 bg-red-500/[0.08] px-5 py-4 text-sm text-red-200">{error}</div>}

          {result && <section className="mt-4 rounded-xl border border-emerald-400/20 bg-emerald-400/[0.06] p-5 sm:p-7"><div className="flex items-start gap-3"><CheckCircle2 className="mt-0.5 shrink-0 text-emerald-300" size={19} /><div className="min-w-0"><p className="text-sm font-medium text-emerald-100">Conversation imported</p><h2 className="mt-2 truncate text-lg font-medium text-white">{result.title || 'Imported conversation'}</h2><p className="mt-1 text-xs text-emerald-100/60">{result.provider} · {result.messageCount ?? 0} messages</p><button type="button" onClick={openConversation} className="mt-5 inline-flex items-center gap-2 rounded-lg border border-emerald-200/30 bg-white/[0.06] px-4 py-2.5 text-xs font-medium text-white transition hover:bg-white/[0.12]">Open conversation <span>→</span></button></div></div></section>}
        </div>
      </main>
    </div>
  )
}

export default ChatImport
