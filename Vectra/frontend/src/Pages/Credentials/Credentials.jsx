
import React, { useCallback, useEffect, useRef, useState } from 'react'
import { API_BASE } from '../../config'
import { getCsrfHeaders } from '../../lib/csrf'
import {
  Key,
  Plus,
  AlertCircle,
  CheckCircle,
  Loader2,
  ChevronDown,
  Trash2,
  ShieldCheck,
  ArrowLeft,
  ExternalLink,
  LockKeyhole,
  X,
} from 'lucide-react'
import { useAuth } from '../../context/AuthContext'
import { Link } from 'react-router-dom'

const PROVIDERS = [
  {
    id: 'openai',
    label: 'OpenAI',
    description: 'GPT models and multimodal AI',
    placeholder: 'sk-...',
  },
  {
    id: 'gemini',
    label: 'Google Gemini',
    description: 'Gemini Pro, Flash and more',
    placeholder: 'AIza...',
  },
  {
    id: 'anthropic',
    label: 'Anthropic',
    description: 'Claude models and reasoning',
    placeholder: 'sk-ant-...',
  },
  {
    id: 'groq',
    label: 'Groq',
    description: 'Fast inference for open models',
    placeholder: 'gsk_...',
  },
]

const ProviderDot = ({ name }) => {
  const colors = {
    openai: 'bg-emerald-400',
    gemini: 'bg-blue-400',
    anthropic: 'bg-orange-400',
    groq: 'bg-purple-400',
  }

  const key = name?.toLowerCase() || ''
  const matched = Object.keys(colors).find((item) => key.includes(item))

  return (
    <span
      className={`inline-block h-2 w-2 shrink-0 rounded-full ${
        colors[matched] || 'bg-white/40'
      }`}
    />
  )
}

const StatusMessage = ({ type, children, onClose }) => {
  const success = type === 'success'

  return (
    <div
      className={`mb-4 flex items-start gap-3 rounded-xl border px-4 py-3 text-sm ${
        success
          ? 'border-emerald-500/20 bg-emerald-500/[0.07] text-emerald-300'
          : 'border-red-500/20 bg-red-500/[0.07] text-red-400'
      }`}
    >
      {success ? (
        <CheckCircle size={16} className="mt-0.5 shrink-0" />
      ) : (
        <AlertCircle size={16} className="mt-0.5 shrink-0" />
      )}

      <span className="min-w-0 flex-1">{children}</span>

      {onClose && (
        <button
          type="button"
          onClick={onClose}
          className="shrink-0 opacity-50 transition hover:opacity-100"
        >
          <X size={15} />
        </button>
      )}
    </div>
  )
}

const describeCredentialFailure = (message) => {
  const detail = String(message || '').trim()
  const normalized = detail.toLowerCase()

  if (normalized.includes('quota') || normalized.includes('rate limit')) {
    return `Key check failed: the provider reported no quota or a rate limit. ${detail}`
  }
  if (normalized.includes('model') && (normalized.includes('available') || normalized.includes('access'))) {
    return `Key check failed: the selected model is not available for this provider or free tier. ${detail}`
  }
  if (normalized.includes('invalid') || normalized.includes('unauthorized') || normalized.includes('401')) {
    return `Key check failed: the API key was rejected as invalid. ${detail}`
  }
  return `Key check failed: ${detail || 'the provider could not verify this key. Check that the key is valid, has quota, and can access at least one available model.'}`
}

const Credentials = () => {
  const [credentials, setCredentials] = useState([])
  const [loading, setLoading] = useState(true)
  const [fetchError, setFetchError] = useState('')

  // Add form state
  const [formOpen, setFormOpen] = useState(true)
  const [provider, setProvider] = useState('')
  const [apiKey, setApiKey] = useState('')
  const apiKeyInputRef = useRef(null)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')
  const [submitSuccess, setSubmitSuccess] = useState('')
  const [deletingId, setDeletingId] = useState('')

  const { refetch } = useAuth()

  const selectedProvider = PROVIDERS.find((item) => item.id === provider)

  const selectProviderForForm = (providerId) => {
    setProvider(providerId)
    setFormOpen(true)
    setSubmitError('')
    setSubmitSuccess('')
    window.requestAnimationFrame(() => apiKeyInputRef.current?.focus())
  }

  // Load credentials
  const loadCredentials = useCallback(async () => {
    setLoading(true)
    setFetchError('')

    try {
      const response = await fetch(`${API_BASE}/api/credentials`, {
        credentials: 'include',
      })

      const data = await response.json()

      if (!response.ok) {
        throw new Error(
          data.message || data.error || 'Failed to load credentials.',
        )
      }

      setCredentials(Array.isArray(data) ? data : [])
    } catch (err) {
      setFetchError(err.message || 'Could not connect to backend.')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    loadCredentials()
  }, [loadCredentials])

  // Add credential
  const handleAddCredential = async (event) => {
    event.preventDefault()

    if (!provider.trim() || !apiKey.trim()) {
      setSubmitError('Provider and API key are required.')
      return
    }

    setSubmitting(true)
    setSubmitError('')
    setSubmitSuccess('')

    try {
      const csrfHeaders = await getCsrfHeaders()

      const response = await fetch(`${API_BASE}/api/credentials`, {
        method: 'POST',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          ...csrfHeaders,
        },
        body: JSON.stringify({
          provider_name: provider.trim(),
          API: apiKey.trim(),
        }),
      })

      const data = await response.json()

      if (!response.ok) {
        throw new Error(
          data.message || data.error || 'Failed to add credential.',
        )
      }

      // Registration stores the encrypted key; probing models gives the user
      // immediate feedback that the provider can actually use it.
      const modelResponse = await fetch(
        `${API_BASE}/api/credentials/${encodeURIComponent(data.id)}/models`,
        { credentials: 'include' },
      )
      const modelData = await modelResponse.json().catch(() => ({}))
      if (!modelResponse.ok) {
        throw new Error(modelData.message || modelData.error || 'The provider rejected the key while checking model access.')
      }
      if (!Array.isArray(modelData) || modelData.length === 0) {
        throw new Error('No models are available for this key. Check quota and free-tier model access.')
      }

      setSubmitSuccess(
        `${data.providerName || selectedProvider?.label || provider} key verified and connected.`,
      )

      setProvider('')
      setApiKey('')
      setFormOpen(true)

      await loadCredentials()
    } catch (err) {
      setSubmitError(describeCredentialFailure(err.message || 'Could not add credential.'))
    } finally {
      setSubmitting(false)
    }
  }

  // Delete credential
  const handleDeleteCredential = async (credential) => {
    if (!credential?.id || deletingId) return

    const confirmed = window.confirm(
      `Delete the ${credential.providerName} credential? This cannot be undone.`,
    )

    if (!confirmed) return

    setDeletingId(credential.id)
    setSubmitError('')
    setSubmitSuccess('')

    try {
      const csrfHeaders = await getCsrfHeaders()

      const response = await fetch(
        `${API_BASE}/api/credentials/${encodeURIComponent(credential.id)}`,
        {
          method: 'DELETE',
          credentials: 'include',
          headers: csrfHeaders,
        },
      )

      if (response.status === 401 || response.status === 403) {
        await refetch()
        throw new Error(
          'Your session has expired or this action is not authorized. Please sign in again.',
        )
      }

      if (!response.ok) {
        const data = await response.json().catch(() => ({}))

        throw new Error(
          data.message || data.error || 'Failed to delete credential.',
        )
      }

      setCredentials((current) =>
        current.filter((item) => item.id !== credential.id),
      )

      setSubmitSuccess(`${credential.providerName} credential deleted.`)
    } catch (err) {
      setSubmitError(err.message || 'Could not delete credential.')
    } finally {
      setDeletingId('')
    }
  }

  const openForm = () => {
    setFormOpen(true)
    setSubmitError('')
    setSubmitSuccess('')
  }

  const closeForm = () => {
    if (submitting) return

    setFormOpen(false)
    setProvider('')
    setApiKey('')
    setSubmitError('')
  }

  return (
    <div className="min-h-screen bg-black text-white">

      {/* TOP NAVIGATION */}
      <header className="sticky top-0 z-20 flex h-[72px] items-center justify-between border-b border-white/[0.08] bg-black/90 px-6 backdrop-blur-xl sm:px-10">
        <Link
          to="/chat"
          className="text-lg font-semibold tracking-[0.16em] text-white"
        >
          VECTRA
        </Link>

        <Link
          to="/chat"
          className="flex items-center gap-2 rounded-lg border border-white/[0.08] bg-white/[0.025] px-3.5 py-2 text-xs text-white/55 transition hover:border-white/20 hover:bg-white/[0.06] hover:text-white"
        >
          <ArrowLeft size={14} />
          Back to workspace
        </Link>
      </header>

      {/* MAIN CONTENT */}
      <main className="w-full px-5 py-12 sm:px-8 lg:px-12 lg:py-16">

        {/* PAGE HEADER */}
        <div className="mb-10 flex flex-col gap-6 sm:flex-row sm:items-end sm:justify-between">
          <div>
            <p className="text-[10px] font-semibold uppercase tracking-[0.2em] text-white/30">
              Workspace settings
            </p>

            <h1 className="mt-3 text-3xl font-medium tracking-[-0.045em] text-white sm:text-4xl">
              Your API keys.
            </h1>

            <p className="mt-3 max-w-md text-sm leading-6 text-white/60">
              Connect your AI providers and bring your own models into Vectra.
              Keys are stored encrypted, and you can delete them anytime.
            </p>
          </div>

        </div>

        {/* SUCCESS / ERROR MESSAGES */}
        {submitSuccess && (
          <StatusMessage
            type="success"
            onClose={() => setSubmitSuccess('')}
          >
            {submitSuccess}
          </StatusMessage>
        )}

        {submitError && !formOpen && (
          <StatusMessage
            type="error"
            onClose={() => setSubmitError('')}
          >
            {submitError}
          </StatusMessage>
        )}

        <div className="grid gap-6 lg:grid-cols-2 lg:items-stretch">
        <div className="flex h-full flex-col space-y-6 lg:col-start-2 lg:row-start-1">
        {/* SECURITY OVERVIEW */}
          <section className={`h-full rounded-2xl border border-white/[0.1] bg-[#090909] p-6 ${credentials.length ? 'opacity-90' : ''}`}>
          <p className="text-[10px] font-semibold uppercase tracking-[0.18em] text-white/30">Need a key?</p>
          <h2 className="mt-2 text-xl font-medium text-white/90">Don't have an API key yet?</h2>
          <p className="mt-2 max-w-2xl text-sm leading-6 text-white/60">Create a provider key, then connect it here to use your own models in Vectra. Keys are encrypted at rest and can be removed whenever you want.</p>
          <div className="mt-5 grid gap-3 sm:grid-cols-2">
            {[
              {
                id: 'gemini',
                name: 'Google Gemini',
                site: 'Google AI Studio',
                url: 'https://aistudio.google.com/',
                steps: ['Sign in with an adult Google account (18+).', 'Open API keys, choose a Cloud project, and select Create API key.', 'Copy the key once, then return here and connect it.'],
                note: 'Free-tier prompts may be used by Google to improve its products. Do not paste sensitive or confidential information.',
              },
              {
                id: 'groq',
                name: 'Groq',
                site: 'GroqCloud',
                url: 'https://console.groq.com/keys',
                steps: ['Sign in to GroqCloud and open API Keys.', 'Select Create API key, name it, and confirm the permissions.', 'Copy the key immediately—Groq shows it only once—then connect it here.'],
                note: 'Key not working? Check that it was copied completely, has not been revoked, and that your selected model is available to your account.',
              },
            ].map((item) => (
              <div key={item.id} className="rounded-xl border border-white/[0.1] bg-white/[0.025] p-4">
                <div className="flex items-center justify-between gap-2">
                  <h3 className="text-sm font-medium text-white/90">{item.name}</h3>
                  <span className="text-[10px] text-emerald-300/80">Free tier*</span>
                </div>
                <ol className="mt-3 space-y-2 text-xs leading-5 text-white/65">
                  {item.steps.map((step, index) => <li key={step} className="flex gap-2"><span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full border border-white/20 text-[10px] text-white/70">{index + 1}</span><span>{step}</span></li>)}
                </ol>
                <p className="mt-3 text-xs leading-5 text-amber-100/70">{item.note}</p>
                <div className="mt-4 flex flex-wrap items-center gap-3">
                  <a href={item.url} target="_blank" rel="noreferrer" className="text-xs text-white/75 underline decoration-white/30 underline-offset-4 hover:text-white">Open {item.site}</a>
                  <button type="button" onClick={() => selectProviderForForm(item.id)} className="rounded-lg border border-white/[0.16] px-3 py-2 text-xs text-white/85 hover:bg-white/[0.08]">Add {item.name} key</button>
                </div>
              </div>
            ))}
          </div>
          <p className="mt-4 text-xs leading-5 text-white/55">*Free access is subject to provider quotas, rate limits, and model availability. A key not working? Re-copy it, check quota and account access, then try again. Vectra does not provide API credits.</p>
        </section>

        </div>

        {/* ADD CREDENTIAL FORM */}
        {formOpen && (
          <section className="mb-0 h-full overflow-hidden rounded-2xl border border-white/[0.1] bg-[#090909] lg:col-start-1 lg:row-start-1">
            <div className="border-b border-white/[0.07] px-6 py-5">
              <p className="text-[10px] font-semibold uppercase tracking-[0.18em] text-white/30">
                New connection
              </p>

              <h2 className="mt-2 text-lg font-medium text-white/90">
                Add an API credential
              </h2>

              <p className="mt-1 text-xs text-white/35">
                Choose a provider and enter your API key.
              </p>
            </div>

            <form onSubmit={handleAddCredential} className="p-6">

              {/* PROVIDER SELECT */}
              <div className="mb-5">
                <label
                  htmlFor="provider-select"
                  className="mb-2 block text-xs font-medium text-white/55"
                >
                  AI provider
                </label>

                <div className="relative">
                  <select
                    id="provider-select"
                    value={provider}
                    onChange={(event) => setProvider(event.target.value)}
                    required
                    className="w-full appearance-none rounded-lg border border-white/[0.09] bg-white/[0.035] px-4 py-3 pr-10 text-sm text-white outline-none transition focus:border-white/30"
                  >
                    <option value="" className="bg-[#111111]">
                      Select a provider
                    </option>

                    {PROVIDERS.map((item) => (
                      <option
                        key={item.id}
                        value={item.id}
                        className="bg-[#111111]"
                      >
                        {item.label}
                      </option>
                    ))}
                  </select>

                  <ChevronDown
                    size={15}
                    className="pointer-events-none absolute right-4 top-1/2 -translate-y-1/2 text-white/35"
                  />
                </div>

                {selectedProvider && (
                  <p className="mt-2 text-xs text-white/35">
                    {selectedProvider.description}
                  </p>
                )}
              </div>

              {/* API KEY INPUT */}
              <div className="mb-5">
                <label
                  htmlFor="api-key-input"
                  className="mb-2 block text-xs font-medium text-white/55"
                >
                  API key
                </label>

                <input
                  id="api-key-input"
                  ref={apiKeyInputRef}
                  type="password"
                  value={apiKey}
                  onChange={(event) => setApiKey(event.target.value)}
                  placeholder={
                    selectedProvider?.placeholder || 'Paste your API key...'
                  }
                  required
                  autoComplete="off"
                  className="w-full rounded-lg border border-white/[0.09] bg-white/[0.035] px-4 py-3 text-sm text-white outline-none transition placeholder:text-white/20 focus:border-white/30"
                />

                <div className="mt-2 flex items-start gap-2">
                  <LockKeyhole
                    size={12}
                    className="mt-0.5 shrink-0 text-white/30"
                  />

                  <p className="text-xs leading-5 text-white/60">
                    Your key is transmitted to Vectra and stored encrypted. You can delete it anytime; never paste it into chat messages.
                  </p>
                </div>
              </div>

              {submitError && (
                <StatusMessage
                  type="error"
                  onClose={() => setSubmitError('')}
                >
                  {submitError}
                </StatusMessage>
              )}

              {/* FORM ACTIONS */}
              <div className="flex flex-col-reverse gap-2 border-t border-white/[0.07] pt-5 sm:flex-row sm:justify-end">
                <button
                  type="button"
                  onClick={() => { setProvider(''); setApiKey(''); setSubmitError('') }}
                  disabled={submitting}
                  className="rounded-lg border border-white/[0.09] px-5 py-2.5 text-xs font-medium text-white/55 transition hover:bg-white/[0.05] hover:text-white disabled:opacity-40"
                >
                  Cancel
                </button>

                <button
                  id="submit-credential"
                  type="submit"
                  disabled={submitting}
                  className="flex items-center justify-center gap-2 rounded-lg bg-white px-5 py-2.5 text-xs font-semibold text-black transition hover:bg-white/85 disabled:cursor-not-allowed disabled:opacity-50"
                >
                  {submitting ? (
                    <Loader2 size={14} className="animate-spin" />
                  ) : (
                    <Plus size={14} />
                  )}

                  {submitting ? 'Connecting...' : 'Connect provider'}
                </button>
              </div>
            </form>
            <div className="mx-6 mb-6 rounded-xl border border-white/[0.08] bg-white/[0.02] p-4">
              <p className="text-[10px] font-semibold uppercase tracking-[0.18em] text-white/45">
                What happens when you connect
              </p>
              <div className="mt-4 grid gap-3 sm:grid-cols-3">
                <div>
                  <p className="text-xs font-medium text-white/80">1. Encrypted storage</p>
                  <p className="mt-1 text-xs leading-5 text-white/55">Your key is saved encrypted and masked in this page.</p>
                </div>
                <div>
                  <p className="text-xs font-medium text-white/80">2. Access check</p>
                  <p className="mt-1 text-xs leading-5 text-white/55">Vectra checks whether the provider returns available models.</p>
                </div>
                <div>
                  <p className="text-xs font-medium text-white/80">3. Ready to chat</p>
                  <p className="mt-1 text-xs leading-5 text-white/55">Use the connected key in Chat, then delete it here anytime.</p>
                </div>
              </div>
            </div>
          </section>
        )}
        </div>

        {/* REGISTERED CREDENTIALS */}
        <section>
          <div className="mb-5 flex items-end justify-between gap-3">
            <div>
              <p className="text-[10px] font-semibold uppercase tracking-[0.18em] mt-3 text-white/30">
                Connections
              </p>

              <h2 className="mt-2 text-lg font-medium text-white/90">
                Registered credentials
              </h2>

              <p className="mt-1 text-xs text-white/35">
                Manage your connected AI providers.
              </p>
            </div>

            <button
              type="button"
              onClick={loadCredentials}
              disabled={loading}
              className="rounded-lg border border-white/[0.08] p-2.5 text-white/35 transition hover:bg-white/[0.05] hover:text-white disabled:opacity-40"
              title="Refresh credentials"
            >
              <Loader2
                size={15}
                className={loading ? 'animate-spin' : ''}
              />
            </button>
          </div>

          {fetchError && (
            <StatusMessage type="error">
              {fetchError}
            </StatusMessage>
          )}

          {loading ? (
            <div className="flex flex-col items-center justify-center rounded-2xl border border-white/[0.07] bg-[#090909] py-16">
              <Loader2 size={22} className="animate-spin text-white/35" />
              <p className="mt-3 text-xs text-white/30">
                Loading credentials...
              </p>
            </div>
          ) : credentials.length === 0 ? (
            <div className="flex flex-col items-center rounded-2xl border border-dashed border-white/[0.12] bg-white/[0.015] px-5 py-16 text-center">
              <div className="mb-5 flex h-14 w-14 items-center justify-center rounded-2xl border border-white/[0.08] bg-white/[0.035] text-white/50">
                <Key size={22} strokeWidth={1.5} />
              </div>

              <h3 className="text-sm font-medium text-white/80">
                No credentials connected
              </h3>

              <p className="mt-2 max-w-xs text-xs leading-5 text-white/35">
                Connect your first AI provider to start using its models
                inside the Vectra workspace.
              </p>

              <button
                type="button"
                onClick={openForm}
                className="mt-5 flex items-center gap-2 rounded-lg bg-white px-5 py-2.5 text-xs font-semibold text-black transition hover:bg-white/85"
              >
                <Plus size={14} />
                Add your first key
              </button>
            </div>
          ) : (
            <div className="space-y-3">
              {credentials.map((credential) => (
                <div
                  key={credential.id}
                  className="group flex flex-col gap-4 rounded-xl border border-white/[0.08] bg-[#090909] p-4 transition hover:border-white/[0.15] sm:flex-row sm:items-center sm:px-5"
                >
                  {/* PROVIDER ICON */}
                  <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl border border-white/[0.08] bg-white/[0.035]">
                    <Key size={18} className="text-white/60" />
                  </div>

                  {/* PROVIDER DETAILS */}
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <ProviderDot name={credential.providerName} />

                      <p className="truncate text-sm font-medium text-white/85">
                        {credential.providerName}
                      </p>
                    </div>

                    <p className="mt-1 font-mono text-[10px] text-white/30">
                      {credential.id
                        ? `ID: ${credential.id.slice(0, 8)}...`
                        : 'Credential ID unavailable'}
                    </p>
                  </div>

                  {/* STATUS */}
                  <div className="flex items-center gap-2 rounded-full border border-white/[0.07] bg-white/[0.035] px-3 py-1.5">
                    <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />

                    <span className="text-[10px] font-medium text-white/55">
                      Connected
                    </span>
                  </div>

                  {/* DELETE */}
                  <button
                    type="button"
                    onClick={() => handleDeleteCredential(credential)}
                    disabled={Boolean(deletingId)}
                    title="Delete credential"
                    className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg text-white/30 transition hover:bg-red-500/[0.08] hover:text-red-400 disabled:cursor-not-allowed disabled:opacity-40"
                  >
                    {deletingId === credential.id ? (
                      <Loader2 size={15} className="animate-spin" />
                    ) : (
                      <Trash2 size={15} />
                    )}
                  </button>
                </div>
              ))}
            </div>
          )}
        </section>

        {/* SECURITY INFORMATION */}
        <section className="mt-10 rounded-2xl border border-white/[0.08] bg-[#090909] p-5 sm:p-6">
          <div className="flex items-start gap-4">
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border border-white/[0.08] bg-white/[0.035] text-white/55">
              <ShieldCheck size={19} />
            </div>

            <div>
              <h3 className="text-sm font-medium text-white/80">
                Bring Your Own Key
              </h3>

              <p className="mt-2 text-xs leading-6 text-white/40">
                Vectra uses your own provider credentials to access AI models.
                According to the platform's credential-storage design, keys
                are encrypted at rest and are not exposed in normal credential
                responses. You can remove a credential whenever you choose.
              </p>
            </div>
          </div>
        </section>

        {/* FOOTER */}
        <div className="mt-10 flex flex-col items-center justify-between gap-3 border-t border-white/[0.07] pt-6 sm:flex-row">
          <p className="text-[10px] tracking-wide text-white/25">
            VECTRA · YOUR MODELS. YOUR WORKFLOW. YOUR CONTROL.
          </p>

          <Link
            to="/account"
            className="flex items-center gap-2 text-xs text-white/35 transition hover:text-white/75"
          >
            Account settings
            <ExternalLink size={12} />
          </Link>
        </div>

      </main>
    </div>
  )
}

export default Credentials
