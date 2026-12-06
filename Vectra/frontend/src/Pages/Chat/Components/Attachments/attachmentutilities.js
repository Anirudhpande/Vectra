
export const MAX_FILE_SIZE = 10 * 1024 * 1024 // 10 MB
export const MAX_IMAGE_SIZE = MAX_FILE_SIZE // Backwards compatibility
export const MAX_ATTACHMENTS = 5

export const SUPPORTED_EXTENSIONS = [
  // Documents
  'pdf',
  'docx',
  'xlsx',

  // Text and data
  'txt',
  'md',
  'csv',
  'json',
  'xml',
  'yaml',
  'yml',
  'properties',
  'log',

  // Code
  'java',
  'py',
  'js',
  'jsx',
  'ts',
  'tsx',
  'html',
  'css',
  'sql',
  'c',
  'cpp',
  'h',
  'hpp',
  'cs',
  'go',
  'rs',
  'php',
  'sh',
]

export const ACCEPTED_FILE_TYPES = [
  'image/*',
  ...SUPPORTED_EXTENSIONS.map((extension) => `.${extension}`),
].join(',')

export const validateFiles = (files) => {
  const validFiles = []
  const errors = []

  for (const file of Array.from(files || [])) {
    const extension = file.name.split('.').pop()?.toLowerCase()
    const isImage = file.type?.startsWith('image/')
    const isSupportedDocument = SUPPORTED_EXTENSIONS.includes(extension)

    if (!isImage && !isSupportedDocument) {
      errors.push(`${file.name}: This file type is not supported.`)
      continue
    }

    if (file.size > MAX_FILE_SIZE) {
      errors.push(`${file.name}: File must be smaller than 10 MB.`)
      continue
    }

    if (file.size === 0) {
      errors.push(`${file.name}: Empty files cannot be attached.`)
      continue
    }

    validFiles.push(file)
  }

  return { validFiles, errors }
}

// Backwards compatibility for existing imports
export const validateImageFiles = validateFiles

export const createPreviewUrl = (file) => {
  if (!file.type?.startsWith('image/')) return null
  return URL.createObjectURL(file)
}

export const revokePreviewUrl = (url) => {
  if (url) {
    URL.revokeObjectURL(url)
  }
}

export const formatFileSize = (bytes) => {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`

  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}
