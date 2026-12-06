import React, { useEffect, useMemo, useState } from 'react'
import {
  ImagePlus,
  WandSparkles,
  ChevronDown,
  Square,
  RectangleHorizontal,
  RectangleVertical,
  Download,
  Sparkles,
  Clock3,
  Images,
  Maximize2,
  X,
} from 'lucide-react'

import { API_BASE } from '../../../../config'
import { getCsrfHeaders } from '../../../../lib/csrf'

const ASPECT_RATIOS = [
  { id: '1:1', label: 'Square', icon: Square },
  { id: '3:2', label: 'Landscape', icon: RectangleHorizontal },
  { id: '2:3', label: 'Portrait', icon: RectangleVertical },
]

const ImageGeneration = ({
  credentials = [],
  credentialId,
  onCredentialChange,
}) => {
  const [prompt, setPrompt] = useState('')
  const [modelId, setModelId] = useState('')
  const [imageModels, setImageModels] = useState([])
  const [isLoadingModels, setIsLoadingModels] = useState(false)
  const [modelDiscoveryError, setModelDiscoveryError] = useState('')

  const [aspectRatio, setAspectRatio] = useState('1:1')
  const [quality, setQuality] = useState('medium')
  const [style, setStyle] = useState('none')

  const [isGenerating, setIsGenerating] = useState(false)
  const [error, setError] = useState('')

  const [generatedImageUrl, setGeneratedImageUrl] = useState('')
  const [generatedImage, setGeneratedImage] = useState(null)

  const [isViewerOpen, setIsViewerOpen] = useState(false)

  // Only show credentials that support image generation.
  const imageCredentials = useMemo(
    () =>
      credentials.filter((item) =>
        ['openai', 'gemini'].includes(
          item.providerName?.toLowerCase(),
        ),
      ),
    [credentials],
  )

  const selectedCredential = imageCredentials.find(
    (item) => item.id === credentialId,
  )

  const selectedModel = imageModels.find(
    (model) => model.id === modelId,
  )

  const canGenerate =
    prompt.trim().length > 0 &&
    Boolean(selectedCredential) &&
    Boolean(selectedModel) &&
    !isLoadingModels

  // Discover image models whenever the selected credential changes.
  useEffect(() => {
    if (!credentialId || !selectedCredential) {
      setImageModels([])
      setModelId('')
      setModelDiscoveryError('')
      setIsLoadingModels(false)
      return
    }

    const controller = new AbortController()

    const discoverModels = async () => {
      setIsLoadingModels(true)
      setModelDiscoveryError('')
      setImageModels([])
      setModelId('')

      try {
        const response = await fetch(
          `${API_BASE}/api/images/models?credentialId=${encodeURIComponent(
            credentialId,
          )}`,
          {
            method: 'GET',
            credentials: 'include',
            signal: controller.signal,
          },
        )

        const data = await response.json()

        if (!response.ok) {
          throw new Error(
            data.message ||
              data.error ||
              'Could not retrieve image models.',
          )
        }

        if (!Array.isArray(data)) {
          throw new Error(
            'The server returned an invalid image model list.',
          )
        }

        setImageModels(data)

        if (data.length > 0) {
          setModelId(data[0].id)
        } else {
          setModelDiscoveryError(
            'No image generation models were found for this credential.',
          )
        }
      } catch (err) {
        if (err.name !== 'AbortError') {
          setModelDiscoveryError(
            err.message || 'Failed to discover image models.',
          )
        }
      } finally {
        if (!controller.signal.aborted) {
          setIsLoadingModels(false)
        }
      }
    }

    discoverModels()

    return () => controller.abort()
  }, [credentialId, selectedCredential])

  // Clean up generated image URLs.
  useEffect(() => {
    return () => {
      if (generatedImageUrl) {
        URL.revokeObjectURL(generatedImageUrl)
      }
    }
  }, [generatedImageUrl])

  // Close the image viewer with Escape.
  useEffect(() => {
    if (!isViewerOpen) return

    const handleKeyDown = (event) => {
      if (event.key === 'Escape') {
        setIsViewerOpen(false)
      }
    }

    window.addEventListener('keydown', handleKeyDown)

    return () => {
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [isViewerOpen])

  // Generate image.
  const handleGenerate = async () => {
    if (!canGenerate || isGenerating) return

    setIsGenerating(true)
    setError('')

    try {
      const csrfHeaders = await getCsrfHeaders()

      const response = await fetch(
        `${API_BASE}/api/images/generate`,
        {
          method: 'POST',
          credentials: 'include',
          headers: {
            'Content-Type': 'application/json',
            ...csrfHeaders,
          },
          body: JSON.stringify({
            credentialId,
            modelId,
            prompt: prompt.trim(),
            quality,
            aspectRatio,
            style,
          }),
        },
      )

      const data = await response.json()

      if (!response.ok) {
        throw new Error(
          data.message ||
            data.error ||
            'Image generation failed.',
        )
      }

      if (!data.id) {
        throw new Error(
          'Generation succeeded but no attachment ID was returned.',
        )
      }

      // Retrieve the generated image from GridFS.
      const imageResponse = await fetch(
        `${API_BASE}/api/attachments/${encodeURIComponent(
          data.id,
        )}/content`,
        {
          method: 'GET',
          credentials: 'include',
        },
      )

      if (!imageResponse.ok) {
        throw new Error(
          'Image was generated but could not be loaded.',
        )
      }

      const imageBlob = await imageResponse.blob()
      const imageUrl = URL.createObjectURL(imageBlob)

      setGeneratedImageUrl(imageUrl)
      setGeneratedImage(data)
    } catch (err) {
      setError(
        err.message ||
          'Something went wrong while generating the image.',
      )
    } finally {
      setIsGenerating(false)
    }
  }

  return (
    <div className="flex h-full min-w-0 flex-col overflow-hidden bg-[#0A0A0A] text-white">

      {/* HEADER */}
      <header className="flex h-[72px] shrink-0 items-center justify-between border-b border-white/[0.08] px-8">
        <div className="flex items-center gap-3">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl border border-white/10 bg-white/[0.05]">
            <ImagePlus size={18} className="text-white/80" />
          </div>

          <div>
            <h1 className="text-sm font-semibold">
              Image Generation
            </h1>

            <p className="mt-0.5 text-[11px] text-white/40">
              Turn your ideas into images
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2 rounded-lg border border-white/10 bg-white/[0.03] px-3 py-2 text-xs text-white/50">
          <Images size={14} />
          Library
        </div>
      </header>

      {/* WORKSPACE */}
      <div className="flex min-h-0 flex-1 flex-col overflow-y-auto">
        <div className="mx-auto flex w-full max-w-6xl flex-1 flex-col px-6 py-10 lg:px-10">

          {/* INTRO */}
          <div className="mb-8">
            <div className="mb-3 flex items-center gap-2 text-xs text-white/40">
              <Sparkles size={13} />
              <span>CREATIVE STUDIO</span>
            </div>

            <h2 className="text-2xl font-semibold tracking-tight">
              What do you want to create?
            </h2>

            <p className="mt-2 text-sm text-white/40">
              Describe your idea. Vectra will turn your prompt
              into an image.
            </p>
          </div>

          {/* PROMPT */}
          <section className="rounded-2xl border border-white/[0.10] bg-[#111111] p-5 transition focus-within:border-white/20">
            <label
              htmlFor="image-prompt"
              className="mb-3 block text-xs font-medium text-white/60"
            >
              Your prompt
            </label>

            <textarea
              id="image-prompt"
              value={prompt}
              onChange={(e) => setPrompt(e.target.value)}
              maxLength={10000}
              placeholder="A cinematic photograph of a lone astronaut standing in a field of wildflowers on an alien planet, golden hour lighting, surreal atmosphere..."
              className="min-h-[150px] w-full resize-y bg-transparent text-sm leading-7 text-white outline-none placeholder:text-white/25"
            />

            <div className="mt-3 flex items-center justify-between border-t border-white/[0.07] pt-3">
              <span className="text-[11px] text-white/30">
                Be descriptive. Include style, lighting,
                composition and mood.
              </span>

              <span className="text-[11px] tabular-nums text-white/30">
                {prompt.length.toLocaleString()} / 10,000
              </span>
            </div>
          </section>

          {/* GENERATION SETTINGS */}
          <section className="mt-6">
            <div className="mb-4 flex items-center gap-2">
              <WandSparkles size={15} className="text-white/50" />

              <h3 className="text-xs font-semibold text-white/70">
                Generation settings
              </h3>
            </div>

            <div className="grid grid-cols-1 gap-4 md:grid-cols-2">

              {/* CREDENTIAL */}
              <div className="rounded-xl border border-white/[0.08] bg-[#111111] p-4">
                <label
                  htmlFor="image-credential"
                  className="mb-3 block text-xs text-white/45"
                >
                  API credential
                </label>

                <div className="relative">
                  <select
                    id="image-credential"
                    value={credentialId || ''}
                    onChange={(e) =>
                      onCredentialChange?.(e.target.value)
                    }
                    className="w-full appearance-none rounded-lg border border-white/[0.08] bg-[#181818] px-3 py-3 pr-9 text-xs text-white outline-none transition focus:border-white/25"
                  >
                    <option value="">
                      Select an API credential
                    </option>

                    {imageCredentials.map((credential) => (
                      <option
                        key={credential.id}
                        value={credential.id}
                      >
                        {credential.name || credential.providerName}
                      </option>
                    ))}
                  </select>

                  <ChevronDown
                    size={14}
                    className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 text-white/40"
                  />
                </div>

                <p className="mt-2 text-[10px] text-white/30">
                  {imageCredentials.length === 0
                    ? 'Add an OpenAI or Gemini credential to get started.'
                    : selectedCredential
                      ? `${selectedCredential.providerName} credential selected.`
                      : 'Choose a credential for generation.'}
                </p>
              </div>

              {/* MODEL */}
              <div className="rounded-xl border border-white/[0.08] bg-[#111111] p-4">
                <label
                  htmlFor="image-model"
                  className="mb-3 block text-xs text-white/45"
                >
                  Image model
                </label>

                <div className="relative">
                  <select
                    id="image-model"
                    value={modelId}
                    onChange={(e) => setModelId(e.target.value)}
                    disabled={
                      isLoadingModels || imageModels.length === 0
                    }
                    className="w-full appearance-none rounded-lg border border-white/[0.08] bg-[#181818] px-3 py-3 pr-9 text-xs text-white outline-none transition focus:border-white/25 disabled:cursor-not-allowed disabled:opacity-50"
                  >
                    {isLoadingModels ? (
                      <option value="">
                        Discovering models...
                      </option>
                    ) : imageModels.length === 0 ? (
                      <option value="">
                        No image models available
                      </option>
                    ) : (
                      imageModels.map((model) => (
                        <option key={model.id} value={model.id}>
                          {model.name || model.id}
                        </option>
                      ))
                    )}
                  </select>

                  <ChevronDown
                    size={14}
                    className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 text-white/40"
                  />
                </div>

                <p className="mt-2 text-[10px] text-white/30">
                  {isLoadingModels
                    ? 'Fetching models from your provider...'
                    : modelDiscoveryError ||
                      selectedModel?.description ||
                      'Select a credential to discover available image models.'}
                </p>
              </div>

              {/* ASPECT RATIO */}
              <div className="rounded-xl border border-white/[0.08] bg-[#111111] p-4">
                <p className="mb-3 text-xs text-white/45">
                  Aspect ratio
                </p>

                <div className="grid grid-cols-3 gap-2">
                  {ASPECT_RATIOS.map((ratio) => {
                    const Icon = ratio.icon
                    const active = aspectRatio === ratio.id

                    return (
                      <button
                        key={ratio.id}
                        type="button"
                        onClick={() => setAspectRatio(ratio.id)}
                        className={`flex flex-col items-center gap-2 rounded-lg border px-2 py-3 transition ${
                          active
                            ? 'border-white/30 bg-white/[0.09] text-white'
                            : 'border-white/[0.07] bg-white/[0.02] text-white/40 hover:bg-white/[0.06]'
                        }`}
                      >
                        <Icon size={17} />

                        <span className="text-[10px]">
                          {ratio.label}
                        </span>

                        <span className="text-[9px] opacity-50">
                          {ratio.id}
                        </span>
                      </button>
                    )
                  })}
                </div>
              </div>

              {/* QUALITY */}
              <div className="rounded-xl border border-white/[0.08] bg-[#111111] p-4">
                <p className="mb-3 text-xs text-white/45">
                  Quality
                </p>

                <div className="grid grid-cols-3 gap-2">
                  {['low', 'medium', 'high'].map((item) => {
                    const active = quality === item

                    return (
                      <button
                        key={item}
                        type="button"
                        onClick={() => setQuality(item)}
                        className={`rounded-lg border px-2 py-3 text-xs capitalize transition ${
                          active
                            ? 'border-white/30 bg-white/[0.09] text-white'
                            : 'border-white/[0.07] bg-white/[0.02] text-white/40 hover:bg-white/[0.06]'
                        }`}
                      >
                        {item}
                      </button>
                    )
                  })}
                </div>
              </div>

              {/* VISUAL STYLE */}
              <div className="rounded-xl border border-white/[0.08] bg-[#111111] p-4">
                <label
                  htmlFor="image-style"
                  className="mb-3 block text-xs text-white/45"
                >
                  Visual style
                </label>

                <div className="relative">
                  <select
                    id="image-style"
                    value={style}
                    onChange={(e) => setStyle(e.target.value)}
                    className="w-full appearance-none rounded-lg border border-white/[0.08] bg-[#181818] px-3 py-3 pr-9 text-xs text-white outline-none focus:border-white/25"
                  >
                    <option value="none">No specific style</option>
                    <option value="photographic">Photographic</option>
                    <option value="anime">Anime</option>
                    <option value="3d">3D Render</option>
                    <option value="oil-painting">Oil Painting</option>
                    <option value="pixel-art">Pixel Art</option>
                    <option value="watercolor">Watercolor</option>
                  </select>

                  <ChevronDown
                    size={14}
                    className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 text-white/40"
                  />
                </div>

                <p className="mt-2 text-[10px] text-white/30">
                  Influences how the model interprets your prompt.
                </p>
              </div>

            </div>
          </section>

          {/* GENERATE BUTTON */}
          <div className="mt-7 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <p className="text-[11px] text-white/30">
              Generated images will be saved to your Library.
            </p>

            <button
              type="button"
              disabled={!canGenerate || isGenerating}
              onClick={handleGenerate}
              className="flex items-center justify-center gap-2 rounded-xl bg-white px-6 py-3 text-xs font-semibold text-black transition hover:bg-white/90 disabled:cursor-not-allowed disabled:bg-white/20 disabled:text-white/40"
            >
              {isGenerating ? (
                <>
                  <span className="h-4 w-4 animate-spin rounded-full border-2 border-black/20 border-t-black" />
                  Generating...
                </>
              ) : (
                <>
                  <Sparkles size={15} />
                  Generate image
                </>
              )}
            </button>
          </div>

          {/* YOUR CREATIONS */}
          <section className="mt-12">
            <div className="mb-4 flex items-center justify-between">
              <div>
                <h3 className="text-sm font-semibold">
                  Your creations
                </h3>

                <p className="mt-1 text-[11px] text-white/35">
                  Your generated images will appear here.
                </p>
              </div>

              <span className="flex items-center gap-1.5 text-[10px] text-white/30">
                <Clock3 size={12} />
                Recent
              </span>
            </div>

            {/* ERROR */}
            {error && (
              <div className="mb-4 rounded-xl border border-red-500/20 bg-red-500/[0.06] p-4 text-xs text-red-300">
                {error}
              </div>
            )}

            {/* GENERATED IMAGE / EMPTY STATE */}
            {generatedImageUrl ? (
              <div className="overflow-hidden rounded-2xl border border-white/[0.10] bg-[#111111]">
                <button
                  type="button"
                  onClick={() => setIsViewerOpen(true)}
                  className="group relative block w-full cursor-zoom-in bg-black"
                  aria-label="Open image in full-screen viewer"
                >
                  <img
                    src={generatedImageUrl}
                    alt={prompt}
                    className="mx-auto max-h-[650px] w-full object-contain"
                  />

                  <span className="absolute right-4 top-4 flex items-center gap-2 rounded-lg border border-white/10 bg-black/70 px-3 py-2 text-xs text-white opacity-0 backdrop-blur-sm transition group-hover:opacity-100">
                    <Maximize2 size={14} />
                    Expand
                  </span>
                </button>

                <div className="flex items-center justify-between border-t border-white/[0.08] p-4">
                  <div className="min-w-0">
                    <p className="text-xs font-medium text-white/80">
                      Generated image
                    </p>

                    <p className="mt-1 truncate text-[10px] text-white/35">
                      {generatedImage?.originalFilename ||
                        'Vectra creation'}
                    </p>
                  </div>

                  <a
                    href={generatedImageUrl}
                    download={
                      generatedImage?.originalFilename ||
                      'vectra-image.png'
                    }
                    className="flex shrink-0 items-center gap-2 rounded-lg border border-white/10 px-3 py-2 text-xs text-white/70 transition hover:bg-white/[0.07]"
                  >
                    <Download size={14} />
                    Download
                  </a>
                </div>
              </div>
            ) : (
              <div className="flex min-h-[260px] flex-col items-center justify-center rounded-2xl border border-dashed border-white/[0.10] bg-white/[0.015] px-6 text-center">
                <div className="mb-4 flex h-14 w-14 items-center justify-center rounded-2xl border border-white/[0.08] bg-white/[0.04]">
                  <ImagePlus size={23} className="text-white/35" />
                </div>

                <p className="text-sm font-medium text-white/65">
                  {isGenerating
                    ? 'Creating your image...'
                    : 'Nothing here yet'}
                </p>

                <p className="mt-2 max-w-xs text-xs leading-5 text-white/30">
                  {isGenerating
                    ? 'This can take a little while. Your image will appear here.'
                    : 'Your generated images will show up here once you create your first image.'}
                </p>
              </div>
            )}
          </section>

        </div>
      </div>

      {/* FULL SCREEN IMAGE VIEWER */}
      {isViewerOpen && generatedImageUrl && (
        <div
          className="fixed inset-0 z-[100] flex items-center justify-center bg-black/95 p-4 backdrop-blur-md sm:p-8"
          onClick={() => setIsViewerOpen(false)}
        >
          {/* TOP BAR */}
          <div className="absolute left-0 right-0 top-0 z-10 flex items-center justify-between border-b border-white/[0.08] bg-black/40 px-5 py-4">
            <div>
              <p className="text-sm font-medium text-white">
                Generated Image
              </p>

              <p className="mt-1 max-w-[60vw] truncate text-[10px] text-white/40">
                {generatedImage?.originalFilename ||
                  'Vectra creation'}
              </p>
            </div>

            <div className="flex items-center gap-3">
              <a
                href={generatedImageUrl}
                download={
                  generatedImage?.originalFilename ||
                  'vectra-image.png'
                }
                onClick={(event) => event.stopPropagation()}
                className="flex items-center gap-2 rounded-lg border border-white/10 bg-white/[0.05] px-3 py-2 text-xs text-white/80 transition hover:bg-white/10"
              >
                <Download size={15} />
                Download
              </a>

              <button
                type="button"
                onClick={() => setIsViewerOpen(false)}
                className="rounded-lg border border-white/10 p-2 text-white/70 transition hover:bg-white/10 hover:text-white"
                aria-label="Close image viewer"
              >
                <X size={18} />
              </button>
            </div>
          </div>

          {/* IMAGE */}
          <div
            className="flex h-full w-full items-center justify-center pt-16 pb-6"
            onClick={(event) => event.stopPropagation()}
          >
            <img
              src={generatedImageUrl}
              alt={prompt}
              className="max-h-full max-w-full rounded-lg object-contain shadow-2xl"
            />
          </div>

          {/* BOTTOM INFO */}
          <div className="absolute bottom-4 left-0 right-0 text-center">
            <p className="mx-auto max-w-2xl truncate px-4 text-xs text-white/40">
              {prompt}
            </p>
          </div>
        </div>
      )}

    </div>
  )
}

export default ImageGeneration