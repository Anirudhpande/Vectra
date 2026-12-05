
import { useEffect, useState } from 'react'
import { API_BASE } from '../../../../config'

const EMPTY_IDS = []

const MessageAttachments = ({
  attachmentIds = EMPTY_IDS,
  previewAttachments = [],
}) => {
  const [images, setImages] = useState([])

  useEffect(() => {
    let cancelled = false
    const objectUrls = []

    const loadImages = async () => {
      setImages([])

      if (!attachmentIds.length) return

      try {
        const loadedImages = await Promise.all(
          attachmentIds.map(async (id) => {
            try {
              const response = await fetch(
                `${API_BASE}/api/attachments/${encodeURIComponent(id)}/content`,
                { credentials: 'include' },
              )

              if (!response.ok) {
                throw new Error(`Image fetch failed: ${response.status}`)
              }

              const blob = await response.blob()
              const url = URL.createObjectURL(blob)
              objectUrls.push(url)

              return { id, url }
            } catch (error) {
              console.error('Failed to load attachment:', id, error)
              return null
            }
          }),
        )

        if (!cancelled) {
          setImages(loadedImages.filter(Boolean))
        }
      } catch (error) {
        console.error('Failed to load message attachments:', error)
      }
    }

    loadImages()

    return () => {
      cancelled = true
      objectUrls.forEach((url) => URL.revokeObjectURL(url))
    }
  }, [attachmentIds])

  // Show local previews immediately while the message is being uploaded.
  // Once the message is reloaded, attachmentIds will provide the stored images.
  const previews = previewAttachments
    .filter((attachment) => attachment.previewUrl)
    .map((attachment) => ({
      id: attachment.localId,
      url: attachment.previewUrl,
      filename: attachment.filename,
    }))

  const displayedImages = previews.length ? previews : images

  if (!displayedImages.length) return null

  return (
    <div className="mb-3 flex flex-wrap gap-2">
      {displayedImages.map((image) => (
        <img
          key={image.id}
          src={image.url}
          alt={image.filename || 'Message attachment'}
          className="max-h-64 max-w-full rounded-xl border border-black/10 object-contain"
        />
      ))}
    </div>
  )
}

export default MessageAttachments
