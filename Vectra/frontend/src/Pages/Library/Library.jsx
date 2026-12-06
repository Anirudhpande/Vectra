
import React, { useCallback, useEffect, useMemo, useState, useRef } from 'react'
import {
  Images,
  Search,
  Trash2,
  X,
  RefreshCw,
  Image as ImageIcon,
  ChevronLeft,
  ChevronRight,
  FileText,
  File,
  FileSpreadsheet,
  FileCode,
  ExternalLink,
  Download,
} from 'lucide-react'

import { API_BASE } from '../../config'
import { getCsrfHeaders } from '../../lib/csrf'

import * as pdfjsLib from 'pdfjs-dist'
import pdfWorker from 'pdfjs-dist/build/pdf.worker.min.mjs?url'

const getFileIcon = (contentType = '', filename = '') => {
  const extension = filename.split('.').pop()?.toLowerCase()

  if (contentType.startsWith('image/')) return ImageIcon
  if (contentType === 'application/pdf') return FileText

  if (
    ['xlsx', 'xls', 'csv'].includes(extension) ||
    contentType.includes('spreadsheet')
  ) {
    return FileSpreadsheet
  }

  if (
    ['java', 'js', 'jsx', 'ts', 'tsx', 'py', 'cpp', 'c', 'html', 'css', 'sql'].includes(extension)
  ) {
    return FileCode
  }

  if (
    ['doc', 'docx', 'txt', 'md', 'rtf'].includes(extension) ||
    contentType.includes('document') ||
    contentType.startsWith('text/')
  ) {
    return FileText
  }

  return File
}

const formatSize = (bytes = 0) => {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

const formatDate = (date) => {
  if (!date) return 'Unknown date'

  return new Date(date).toLocaleDateString(undefined, {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  })
}


pdfjsLib.GlobalWorkerOptions.workerSrc = pdfWorker

const PdfThumbnail = ({ url, filename, previewHeight = 280 }) => {
  const canvasRef = useRef(null)
  const [status, setStatus] = useState('loading')

  useEffect(() => {
  let cancelled = false
  let loadingTask = null
  let renderTask = null

  const render = async () => {
    try {
      setStatus('loading')

      const response = await fetch(url, { credentials: 'include' })
      if (!response.ok) throw new Error('PDF fetch failed')

      const bytes = await response.arrayBuffer()
      if (cancelled) return

      loadingTask = pdfjsLib.getDocument({
        data: new Uint8Array(bytes),
      })

      const pdfDocument = await loadingTask.promise
      if (cancelled) return

      const page = await pdfDocument.getPage(1)
      if (cancelled) return

      const canvas = canvasRef.current
      if (!canvas) return

      const original = page.getViewport({ scale: 1 })

      const scale = Math.min(
        280 / original.width,
        previewHeight / original.height,
        1.5,
      )

      const viewport = page.getViewport({ scale })
      const ratio = Math.min(window.devicePixelRatio || 1, 2)

      canvas.width = Math.floor(viewport.width * ratio)
      canvas.height = Math.floor(viewport.height * ratio)

      renderTask = page.render({
        canvasContext: canvas.getContext('2d'),
        viewport,
        transform: ratio !== 1
          ? [ratio, 0, 0, ratio, 0, 0]
          : null,
        background: '#ffffff',
      })

      await renderTask.promise

      if (!cancelled) setStatus('ready')
    } catch (error) {
      if (!cancelled) {
        console.error('Library PDF preview failed:', error)
        setStatus('error')
      }
    }
  }

  render()

  return () => {
    cancelled = true

    renderTask?.cancel()

    if (loadingTask) {
      loadingTask.destroy().catch(() => {})
    }
  }
}, [url, previewHeight])

  return (
    <div className="flex h-full w-full items-center justify-center overflow-hidden bg-[#242424]">
      <canvas
        ref={canvasRef}
        aria-label={`First page of ${filename}`}
        className={status === 'ready'
          ? 'max-h-full max-w-full object-contain shadow-lg'
          : 'hidden'}
      />

      {status === 'loading' && (
        <span className="text-[10px] text-white/40">
          Loading preview...
        </span>
      )}

      {status === 'error' && (
        <FileText size={38} className="text-white/40" />
      )}
    </div>
  )
}


const Library = () => {
  const [attachments, setAttachments] = useState([])
  const [search, setSearch] = useState('')
  const [selectedImage, setSelectedImage] = useState(null)

  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [deletingId, setDeletingId] = useState(null)

  const loadLibrary = useCallback(async () => {
    setLoading(true)
    setError('')

    try {
      const response = await fetch(`${API_BASE}/api/attachments`, {
        credentials: 'include',
      })

      const data = await response.json()

      if (!response.ok) {
        throw new Error(
          data.message || data.error || 'Failed to load your library.',
        )
      }

      const files = Array.isArray(data) ? data : []

      setAttachments(
        files.sort(
          (a, b) =>
            new Date(b.createdAt || 0).getTime() -
            new Date(a.createdAt || 0).getTime(),
        ),
      )
    } catch (err) {
      setError(err.message || 'Something went wrong.')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    loadLibrary()
  }, [loadLibrary])

  const filteredAttachments = useMemo(() => {
    const query = search.trim().toLowerCase()

    return attachments.filter((item) =>
      item.originalFilename?.toLowerCase().includes(query),
    )
  }, [attachments, search])

  const images = useMemo(
    () => filteredAttachments.filter((item) =>
      item.contentType?.startsWith('image/'),
    ),
    [filteredAttachments],
  )

  const closePreview = useCallback(() => {
    setSelectedImage(null)
  }, [])

  const navigatePreview = useCallback(
    (direction) => {
      if (!selectedImage || images.length === 0) return

      const currentIndex = images.findIndex(
        (item) => item.id === selectedImage.id,
      )

      if (currentIndex === -1) return

      const nextIndex =
        (currentIndex + direction + images.length) % images.length

      setSelectedImage(images[nextIndex])
    },
    [selectedImage, images],
  )

  useEffect(() => {
    if (!selectedImage) return

    const handleKeyDown = (event) => {
      if (event.key === 'Escape') closePreview()
      if (event.key === 'ArrowRight') navigatePreview(1)
      if (event.key === 'ArrowLeft') navigatePreview(-1)
    }

    window.addEventListener('keydown', handleKeyDown)

    return () => window.removeEventListener('keydown', handleKeyDown)
  }, [selectedImage, closePreview, navigatePreview])

  const deleteAttachment = async (attachment) => {
    const confirmed = window.confirm(
      `Delete "${attachment.originalFilename}"? This cannot be undone.`,
    )

    if (!confirmed) return

    try {
      setDeletingId(attachment.id)

      const csrfHeaders = await getCsrfHeaders()

      const response = await fetch(
        `${API_BASE}/api/attachments/${encodeURIComponent(attachment.id)}`,
        {
          method: 'DELETE',
          credentials: 'include',
          headers: csrfHeaders,
        },
      )

      if (!response.ok) {
        const data = await response.json().catch(() => ({}))

        throw new Error(
          data.message || data.error || 'Could not delete this file.',
        )
      }

      setAttachments((previous) =>
        previous.filter((item) => item.id !== attachment.id),
      )

      if (selectedImage?.id === attachment.id) {
        setSelectedImage(null)
      }
    } catch (err) {
      setError(err.message || 'Failed to delete attachment.')
    } finally {
      setDeletingId(null)
    }
  }

  const getContentUrl = (id) =>
    `${API_BASE}/api/attachments/${encodeURIComponent(id)}/content`

  return (
    <div className="flex h-full min-h-0 flex-col overflow-hidden bg-[#0A0A0A] px-6 py-8 text-white md:px-10">

      {/* HEADER */}
      <div className="mb-8 flex shrink-0 items-center justify-between">
        <div>
          <div className="mb-2 flex items-center gap-2 text-white/40">
            <Images size={16} />
            <span className="text-xs">Your workspace</span>
          </div>

          <h1 className="text-3xl font-semibold tracking-tight">
            Library
          </h1>

          <p className="mt-2 text-sm text-white/40">
            All your uploaded files, in one place.
          </p>
        </div>

        <button
          type="button"
          onClick={loadLibrary}
          disabled={loading}
          title="Refresh library"
          className="rounded-lg border border-white/10 p-3 text-white/50 transition hover:bg-white/5 hover:text-white disabled:opacity-40"
        >
          <RefreshCw
            size={17}
            className={loading ? 'animate-spin' : ''}
          />
        </button>
      </div>

      {/* SEARCH */}
      <div className="mb-6 flex shrink-0 flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex max-w-md flex-1 items-center gap-3 rounded-xl border border-white/10 bg-white/[0.03] px-4 py-3">
          <Search size={16} className="text-white/30" />

          <input
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            placeholder="Search your files..."
            className="w-full bg-transparent text-sm outline-none placeholder:text-white/25"
          />
        </div>

        <p className="text-xs text-white/40">
          {filteredAttachments.length} of {attachments.length} files
        </p>
      </div>

      {/* ERROR */}
      {error && (
        <div className="mb-5 flex shrink-0 items-center justify-between rounded-xl border border-red-500/20 bg-red-500/10 p-4 text-sm text-red-400">
          {error}
          <button onClick={() => setError('')} aria-label="Dismiss error">
            <X size={16} />
          </button>
        </div>
      )}

      {/* FILE GRID */}
      <div className="min-h-0 flex-1 overflow-y-auto pb-6">
        {loading ? (
          <div className="flex min-h-[300px] items-center justify-center gap-3 text-sm text-white/40">
            <div className="h-4 w-4 animate-spin rounded-full border-2 border-white/10 border-t-white" />
            Loading your library...
          </div>
        ) : filteredAttachments.length === 0 ? (
          <div className="flex min-h-[350px] flex-col items-center justify-center text-center">
            <div className="mb-4 rounded-2xl border border-white/10 bg-white/[0.03] p-5">
              <Images size={28} className="text-white/30" />
            </div>

            <h2 className="text-base font-medium text-white/80">
              {search ? 'No matching files' : 'Your library is empty'}
            </h2>

            <p className="mt-2 max-w-sm text-sm text-white/35">
              {search
                ? 'Try searching with another filename.'
                : 'Files you upload in your conversations will appear here.'}
            </p>
          </div>
        ) : (
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5 2xl:grid-cols-6">
            {filteredAttachments.map((item) => {
              const isImage = item.contentType?.startsWith('image/')
              const Icon = getFileIcon(
                item.contentType,
                item.originalFilename,
              )

              return (
                <div
                  key={item.id}
                  className="group overflow-hidden rounded-xl border border-white/[0.07] bg-white/[0.025] transition hover:border-white/20"
                >
                  {/* FILE THUMBNAIL */}
                  
                  {isImage ? (
                    <button
                      type="button"
                      onClick={() => setSelectedImage(item)}
                      className="relative block aspect-square w-full overflow-hidden bg-white/[0.04]"
                      title="Preview image"
                    >
                      <img
                        src={getContentUrl(item.id)}
                        alt={item.originalFilename}
                        loading="lazy"
                        className="h-full w-full object-contain transition duration-300 group-hover:scale-105"
                      />
                    </button>
                  ) : item.contentType === 'application/pdf' ? (
                    <a
                      href={getContentUrl(item.id)}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="block aspect-square w-full overflow-hidden"
                      title="Open PDF"
                    >
                      <PdfThumbnail
                        url={getContentUrl(item.id)}
                        filename={item.originalFilename}
                      />
                    </a>
                  ) : (
                    <a
                      href={getContentUrl(item.id)}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="flex aspect-square w-full flex-col items-center justify-center gap-3 bg-white/[0.025] transition hover:bg-white/[0.06]"
                      title="Open file"
                    >
                      <Icon size={42} className="text-white/50" />
                      <span className="text-[10px] text-white/35">
                        {item.contentType?.split('/').pop() || 'FILE'}
                      </span>
                    </a>
                  )}


                  {/* FILE DETAILS */}
                  <div className="flex items-center justify-between gap-1 p-3">
                    <div className="min-w-0">
                      <p
                        className="truncate text-[11px] font-medium text-white/80"
                        title={item.originalFilename}
                      >
                        {item.originalFilename}
                      </p>

                      <p className="mt-1 text-[9px] text-white/35">
                        {formatSize(item.size)} · {formatDate(item.createdAt)}
                      </p>
                    </div>

                    <div className="flex shrink-0 items-center">
                      <a
                        href={getContentUrl(item.id)}
                        download={item.originalFilename}
                        title="Download file"
                        className="rounded-lg p-2 text-white/30 transition hover:bg-white/10 hover:text-white"
                      >
                        <Download size={13} />
                      </a>

                      <button
                        type="button"
                        onClick={() => deleteAttachment(item)}
                        disabled={deletingId === item.id}
                        title="Delete file"
                        className="rounded-lg p-2 text-white/30 transition hover:bg-red-500/10 hover:text-red-400 disabled:opacity-40"
                      >
                        <Trash2 size={13} />
                      </button>
                    </div>
                  </div>
                </div>
              )
            })}
          </div>
        )}
      </div>

      {/* IMAGE PREVIEW MODAL */}
      {selectedImage && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/85 p-4 backdrop-blur-md"
          onClick={closePreview}
        >
          <div
            className="relative flex max-h-[90vh] w-full max-w-5xl flex-col overflow-hidden rounded-2xl border border-white/10 bg-[#111111]"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex shrink-0 items-center justify-between border-b border-white/10 px-5 py-4">
              <div className="min-w-0">
                <h3 className="truncate text-sm font-medium text-white">
                  {selectedImage.originalFilename}
                </h3>

                <p className="mt-1 text-xs text-white/40">
                  {formatDate(selectedImage.createdAt)} · {formatSize(selectedImage.size)}
                </p>
              </div>

              <button
                type="button"
                onClick={closePreview}
                title="Close preview"
                className="ml-4 rounded-lg p-2 text-white/50 transition hover:bg-white/10 hover:text-white"
              >
                <X size={19} />
              </button>
            </div>

            <div className="relative flex min-h-0 flex-1 items-center justify-center overflow-auto bg-black/40 p-6">
              <img
                src={getContentUrl(selectedImage.id)}
                alt={selectedImage.originalFilename}
                className="max-h-[70vh] max-w-full rounded-lg object-contain"
              />

              {images.length > 1 && (
                <>
                  <button
                    type="button"
                    onClick={() => navigatePreview(-1)}
                    title="Previous image"
                    className="absolute left-4 rounded-full border border-white/10 bg-black/60 p-3 text-white/70 transition hover:bg-white/15 hover:text-white"
                  >
                    <ChevronLeft size={20} />
                  </button>

                  <button
                    type="button"
                    onClick={() => navigatePreview(1)}
                    title="Next image"
                    className="absolute right-4 rounded-full border border-white/10 bg-black/60 p-3 text-white/70 transition hover:bg-white/15 hover:text-white"
                  >
                    <ChevronRight size={20} />
                  </button>
                </>
              )}
            </div>

            <div className="flex shrink-0 items-center justify-between border-t border-white/10 px-5 py-4">
              <p className="text-xs text-white/35">
                {images.findIndex((item) => item.id === selectedImage.id) + 1} of {images.length}
              </p>

              <button
                type="button"
                onClick={() => deleteAttachment(selectedImage)}
                disabled={deletingId === selectedImage.id}
                className="flex items-center gap-2 rounded-lg bg-red-500/10 px-4 py-2.5 text-xs font-medium text-red-400 transition hover:bg-red-500/20 disabled:opacity-40"
              >
                <Trash2 size={14} />
                {deletingId === selectedImage.id ? 'Deleting...' : 'Delete image'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

export default Library
