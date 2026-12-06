
import {
  FileText,
  FileSpreadsheet,
  FileCode,
  File,
  Image as ImageIcon,
  X,
} from 'lucide-react'

import { formatFileSize } from './attachmentutilities'

function getFileIcon(filename = '') {
  const extension = filename.split('.').pop()?.toLowerCase()

  if (['xlsx', 'xls', 'csv'].includes(extension)) {
    return FileSpreadsheet
  }

  if (
    ['java', 'py', 'js', 'jsx', 'ts', 'tsx', 'html', 'css',
      'sql', 'c', 'cpp', 'h', 'hpp', 'cs', 'go', 'rs', 'php', 'sh'].includes(extension)
  ) {
    return FileCode
  }

  if (
    ['pdf', 'doc', 'docx', 'txt', 'md', 'rtf'].includes(extension)
  ) {
    return FileText
  }

  return File
}

function AttachmentPreview({ attachments = [], onRemove }) {
  if (!attachments.length) return null

  return (
    <div className="mb-3 flex flex-wrap gap-3">
      {attachments.map((attachment) => {
        const file = attachment.file

        const filename =
          file?.name || attachment.originalFilename || 'Untitled file'

        const contentType =
          file?.type || attachment.contentType || ''

        const size = file?.size ?? attachment.size ?? 0

        const isImage = contentType.startsWith('image/')

        const FileIcon = isImage
          ? ImageIcon
          : getFileIcon(filename)

        return (
          <div
            key={attachment.localId}
            className="group relative flex max-w-[220px] items-center gap-3 overflow-hidden rounded-xl border border-white/10 bg-white/[0.04] p-2"
          >
            {isImage && attachment.previewUrl ? (
              <img
                src={attachment.previewUrl}
                alt={filename}
                className="h-14 w-14 shrink-0 rounded-lg object-cover"
              />
            ) : (
              <div className="flex h-14 w-14 shrink-0 items-center justify-center rounded-lg bg-white/[0.07] text-white/65">
                <FileIcon size={25} />
              </div>
            )}

            <div className="min-w-0 flex-1">
              <p className="truncate text-xs font-medium text-white/85">
                {filename}
              </p>

              <p className="mt-1 text-[10px] text-white/35">
                {formatFileSize(size)}
              </p>

              {attachment.attachmentId && (
                <p className="mt-1 text-[9px] text-emerald-400/80">
                  From library
                </p>
              )}
            </div>

            <button
              type="button"
              onClick={() => onRemove?.(attachment.localId)}
              aria-label={`Remove ${filename}`}
              className="absolute right-1 top-1 flex h-6 w-6 items-center justify-center rounded-full bg-black/80 text-white/60 opacity-0 transition hover:bg-red-500 hover:text-white group-hover:opacity-100 focus:opacity-100"
            >
              <X size={13} />
            </button>
          </div>
        )
      })}
    </div>
  )
}

export default AttachmentPreview
