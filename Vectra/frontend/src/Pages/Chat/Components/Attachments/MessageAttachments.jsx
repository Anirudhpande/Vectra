
import { useEffect, useState } from 'react'
import {
  FileText,
  FileImage,
  File,
  ExternalLink,
  Download,
} from 'lucide-react'
import { API_BASE } from '../../../../config'

const EMPTY_IDS = []

const getFilename = (contentDisposition, id, contentType) => {
  if (contentDisposition) {
    const encoded = contentDisposition.match(/filename\*=UTF-8''([^;]+)/i)

    if (encoded?.[1]) {
      return decodeURIComponent(encoded[1])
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

const getFileIcon = (contentType) => {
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

const MessageAttachments = ({
  attachmentIds = EMPTY_IDS,
  previewAttachments = [],
}) => {
  const [files, setFiles] = useState([])

  useEffect(() => {
    let cancelled = false
    const objectUrls = []

    const loadAttachments = async () => {
      setFiles([])

      if (!attachmentIds.length) return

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
              response.headers.get('content-type')?.split(';')[0].trim()
              || blob.type
              || 'application/octet-stream'

            const url = URL.createObjectURL(blob)

            if (cancelled) {
              URL.revokeObjectURL(url)
              return null
            }

            objectUrls.push(url)

            return {
              id,
              url,
              contentType,
              filename: getFilename(
                response.headers.get('content-disposition'),
                id,
                contentType,
              ),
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
    }

    loadAttachments()

    return () => {
      cancelled = true
      objectUrls.forEach((url) => URL.revokeObjectURL(url))
    }
  }, [attachmentIds])

  // Local previews are used before the backend upload finishes.
  const previews = previewAttachments
    .filter((attachment) => attachment.previewUrl)
    .map((attachment) => ({
      id: attachment.localId,
      url: attachment.previewUrl,
      filename: attachment.filename,
      contentType: attachment.file?.type || '',
      local: true,
    }))

  const displayedFiles = previews.length ? previews : files

  if (!displayedFiles.length) return null

  return (
    <div className="mb-3 flex flex-wrap gap-2">
      {displayedFiles.map((file) => {
        const isImage = file.contentType.startsWith('image/')
        const Icon = getFileIcon(file.contentType)

        if (isImage) {
          return (
            <a
              key={file.id}
              href={file.url}
              target="_blank"
              rel="noopener noreferrer"
              className="block max-w-full"
            >
              <img
                src={file.url}
                alt={file.filename || 'Message attachment'}
                className="max-h-64 max-w-full rounded-xl border border-black/10 object-contain"
              />
            </a>
          )
        }

        return (
          <div
            key={file.id}
            className="flex min-w-[190px] max-w-[280px] items-center gap-3 rounded-xl border border-black/10 bg-black/[0.04] px-3 py-3"
          >
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-black/[0.06]">
              <Icon size={21} />
            </div>

            <div className="min-w-0 flex-1">
              <p className="truncate text-xs font-medium">
                {file.filename}
              </p>
              <p className="mt-1 text-[10px] opacity-50">
                {file.contentType || 'Document'}
              </p>
            </div>

            <a
              href={file.url}
              target="_blank"
              rel="noopener noreferrer"
              title="Open attachment"
              className="rounded-md p-1.5 transition hover:bg-black/10"
            >
              <ExternalLink size={15} />
            </a>

            <a
              href={file.url}
              download={file.filename}
              title="Download attachment"
              className="rounded-md p-1.5 transition hover:bg-black/10"
            >
              <Download size={15} />
            </a>
          </div>
        )
      })}
    </div>
  )
}

export default MessageAttachments
  