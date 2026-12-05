
import { useCallback, useEffect, useState } from 'react'
import { API_BASE } from '../../config'
import { getCsrfHeaders } from '../../lib/csrf'
import {
  Images,
  Search,
  Trash2,
  X,
  RefreshCw,
  Image as ImageIcon,
} from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { ArrowLeft } from 'lucide-react'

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

    const objectUrls = []

    try {
      const response = await fetch(`${API_BASE}/api/attachments`, {
        credentials: 'include',
      })

      if (!response.ok) {
        throw new Error('Failed to load your library.')
      }

      const data = await response.json()

      // Only show images in the library.
      const images = (Array.isArray(data) ? data : []).filter(
        (item) => item.contentType?.startsWith('image/')
      )

      // Fetch image content from GridFS.
      const results = await Promise.all(
        images.map(async (item) => {
          try {
            const imageResponse = await fetch(
              `${API_BASE}/api/attachments/${encodeURIComponent(item.id)}/content`,
              { credentials: 'include' }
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
        })
      )

      setAttachments(results)

      return objectUrls
    } catch (err) {
      objectUrls.forEach(URL.revokeObjectURL)
      setError(err.message || 'Something went wrong.')
      return null
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    let urls = []

    loadLibrary().then((result) => {
      if (result) urls = result
    })

    return () => {
      urls.forEach(URL.revokeObjectURL)
    }
  }, [loadLibrary])

  const deleteImage = async (attachment) => {
    const confirmed = window.confirm(
      `Delete "${attachment.originalFilename}"? This cannot be undone.`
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
        }
      )

      if (!response.ok) {
        throw new Error('Could not delete this image.')
      }

      if (selectedImage?.id === attachment.id) {
        setSelectedImage(null)
      }

      setAttachments((previous) => {
        if (attachment.imageUrl) {
          URL.revokeObjectURL(attachment.imageUrl)
        }

        return previous.filter((item) => item.id !== attachment.id)
      })
    } catch (err) {
      setError(err.message || 'Failed to delete image.')
    } finally {
      setDeletingId(null)
    }
  }

  const filteredImages = attachments.filter((item) =>
    item.originalFilename.toLowerCase().includes(search.toLowerCase())
  )

  const formatSize = (bytes) => {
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

  return (
    <div className="min-h-screen bg-[#0A0A0A] px-6 py-8 text-white md:px-10">

      {/* HEADER */}
      <div className="mb-8 flex items-center justify-between">
        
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
          onClick={loadLibrary}
          disabled={loading}
          title="Refresh library"
          className="rounded-lg border border-white/10 p-3 text-white/50 transition hover:bg-white/5 hover:text-white disabled:opacity-40"
        >
          <RefreshCw size={17} className={loading ? 'animate-spin' : ''} />
        </button>
      </div>

      {/* SEARCH AND COUNT */}
      <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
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
          {attachments.length} images
        </p>
      </div>

      {/* ERROR */}
      {error && (
        <div className="mb-5 rounded-xl border border-red-500/20 bg-red-500/10 p-4 text-sm text-red-400">
          {error}
        </div>
      )}

      {/* LOADING */}
      {loading ? (
        <div className="flex min-h-[300px] items-center justify-center gap-3 text-sm text-white/40">
          <div className="h-4 w-4 animate-spin rounded-full border-2 border-white/10 border-t-white" />
          Loading your images...
        </div>
      ) : filteredImages.length === 0 ? (
        /* EMPTY STATE */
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
        /* IMAGE GRID */
        <div className="grid grid-cols-2 gap-4 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
          {filteredImages.map((item) => (
            <div
              key={item.id}
              className="group overflow-hidden rounded-xl border border-white/[0.07] bg-white/[0.025] transition hover:border-white/20"
            >
              <button
                type="button"
                onClick={() => setSelectedImage(item)}
                className="relative block aspect-square w-full overflow-hidden bg-white/[0.04]"
              >
                {item.imageUrl ? (
                  <img
                    src={item.imageUrl}
                    alt={item.originalFilename}
                    className="h-full w-full object-cover transition duration-300 group-hover:scale-105"
                  />
                ) : (
                  <div className="flex h-full items-center justify-center text-white/25">
                    <ImageIcon size={28} />
                  </div>
                )}
              </button>

              <div className="flex items-center justify-between gap-2 p-3">
                <div className="min-w-0">
                  <p className="truncate text-xs font-medium text-white/80">
                    {item.originalFilename}
                  </p>

                  <p className="mt-1 text-[10px] text-white/35">
                    {formatDate(item.createdAt)} · {formatSize(item.size)}
                  </p>
                </div>

                <button
                  type="button"
                  onClick={() => deleteImage(item)}
                  disabled={deletingId === item.id}
                  title="Delete image"
                  className="shrink-0 rounded-lg p-2 text-white/30 opacity-100 transition hover:bg-red-500/10 hover:text-red-400 disabled:opacity-40 sm:opacity-0 sm:group-hover:opacity-100"
                >
                  <Trash2 size={14} />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* IMAGE PREVIEW MODAL */}
      {selectedImage && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/85 p-4 backdrop-blur-sm"
          onClick={() => setSelectedImage(null)}
        >
          <div
            className="relative w-full max-w-4xl overflow-hidden rounded-2xl border border-white/10 bg-[#111111]"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="flex items-center justify-between border-b border-white/10 p-4">
              <div className="min-w-0">
                <p className="truncate text-sm font-medium">
                  {selectedImage.originalFilename}
                </p>
                <p className="mt-1 text-xs text-white/40">
                  {formatDate(selectedImage.createdAt)} · {formatSize(selectedImage.size)}
                </p>
              </div>

              <button
                onClick={() => setSelectedImage(null)}
                className="rounded-lg p-2 text-white/50 hover:bg-white/10 hover:text-white"
              >
                <X size={18} />
              </button>
            </div>

            <div className="flex max-h-[75vh] items-center justify-center bg-black/40 p-4">
              {selectedImage.imageUrl ? (
                <img
                  src={selectedImage.imageUrl}
                  alt={selectedImage.originalFilename}
                  className="max-h-[65vh] max-w-full rounded-lg object-contain"
                />
              ) : (
                <p className="text-sm text-white/40">
                  Image preview unavailable.
                </p>
              )}
            </div>

            <div className="flex justify-end border-t border-white/10 p-4">
              <button
                onClick={() => deleteImage(selectedImage)}
                disabled={deletingId === selectedImage.id}
                className="flex items-center gap-2 rounded-lg bg-red-500/10 px-4 py-2.5 text-xs font-medium text-red-400 transition hover:bg-red-500/20 disabled:opacity-40"
              >
                <Trash2 size={14} />
                Delete image
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

export default Library
