
import { useEffect, useState, useRef } from 'react'
import {
  FileText,
  FileImage,
  File,
  ExternalLink,
  Download,
  Loader2,
} from 'lucide-react'
import * as pdfjsLib from 'pdfjs-dist'
import pdfWorker from 'pdfjs-dist/build/pdf.worker.min.mjs?url'

import { API_BASE } from '../../../../config'

pdfjsLib.GlobalWorkerOptions.workerSrc = pdfWorker

const EMPTY_IDS = []

const getFilename = (contentDisposition, id, contentType) => {
  if (contentDisposition) {
    const encoded = contentDisposition.match(/filename\*=UTF-8''([^;]+)/i)

    if (encoded?.[1]) {
      try {
        return decodeURIComponent(encoded[1])
      } catch {
        return encoded[1]
      }
    }

    const regular = contentDisposition.match(/filename="?([^";]+)"?/i)

    if (regular?.[1]) return regular[1]
  }

  const extensionMap = {
    'application/pdf': 'pdf',
    'application/msword': 'doc',
    'application/vnd.openxmlformats-officedocument.wordprocessingml.document': 'docx',
    'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet': 'xlsx',
    'text/plain': 'txt',
    'text/csv': 'csv',
  }

  const extension = extensionMap[contentType]

  return extension
    ? `Attachment-${id}.${extension}`
    : `Attachment-${id}`
}

const getFileIcon = (contentType = '') => {
  if (contentType.startsWith('image/')) return FileImage

  if (
    contentType === 'application/pdf' ||
    contentType.includes('document') ||
    contentType.startsWith('text/')
  ) {
    return FileText
  }

  return File
}

const formatSize = (bytes) => {
  if (!bytes) return ''

  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`

  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

// Renders the first page of a PDF into a canvas.
const PdfThumbnail = ({ url, filename }) => {
  const [loading, setLoading] = useState(true)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let cancelled = false
    let pdfDocument = null
    let renderTask = null

    const canvas = canvasRef.current

    const renderPdf = async () => {
      if (!canvas || !url) return

      try {
        setLoading(true)
        setFailed(false)

        const loadingTask = pdfjsLib.getDocument(url)
        pdfDocument = await loadingTask.promise

        if (cancelled) return

        const page = await pdfDocument.getPage(1)

        if (cancelled) return

        const baseViewport = page.getViewport({ scale: 1 })
        const targetWidth = 280
        const scale = targetWidth / baseViewport.width
        const viewport = page.getViewport({ scale })

        const outputScale = Math.min(window.devicePixelRatio || 1, 2)

        canvas.width = Math.floor(viewport.width * outputScale)
        canvas.height = Math.floor(viewport.height * outputScale)

        canvas.style.width = `${viewport.width}px`
        canvas.style.height = `${viewport.height}px`

        const context = canvas.getContext('2d')

        renderTask = page.render({
          canvasContext: context,
          viewport,
          transform:
            outputScale !== 1
              ? [outputScale, 0, 0, outputScale, 0, 0]
              : null,
        })

        await renderTask.promise

        if (!cancelled) {
          setLoading(false)
        }
      } catch (error) {
        if (!cancelled && error.name !== 'RenderingCancelledException') {
          console.error('PDF preview failed:', error)
          setFailed(true)
          setLoading(false)
        }
      }
    }

    renderPdf()

    return () => {
      cancelled = true
      renderTask?.cancel()
      pdfDocument?.destroy()
    }
  }, [url])

  return (
    <div className="relative flex min-h-[150px] max-h-[260px] w-full items-center justify-center overflow-hidden bg-[#eeeeee]">
      <canvas
        ref={setCanvasRef}
        className={`max-h-[260px] max-w-full object-contain shadow-sm ${
          loading || failed ? 'hidden' : ''
        }`}
      />

      {loading && (
        <div className="flex items-center gap-2 py-12 text-xs text-black/45">
          <Loader2 size={16} className="animate-spin" />
          Rendering PDF preview...
        </div>
      )}

      {failed && (
        <div className="flex flex-col items-center gap-2 py-10 text-black/45">
          <FileText size={30} />
          <span className="text-xs">Preview unavailable</span>
        </div>
      )}
    </div>
  )
}

// Canvas ref helper component


function PdfPreview({ url, filename }) {
  const canvasRef = useRef(null)
  const [status, setStatus] = useState('loading')

  useEffect(() => {
    let cancelled = false
    let pdfDocument = null
    let renderTask = null

    const renderPdf = async () => {
      try {
        setStatus('loading')

        const response = await fetch(url, {
          credentials: 'include',
        })

        if (!response.ok) {
          throw new Error(`PDF fetch failed: ${response.status}`)
        }

        const bytes = await response.arrayBuffer()
        if (cancelled) return

        const loadingTask = pdfjsLib.getDocument({
          data: new Uint8Array(bytes),
        })

        pdfDocument = await loadingTask.promise
        if (cancelled) return

        const page = await pdfDocument.getPage(1)
        if (cancelled) return

        const canvas = canvasRef.current
        if (!canvas) return

        const baseViewport = page.getViewport({ scale: 1 })

        // Fit the entire first page inside a 280 × 220 preview.
        const scale = Math.min(
          280 / baseViewport.width,
          220 / baseViewport.height,
          1.5,
        )

        const viewport = page.getViewport({ scale })
        const pixelRatio = Math.min(window.devicePixelRatio || 1, 2)

        canvas.width = Math.floor(viewport.width * pixelRatio)
        canvas.height = Math.floor(viewport.height * pixelRatio)

        canvas.style.width = `${viewport.width}px`
        canvas.style.height = `${viewport.height}px`

        renderTask = page.render({
          canvasContext: canvas.getContext('2d'),
          viewport,
          transform: pixelRatio !== 1
            ? [pixelRatio, 0, 0, pixelRatio, 0, 0]
            : null,
          background: '#ffffff',
        })

        await renderTask.promise

        if (!cancelled) setStatus('ready')
      } catch (error) {
        if (!cancelled) {
          console.error('PDF preview failed:', error)
          setStatus('error')
        }
      }
    }

    renderPdf()

    return () => {
      cancelled = true
      renderTask?.cancel()
      pdfDocument?.destroy()
    }
  }, [url])

  return (
    <div className="flex h-[220px] w-full items-center justify-center overflow-hidden bg-[#e8e8e8]">
      <canvas
        ref={canvasRef}
        aria-label={`First page of ${filename}`}
        className={status === 'ready' ? 'max-h-full max-w-full object-contain shadow-md' : 'hidden'}
      />

      {status === 'loading' && (
        <div className="flex flex-col items-center gap-2 text-xs text-black/45">
          <Loader2 size={20} className="animate-spin" />
          Rendering PDF...
        </div>
      )}

      {status === 'error' && (
        <div className="flex flex-col items-center gap-2 text-xs text-black/45">
          <FileText size={32} />
          Preview unavailable
        </div>
      )}
    </div>
  )
}



const MessageAttachments = ({
  attachmentIds = EMPTY_IDS,
  previewAttachments = [],
}) => {
  const [files, setFiles] = useState([])
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    let cancelled = false
    const objectUrls = []

    const loadAttachments = async () => {
      if (!attachmentIds.length) {
        setFiles([])
        return
      }

      setLoading(true)

      try {
        const loadedFiles = await Promise.all(
          attachmentIds.map(async (id) => {
            try {
              const response = await fetch(
                `${API_BASE}/api/attachments/${encodeURIComponent(id)}/content`,
                { credentials: 'include' },
              )

              if (!response.ok) {
                throw new Error(`Attachment fetch failed: ${response.status}`)
              }

              const blob = await response.blob()

              const contentType =
                response.headers.get('content-type')?.split(';')[0].trim() ||
                blob.type ||
                'application/octet-stream'

              const url = URL.createObjectURL(blob)

              if (cancelled) {
                URL.revokeObjectURL(url)
                return null
              }

              objectUrls.push(url)

              const metadata = previewAttachments.find(
                (attachment) => attachment.attachmentId === id,
              )

              return {
                id,
                url,
                contentType,
                filename:
                  metadata?.originalFilename ||
                  metadata?.filename ||
                  getFilename(
                    response.headers.get('content-disposition'),
                    id,
                    contentType,
                  ),
                size: metadata?.size || blob.size,
              }
            } catch (error) {
              console.error('Failed to load attachment:', id, error)
              return null
            }
          }),
        )

        if (!cancelled) {
          setFiles(loadedFiles.filter(Boolean))
        }
      } finally {
        if (!cancelled) setLoading(false)
      }
    }

    loadAttachments()

    return () => {
      cancelled = true
      objectUrls.forEach((url) => URL.revokeObjectURL(url))
    }
  }, [attachmentIds, previewAttachments])

  // Local previews are used before the backend upload finishes.
  const localPreviews = previewAttachments
    .filter((attachment) => attachment.previewUrl)
    .map((attachment) => ({
      id: attachment.localId,
      url: attachment.previewUrl,
      filename:
        attachment.filename ||
        attachment.originalFilename ||
        'Message attachment',
      contentType: attachment.file?.type || attachment.contentType || '',
      size: attachment.file?.size || attachment.size || 0,
      local: true,
    }))

  const displayedFiles = files.length ? files : localPreviews

  if (!displayedFiles.length && !loading) return null

  return (
    <div className="mb-3 flex flex-wrap gap-3">
      
      {displayedFiles.map((file) => {
        const isImage = file.contentType.startsWith('image/')
        const isPdf = file.contentType === 'application/pdf'
        const Icon = getFileIcon(file.contentType)

        return (
          <div
            key={file.id}
            className="w-[280px] max-w-full overflow-hidden rounded-xl border border-white/10 bg-[#171717] shadow-sm"
          >
            {/* FIXED-SIZE PREVIEW */}
            <div className="h-[220px] w-full overflow-hidden bg-[#242424]">
              {isImage ? (
                <a
                  href={file.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="flex h-full w-full items-center justify-center"
                >
                  <img
                    src={file.url}
                    alt={file.filename}
                    className="h-full w-full object-contain"
                  />
                </a>
              ) : isPdf ? (
                <a
                  href={file.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="block h-full w-full"
                  title="Open full PDF"
                >
                  <PdfPreview
                    url={file.url}
                    filename={file.filename}
                  />
                </a>
              ) : (
                <a
                  href={file.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="flex h-full w-full flex-col items-center justify-center gap-3 text-white/40 transition hover:bg-white/[0.03]"
                >
                  <Icon size={42} />
                  <span className="text-xs">Preview unavailable</span>
                </a>
              )}
            </div>

            {/* CONSISTENT FILE DETAILS */}
            <div className="flex min-h-[68px] items-center gap-3 border-t border-white/10 px-3 py-3 text-white">
              <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-white/[0.07] text-white/70">
                <Icon size={19} />
              </div>

              <div className="min-w-0 flex-1">
                <p className="truncate text-xs font-medium">
                  {file.filename}
                </p>

                <p className="mt-1 text-[10px] text-white/40">
                  {isImage ? 'Image' : isPdf ? 'PDF document' : file.contentType || 'Document'}
                  {file.size ? ` · ${formatSize(file.size)}` : ''}
                </p>
              </div>

              <a
                href={file.url}
                target="_blank"
                rel="noopener noreferrer"
                title="Open attachment"
                className="rounded-md p-2 text-white/50 transition hover:bg-white/10 hover:text-white"
              >
                <ExternalLink size={15} />
              </a>

              <a
                href={file.url}
                download={file.filename}
                title="Download attachment"
                className="rounded-md p-2 text-white/50 transition hover:bg-white/10 hover:text-white"
              >
                <Download size={15} />
              </a>
            </div>
          </div>
        )
      })}


      {loading && displayedFiles.length === 0 && (
        <div className="flex items-center gap-2 rounded-xl border border-black/10 bg-white px-4 py-3 text-xs text-black/50">
          <Loader2 size={15} className="animate-spin" />
          Loading attachments...
        </div>
      )}
    </div>
  )
}

export default MessageAttachments
