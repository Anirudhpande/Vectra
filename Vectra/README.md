# Vectra

## Public conversation import

Authenticated users can import public conversations from:

- ChatGPT: `https://chatgpt.com/share/<id>`
- Claude: `https://claude.ai/share/<id>`
- Gemini: `https://share.gemini.google/<id>`, `https://gemini.google.com/share/<id>`, or `https://g.co/gemini/share/<id>`

Use `POST /api/chats/import` with `{ "shareUrl": "..." }` and the existing authenticated browser session/CSRF token. Imports are assigned to the current user, preserve source timestamps on messages, and use Vectra import time for conversation timestamps. Repeating the same provider/share import for the same user returns the existing conversation through a MongoDB unique index.

The fetcher allows only approved HTTPS provider hosts, validates every redirect, rejects non-public IP ranges, enforces timeouts and a bounded response limit, and accepts only HTML or JSON media types. The current JDK HTTP client does not pin a validated DNS address through connection establishment; a hardened egress proxy or custom transport is required for a complete DNS-rebinding guarantee.

Imports are bounded by `vectra.import.max-response-bytes` (16 MiB by default). The limit applies to the downloaded provider response, including chunked responses without a `Content-Length` header; oversized responses fail without truncation. Messages are persisted as separate MongoDB documents, not embedded in the conversation document.

Run backend tests with `cd demo && ./mvnw test` and build the frontend with `cd frontend && npm run build`. Keep OAuth credentials and `MONGODB_URI` in environment variables; do not commit local secrets.
