
import React, { useCallback, useEffect, useMemo, useState } from 'react'
import {
  Images,
  Search,
  Trash2,
  X,
  RefreshCw,
  Image as ImageIcon,
  ChevronLeft,
  ChevronRight,
} from 'lucide-react'

import { API_BASE } from '../../config'
import { getCsrfHeaders } from '../../lib/csrf'

const Library = () => {
  const [attachments, setAttachments] = useState([])
  const [search, setSearch] = useState('')
  const [selectedImage, setSelectedImage] = useState(null)

  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [deletingId, setDeletingId] = useState(null)

  // Load attachments and their image previews
  const loadLibrary = useCallback(async () => {
    setLoading(true)
    setError('')

    let objectUrls = []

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

      const images = (Array.isArray(data) ? data : []).filter(
        (item) => item.contentType?.startsWith('image/'),
      )

      const results = await Promise.all(
        images.map(async (item) => {
          try {
            const imageResponse = await fetch(
              `${API_BASE}/api/attachments/${encodeURIComponent(item.id)}/content`,
              { credentials: 'include' },
            )

            if (!imageResponse.ok) {
              throw new Error('Could not load image.')
            }

            const blob = await imageResponse.blob()
            const imageUrl = URL.createObjectURL(blob)

            objectUrls.push(imageUrl)

            return { ...item, imageUrl }
          } catch {
            return { ...item, imageUrl: null }
          }
        }),
      )

      setAttachments((previous) => {
        previous.forEach((item) => {
          if (item.imageUrl) URL.revokeObjectURL(item.imageUrl)
        })

        return results
      })
    } catch (err) {
      objectUrls.forEach((url) => URL.revokeObjectURL(url))
      setError(err.message || 'Something went wrong.')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    loadLibrary()

    return () => {
      // Revoke temporary image URLs when the page unmounts.
      setAttachments((previous) => {
        previous.forEach((item) => {
          if (item.imageUrl) URL.revokeObjectURL(item.imageUrl)
        })
        return previous
      })
    }
  }, [loadLibrary])

  // Format file size
  const formatSize = (bytes) => {
    if (bytes < 1024) return `${bytes} B`
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
  }

  // Format upload date
  const formatDate = (date) => {
    if (!date) return 'Unknown date'

    return new Date(date).toLocaleDateString(undefined, {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
    })
  }

  // Search images by filename
  const filteredImages = useMemo(() => {
    const query = search.trim().toLowerCase()

    return attachments
      .filter((item) =>
        item.originalFilename?.toLowerCase().includes(query),
      )
      .sort(
        (a, b) =>
          new Date(b.createdAt || 0).getTime() -
          new Date(a.createdAt || 0).getTime(),
      )
  }, [attachments, search])

  // Close preview
  const closePreview = useCallback(() => {
    setSelectedImage(null)
  }, [])

  // Navigate between images in preview
  const navigatePreview = useCallback(
    (direction) => {
      if (!selectedImage || filteredImages.length === 0) return

      const currentIndex = filteredImages.findIndex(
        (item) => item.id === selectedImage.id,
      )

      if (currentIndex === -1) return

      const nextIndex =
        (currentIndex + direction + filteredImages.length) %
        filteredImages.length

      setSelectedImage(filteredImages[nextIndex])
    },
    [selectedImage, filteredImages],
  )

  // Keyboard controls for preview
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

  // Delete attachment
  const deleteImage = async (attachment) => {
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
          data.message || data.error || 'Could not delete this image.',
        )
      }

      if (attachment.imageUrl) {
        URL.revokeObjectURL(attachment.imageUrl)
      }

      setAttachments((previous) =>
        previous.filter((item) => item.id !== attachment.id),
      )

      if (selectedImage?.id === attachment.id) {
        setSelectedImage(null)
      }
    } catch (err) {
      setError(err.message || 'Failed to delete image.')
    } finally {
      setDeletingId(null)
    }
  }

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
            All your uploaded images, in one place.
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
            placeholder="Search your images..."
            className="w-full bg-transparent text-sm outline-none placeholder:text-white/25"
          />
        </div>

        <p className="text-xs text-white/40">
          {filteredImages.length} of {attachments.length} images
        </p>
      </div>

      {/* ERROR */}
      {error && (
        <div className="mb-5 shrink-0 rounded-xl border border-red-500/20 bg-red-500/10 p-4 text-sm text-red-400">
          {error}
        </div>
      )}

      {/* IMAGE CONTENT */}
      <div className="min-h-0 flex-1 overflow-y-auto pb-6">

        {loading ? (
          <div className="flex min-h-[300px] items-center justify-center gap-3 text-sm text-white/40">
            <div className="h-4 w-4 animate-spin rounded-full border-2 border-white/10 border-t-white" />
            Loading your images...
          </div>
        ) : filteredImages.length === 0 ? (
          <div className="flex min-h-[350px] flex-col items-center justify-center text-center">
            <div className="mb-4 rounded-2xl border border-white/10 bg-white/[0.03] p-5">
              <ImageIcon size={28} className="text-white/30" />
            </div>

            <h2 className="text-base font-medium text-white/80">
              {search ? 'No matching images' : 'Your library is empty'}
            </h2>

            <p className="mt-2 max-w-sm text-sm text-white/35">
              {search
                ? 'Try searching with another filename.'
                : 'Images you upload in your conversations will appear here.'}
            </p>
          </div>
        ) : (
          <div className="grid grid-cols-3 gap-3 sm:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6 2xl:grid-cols-7">
            {filteredImages.map((item) => (
              <div
                key={item.id}
                className="group overflow-hidden rounded-xl border border-white/[0.07] bg-white/[0.025] transition hover:border-white/20"
              >
                {/* THUMBNAIL */}
                <button
                  type="button"
                  onClick={() => setSelectedImage(item)}
                  className="relative block aspect-square w-full overflow-hidden bg-white/[0.04]"
                  title="Preview image"
                >
                  {item.imageUrl ? (
                    <img
                      src={item.imageUrl}
                      alt={item.originalFilename}
                      loading="lazy"
                      className="h-full w-full object-cover transition duration-300 group-hover:scale-105"
                    />
                  ) : (
                    <div className="flex h-full items-center justify-center text-white/25">
                      <ImageIcon size={25} />
                    </div>
                  )}
                </button>

                {/* IMAGE DETAILS */}
                <div className="flex items-center justify-between gap-1 p-2.5">
                  <div className="min-w-0">
                    <p className="truncate text-[11px] font-medium text-white/80">
                      {item.originalFilename}
                    </p>

                    <p className="mt-1 text-[9px] text-white/35">
                      {formatDate(item.createdAt)}
                    </p>
                  </div>

                  <button
                    type="button"
                    onClick={() => deleteImage(item)}
                    disabled={deletingId === item.id}
                    title="Delete image"
                    className="shrink-0 rounded-lg p-2 text-white/30 transition hover:bg-red-500/10 hover:text-red-400 disabled:opacity-40"
                  >
                    <Trash2 size={13} />
                  </button>
                </div>
              </div>
            ))}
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
            {/* MODAL HEADER */}
            <div className="flex shrink-0 items-center justify-between border-b border-white/10 px-5 py-4">
              <div className="min-w-0">
                <h3 className="truncate text-sm font-medium text-white">
                  {selectedImage.originalFilename}
                </h3>

                <p className="mt-1 text-xs text-white/40">
                  {formatDate(selectedImage.createdAt)} ·{' '}
                  {formatSize(selectedImage.size)}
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

            {/* IMAGE VIEWER */}
            <div className="relative flex min-h-0 flex-1 items-center justify-center overflow-auto bg-black/40 p-6">
              {selectedImage.imageUrl ? (
                <img
                  src={selectedImage.imageUrl}
                  alt={selectedImage.originalFilename}
                  className="max-h-[70vh] max-w-full rounded-lg object-contain"
                />
              ) : (
                <p className="text-sm text-white/40">
                  Image preview unavailable.
                </p>
              )}

              {/* PREVIOUS IMAGE */}
              {filteredImages.length > 1 && (
                <>
                  <button
                    type="button"
                    onClick={() => navigatePreview(-1)}
                    title="Previous image"
                    className="absolute left-4 rounded-full border border-white/10 bg-black/60 p-3 text-white/70 transition hover:bg-white/15 hover:text-white"
                  >
                    <ChevronLeft size={20} />
                  </button>

                  {/* NEXT IMAGE */}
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

            {/* MODAL FOOTER */}
            <div className="flex shrink-0 items-center justify-between border-t border-white/10 px-5 py-4">
              <p className="text-xs text-white/35">
                {filteredImages.findIndex(
                  (item) => item.id === selectedImage.id,
                ) + 1}{' '}
                of {filteredImages.length}
              </p>

              <button
                type="button"
                onClick={() => deleteImage(selectedImage)}
                disabled={deletingId === selectedImage.id}
                className="flex items-center gap-2 rounded-lg bg-red-500/10 px-4 py-2.5 text-xs font-medium text-red-400 transition hover:bg-red-500/20 disabled:opacity-40"
              >
                <Trash2 size={14} />
                {deletingId === selectedImage.id
                  ? 'Deleting...'
                  : 'Delete image'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

export default Library
