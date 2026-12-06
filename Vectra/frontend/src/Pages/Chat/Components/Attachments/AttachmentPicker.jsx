
import { useEffect, useMemo, useRef, useState } from 'react'
import {
  Paperclip,
  Library,
  Search,
  FileText,
  File,
  FileSpreadsheet,
  FileCode,
  Image as ImageIcon,
  X,
  Check,
  Loader2,
  ArrowDownWideNarrow,
} from 'lucide-react'

import {
  validateFiles,
  MAX_ATTACHMENTS,
  ACCEPTED_FILE_TYPES,
  formatFileSize,
} from './attachmentutilities'

import * as pdfjsLib from 'pdfjs-dist'
import pdfWorker from 'pdfjs-dist/build/pdf.worker.min.mjs?url'

const getExtension = (filename = '') =>
  filename.split('.').pop()?.toLowerCase()

const getCategory = (file) => {
  if (file.contentType?.startsWith('image/')) return 'Images'

  const extension = getExtension(file.originalFilename)

  if (['java', 'py', 'js', 'jsx', 'ts', 'tsx', 'html', 'css',
    'sql', 'c', 'cpp', 'h', 'hpp', 'cs', 'go', 'rs', 'php', 'sh'].includes(extension)) {
    return 'Code'
  }

  return 'Documents'
}

const getFileIcon = (file) => {
  const extension = getExtension(file.originalFilename)

  if (file.contentType?.startsWith('image/')) return ImageIcon
  if (['xlsx', 'xls', 'csv'].includes(extension)) return FileSpreadsheet
  if (getCategory(file) === 'Code') return FileCode
  if (getCategory(file) === 'Documents') return FileText

  return File
}

const FILTERS = ['All files', 'Images', 'Documents', 'Code']

const AttachmentPicker = ({
  onFilesSelected,
  onLibraryFilesSelected,
  disabled = false,
  currentCount = 0,
  attachmentsEndpoint = '/api/attachments',
}) => {
  const inputRef = useRef(null)

  const [error, setError] = useState('')
  const [libraryOpen, setLibraryOpen] = useState(false)
  const [libraryFiles, setLibraryFiles] = useState([])
  const [libraryLoading, setLibraryLoading] = useState(false)
  const [search, setSearch] = useState('')
  const [activeFilter, setActiveFilter] = useState('All files')
  const [selectedIds, setSelectedIds] = useState([])
  const [sortOrder, setSortOrder] = useState('newest')

  const remainingSlots = MAX_ATTACHMENTS - currentCount
  pdfjsLib.GlobalWorkerOptions.workerSrc = pdfWorker

const PdfThumbnail = ({ url, previewHeight = 180 }) => {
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
          console.error('Mini library PDF preview failed:', error)
          setStatus('error')
        }
      }
    }

    render()

    return () => {
      cancelled = true
      renderTask?.cancel()
      loadingTask?.destroy().catch(() => {})
    }
  }, [url, previewHeight])

  return (
    <div className="flex items-center justify-center bg-white overflow-hidden">
      {status === 'loading' && (
        <span className="text-xs text-gray-500">Loading preview...</span>
      )}

      {status === 'error' && (
        <span className="text-xs text-gray-500">Preview unavailable</span>
      )}

      <canvas
        ref={canvasRef}
        className={status === 'ready' ? 'block max-w-full h-auto' : 'hidden'}
      />
    </div>
  )
}

  const loadLibrary = async () => {
    setLibraryLoading(true)
    setError('')

    try {
      const response = await fetch(attachmentsEndpoint, {
        credentials: 'include',
      })

      if (!response.ok) {
        throw new Error('Could not load your library.')
      }

      const data = await response.json()
      setLibraryFiles(Array.isArray(data) ? data : [])
    } catch (err) {
      setError(err.message || 'Could not load your library.')
    } finally {
      setLibraryLoading(false)
    }
  }

  const openLibrary = () => {
    if (disabled || remainingSlots <= 0) return

    setError('')
    setSearch('')
    setActiveFilter('All files')
    setSelectedIds([])
    setLibraryOpen(true)
    loadLibrary()
  }

  const handleFileChange = (event) => {
    const selectedFiles = Array.from(event.target.files || [])
    if (!selectedFiles.length) return

    const { validFiles, errors } = validateFiles(selectedFiles)
    const filesToAdd = validFiles.slice(0, Math.max(0, remainingSlots))

    if (validFiles.length > remainingSlots) {
      errors.push(`You can attach a maximum of ${MAX_ATTACHMENTS} files.`)
    }

    setError(errors.join(' '))

    if (filesToAdd.length) {
      onFilesSelected?.(filesToAdd)
    }

    event.target.value = ''
  }

  const filteredFiles = useMemo(() => {
    const query = search.trim().toLowerCase()

    const result = libraryFiles.filter((file) => {
      const matchesSearch =
        file.originalFilename?.toLowerCase().includes(query)

      const matchesFilter =
        activeFilter === 'All files' ||
        getCategory(file) === activeFilter

      return matchesSearch && matchesFilter
    })

    return result.sort((a, b) => {
      if (sortOrder === 'name') {
        return (a.originalFilename || '').localeCompare(
          b.originalFilename || '',
        )
      }

      return (
        new Date(b.createdAt || 0).getTime() -
        new Date(a.createdAt || 0).getTime()
      )
    })
  }, [libraryFiles, search, activeFilter, sortOrder])

  const toggleSelection = (id) => {
    setSelectedIds((previous) => {
      if (previous.includes(id)) {
        return previous.filter((item) => item !== id)
      }

      if (previous.length >= remainingSlots) return previous

      return [...previous, id]
    })
  }

  const addSelectedFiles = () => {
    const selectedFiles = libraryFiles.filter((file) =>
      selectedIds.includes(file.id),
    )

    if (!selectedFiles.length) return

    onLibraryFilesSelected?.(selectedFiles)
    setLibraryOpen(false)
    setSelectedIds([])
  }

  useEffect(() => {
    if (!libraryOpen) return

    const handleKeyDown = (event) => {
      if (event.key === 'Escape') setLibraryOpen(false)
    }

    window.addEventListener('keydown', handleKeyDown)
    return () => window.removeEventListener('keydown', handleKeyDown)
  }, [libraryOpen])

  return (
    <div className="relative flex shrink-0 items-center gap-1">

      {/* UPLOAD BUTTON */}
      <input
        ref={inputRef}
        type="file"
        accept={ACCEPTED_FILE_TYPES}
        multiple
        onChange={handleFileChange}
        disabled={disabled}
        className="hidden"
      />

      <button
        type="button"
        onClick={() => {
          setError('')
          inputRef.current?.click()
        }}
        disabled={disabled || remainingSlots <= 0}
        title="Upload files"
        aria-label="Upload files"
        className="flex h-9 w-9 items-center justify-center rounded-lg text-white/50 transition hover:bg-white/10 hover:text-white disabled:opacity-25"
      >
        <Paperclip size={17} />
      </button>

      {/* LIBRARY BUTTON */}
      <button
        type="button"
        onClick={openLibrary}
        disabled={disabled || remainingSlots <= 0}
        title="Choose from library"
        aria-label="Choose from library"
        className="flex h-9 w-9 items-center justify-center rounded-lg text-white/50 transition hover:bg-white/10 hover:text-white disabled:opacity-25"
      >
        <Library size={17} />
      </button>

      {/* ERROR */}
      {error && (
        <div className="absolute bottom-12 left-0 z-[80] w-64 rounded-lg border border-red-500/20 bg-[#171717] p-3 text-xs text-red-400 shadow-xl">
          <div className="flex items-start justify-between gap-2">
            {error}
            <button onClick={() => setError('')}>
              <X size={14} />
            </button>
          </div>
        </div>
      )}

      {/* LIBRARY EXPLORER */}
      {libraryOpen && (
        <div className="absolute bottom-12 left-0 z-[70] flex h-[min(560px,70vh)] w-[min(760px,calc(100vw-32px))] flex-col overflow-hidden rounded-2xl border border-white/10 bg-[#151515] shadow-2xl">

          {/* HEADER */}
          <div className="flex shrink-0 items-center justify-between border-b border-white/10 px-5 py-4">
            <div>
              <h3 className="text-base font-semibold text-white">
                Your Library
              </h3>
              <p className="mt-1 text-xs text-white/40">
                Select files to attach to your message
              </p>
            </div>

            <button
              type="button"
              onClick={() => setLibraryOpen(false)}
              className="rounded-lg p-2 text-white/40 hover:bg-white/10 hover:text-white"
            >
              <X size={18} />
            </button>
          </div>

          {/* SEARCH */}
          <div className="shrink-0 px-5 pt-4">
            <div className="flex items-center gap-3 rounded-xl border border-white/10 bg-white/[0.035] px-4 py-3">
              <Search size={17} className="text-white/35" />

              <input
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                placeholder="Search your files..."
                className="w-full bg-transparent text-sm text-white outline-none placeholder:text-white/30"
              />
            </div>
          </div>

          {/* FILTERS */}
          <div className="flex shrink-0 items-center justify-between gap-3 px-5 py-4">
            <div className="flex flex-wrap items-center gap-2">
              {FILTERS.map((filter) => (
                <button
                  key={filter}
                  type="button"
                  onClick={() => setActiveFilter(filter)}
                  className={`rounded-lg px-3 py-2 text-xs transition ${
                    activeFilter === filter
                      ? 'bg-white text-black'
                      : 'bg-white/[0.05] text-white/50 hover:bg-white/10 hover:text-white'
                  }`}
                >
                  {filter}
                </button>
              ))}
            </div>

            <button
              type="button"
              onClick={() =>
                setSortOrder((previous) =>
                  previous === 'newest' ? 'name' : 'newest',
                )
              }
              title="Change sorting"
              className="flex shrink-0 items-center gap-2 rounded-lg px-2 py-2 text-xs text-white/40 hover:bg-white/10 hover:text-white"
            >
              <ArrowDownWideNarrow size={15} />
              {sortOrder === 'newest' ? 'Recent' : 'Name'}
            </button>
          </div>

          {/* FILE GRID */}
          <div className="min-h-0 flex-1 overflow-y-auto px-5 pb-5">
            {libraryLoading ? (
              <div className="flex h-full items-center justify-center gap-3 text-sm text-white/40">
                <Loader2 size={18} className="animate-spin" />
                Loading your files...
              </div>
            ) : filteredFiles.length === 0 ? (
              <div className="flex h-full flex-col items-center justify-center text-center">
                <Library size={32} className="mb-3 text-white/20" />
                <p className="text-sm text-white/60">
                  {search ? 'No matching files' : 'No files in this category'}
                </p>
                <p className="mt-1 text-xs text-white/30">
                  Upload files to add them to your library.
                </p>
              </div>
            ) : (
              <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">
                {filteredFiles.map((file) => {
                  const Icon = getFileIcon(file)
                  const isImage = file.contentType?.startsWith('image/')
                  const selected = selectedIds.includes(file.id)

                  return (
                    <button
                      key={file.id}
                      type="button"
                      onClick={() => toggleSelection(file.id)}
                      className={`group relative min-w-0 overflow-hidden rounded-xl border text-left transition ${
                        selected
                          ? 'border-white bg-white/[0.10] ring-1 ring-white/50'
                          : 'border-white/[0.08] bg-white/[0.025] hover:border-white/25 hover:bg-white/[0.05]'
                      }`}
                    >
                      {/* THUMBNAIL */}
                      
                        <div className="relative flex aspect-[5/3] items-center justify-center overflow-hidden bg-white/[0.035]">
                          {isImage ? (
                            <img
                              src={`${attachmentsEndpoint}/${encodeURIComponent(file.id)}/content`}
                              alt={file.originalFilename}
                              loading="lazy"
                              className="h-full w-full object-contain"
                            />
                          ) : file.contentType === 'application/pdf' ? (
                            <PdfThumbnail
                              url={`${attachmentsEndpoint}/${encodeURIComponent(file.id)}/content`}
                              filename={file.originalFilename}
                              previewHeight={160}
                            />
                          ) : (
                            <Icon size={38} className="text-white/40" />
                          )}

                          <div
                            className={`absolute right-2 top-2 flex h-6 w-6 items-center justify-center rounded-full border transition ${
                              selected
                                ? 'border-white bg-white text-black'
                                : 'border-white/40 bg-black/50 text-transparent'
                            }`}
                          >
                            <Check size={14} />
                          </div>
                        </div>


                      {/* DETAILS */}
                      <div className="min-w-0 p-3">
                        <p
                          className="truncate text-xs font-medium text-white/85"
                          title={file.originalFilename}
                        >
                          {file.originalFilename}
                        </p>

                        <p className="mt-1 text-[10px] text-white/35">
                          {getCategory(file)} · {formatFileSize(file.size)}
                        </p>
                      </div>
                    </button>
                  )
                })}
              </div>
            )}
          </div>

          {/* FOOTER */}
          <div className="flex shrink-0 items-center justify-between gap-3 border-t border-white/10 bg-[#191919] px-5 py-4">
            <div>
              <p className="text-xs font-medium text-white/80">
                {selectedIds.length} selected
              </p>
              <p className="mt-1 text-[10px] text-white/35">
                {remainingSlots - selectedIds.length} attachment slots remaining
              </p>
            </div>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setSelectedIds([])}
                disabled={selectedIds.length === 0}
                className="rounded-lg px-3 py-2.5 text-xs text-white/45 hover:bg-white/10 hover:text-white disabled:opacity-25"
              >
                Clear
              </button>

              <button
                type="button"
                onClick={addSelectedFiles}
                disabled={selectedIds.length === 0}
                className="rounded-lg bg-white px-4 py-2.5 text-xs font-semibold text-black transition hover:bg-white/85 disabled:cursor-not-allowed disabled:opacity-30"
              >
                Add to message
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

export default AttachmentPicker
