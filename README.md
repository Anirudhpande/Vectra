# Vectra

**Bring your own API keys. Chat with any model. Keep your context.**

Vectra is a BYOK (Bring Your Own Key) AI chat application that brings multiple AI providers under one roof.

Connect your own API keys from OpenAI, Anthropic, Gemini, and Groq, choose the model you want, and start chatting. Vectra handles conversation history, context management, multimodal attachments, and model-specific token budgeting so you can focus on the conversation rather than the infrastructure behind it.

Your keys. Your bill. No markup.

> **Status:** Pre-launch, under active development.  
> **Target Launch:** January 1, 2027.

---

## Features

### Multi-Provider Support
- OpenAI, Anthropic, Gemini, and Groq behind a common provider interface.
- Switch between different providers and models.
- Retrieve models accessible through registered API keys.
- Provider-specific integrations abstracted behind a unified chat architecture.
- Provider-specific request and response handling.

### Bring Your Own Key (BYOK)
- Connect your own API keys.
- Manage credentials independently for each provider.
- Select which registered key and model to use.
- Pay AI providers directly without additional API markups.

### Multimodal Conversations
- Attach images to conversations.
- Upload and work with PDF documents.
- Process attachments as part of the conversation workflow.
- Support multiple attachments in a single message.
- Reuse previously uploaded files from the attachment library.
- Preview images and PDF documents directly in the interface.

### Image Generation
- Generate images directly through Vectra.
- Image generation integrations for OpenAI and Gemini.
- Dedicated image generation service and provider abstraction.
- Discover available image generation models.

### Attachment Library
- Centralized library for uploaded attachments.
- Persistent attachment storage using MongoDB GridFS.
- Upload, retrieve, preview, and delete attachments.
- Reuse existing attachments across conversations.
- User-scoped attachment access.

### Conversation Management
- Create and manage multiple conversations.
- Persistent chat history.
- Messages and conversations scoped to their respective owners.
- Retrieve previous conversations and continue where you left off.

### Conversation Import
- Import public shared conversations from ChatGPT, Claude, and Gemini.
- Automatically detect the provider from the shared conversation URL.
- Parse imported conversations and preserve their message content.
- Store imported conversations in Vectra so they can be continued using supported models.
- Prevent duplicate imports using provider and share-link identity.
- Track import lifecycle states to handle incomplete imports.
- Automatically recover abandoned imports through scheduled cleanup.
- Validate destination hosts and redirects when fetching shared conversations.
- Use DNS-pinned connections to reduce DNS rebinding and SSRF risks.

Imported conversations are stored independently in Vectra. Importing does not require the original provider's API key or invoke AI inference.

### Automatic Context Management
- Model-specific context window management.
- Token estimation and context budgeting.
- Automatic conversation summarization (compaction).
- Older conversation turns are summarized while recent messages are preserved.
- Designed to maintain conversation continuity across different models.

### Authentication and Security
- Google and GitHub OAuth authentication.
- Cookie-based session management.
- CSRF protection for state-changing requests.
- User-scoped resource access.
- Dedicated API credential management and encryption layer.
- Owner-scoped conversation and attachment access.
- Validation of external conversation import URLs and redirects.

---

## Roadmap

Vectra is actively evolving. The following features are planned for upcoming releases.

- [ ] **Audio Support:** Introduce audio input and output capabilities.
- [ ] **Free-Tier Onboarding:** Guides for obtaining free Gemini and Groq API keys, along with a capped trial experience.
- [ ] **Usage and Cost Tracking:** Track token consumption and estimated costs across providers.
- [ ] **Pro Subscription:** Introduce paid plans and payment integration.
- [ ] **Automatic Provider Fallback:** Automatically switch providers when a request fails.
- [ ] **Improved Context Management:** Further optimize context preservation, summarization, and cross-model conversation continuity.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4 |
| Security | Spring Security, OAuth2 Client |
| Frontend | React 19, Vite, React Router |
| Database | MongoDB |
| File Storage | MongoDB GridFS |
| Data Access | Spring Data MongoDB |
| PDF Rendering | PDF.js |
| Authentication | Google and GitHub OAuth2 |
| Session Management | Cookie-based sessions, CSRF protection |
| Build Tool | Maven |
| Package Management | npm |

---

## Architecture

Vectra follows a modular provider architecture designed to make integrating new AI providers straightforward.

The application consists of seven major components:

1. **Authentication Layer:** Handles user identity, OAuth authentication, and session management.
2. **Credential Management Layer:** Manages user-provided API keys and provider-specific credentials.
3. **Provider Integration Layer:** Provides a unified interface for communicating with different AI providers.
4. **Chat and Context Layer:** Handles conversations, message persistence, token estimation, context budgeting, and conversation compaction.
5. **Attachment Layer:** Handles file uploads, attachment resolution, document extraction, and persistent storage.
6. **Image Generation Layer:** Handles image generation requests through supported generation providers.
7. **Conversation Import Layer:** Fetches, identifies, parses, and persists conversations from supported public share links.

### Request Lifecycle

```text
                       USER
                         |
                         v
                   React Frontend
                         |
                         v
                   Spring Boot API
                         |
               +---------+---------+
               |                   |
               v                   v
        Authentication       Authorization
               |                   |
               +---------+---------+
                         |
                         v
                 Conversation Service
                         |
               +---------+---------+
               |                   |
               v                   v
         Context Manager      Attachment Resolver
               |                   |
        +------+------+       +----+-------+
        |      |      |       |            |
        v      v      v       v            v
      Token  Context Compaction Document  File Storage
      Budget         Service  Extraction   (GridFS)
        |      |      |
        +------+------+
               |
               v
        Provider Integration
               |
        +------+------+------+
        |      |      |      |
        v      v      v      v
      OpenAI Anthropic Gemini Groq
        |      |      |      |
        +------+------+------+
               |
               v
          AI Provider API
               |
               v
        Response Processing
               |
               v
        MongoDB Persistence
               |
               v
          React Frontend
```

Conversation import follows a separate flow:

```text
                 USER
                   |
                   v
             React Frontend
                   |
                   v
            Spring Boot API
                   |
                   v
         Conversation Import Service
                   |
                   v
         Share Provider Detection
                   |
                   v
            Share Page Fetcher
                   |
          +--------+--------+
          |                 |
          v                 v
     URL Validation    DNS Validation
          |                 |
          +--------+--------+
                   |
                   v
          DNS-Pinned HTTP Request
                   |
                   v
           Provider Parser
                   |
          +--------+--------+
          |        |        |
          v        v        v
        ChatGPT  Claude   Gemini
          |        |        |
          +--------+--------+
                   |
                   v
          Conversation Persistence
                   |
                   v
                MongoDB
```

Image generation follows a dedicated service and provider abstraction, with integrations for OpenAI and Gemini.

The provider integration layer abstracts provider-specific API communication, allowing the chat system to work with multiple providers through a common interface.

---

## How Context Management Works

Every AI model has a different context window and token limit.

Vectra manages this by estimating the number of tokens used in a conversation and comparing it against the context budget of the selected model.

When a conversation approaches its context limit:

1. The context manager calculates the available token budget.
2. Older conversation turns are selected for compaction.
3. A summary is generated to preserve important information from those turns.
4. Recent messages are retained verbatim.
5. The updated context is prepared for the next model request.

This allows conversations to continue beyond the practical limits of a model's context window.

It also makes switching between models with different context capacities more practical.

---

## Security Philosophy

Vectra follows a BYOK model: users bring their own API credentials and maintain their own relationships with AI providers.

The application is designed around the following principles:

- **User Isolation:** Credentials, conversations, and attachments are scoped to their respective owners.
- **Credential Protection:** API keys are handled through a dedicated credential-management and encryption layer.
- **Session Security:** Authentication uses cookie-based sessions with CSRF protection.
- **No Shared API Billing:** Users connect their own provider accounts and pay providers directly.
- **Minimal Exposure:** Provider credentials should never be exposed to the frontend or included in application logs.
- **Import Request Validation:** External share URLs, resolved IP addresses, and redirect destinations are validated before fetching.
- **DNS Pinning:** Validated DNS addresses are used for the actual outbound connection to reduce DNS rebinding risks.

Conversation import uses a recoverable persistence lifecycle to handle incomplete imports and abandoned operations. MongoDB persistence is not transactional, so recovery and cleanup mechanisms are used to handle partial failures.

Security is an ongoing development priority, particularly around credential storage, encryption, key handling, provider request execution, and external URL fetching.

---

## Getting Started

### Prerequisites

Make sure you have the following installed:

- Java 21
- Node.js 18+ and npm
- MongoDB (local installation or MongoDB Atlas)
- Maven (optional, Maven Wrapper is included)
- Google and/or GitHub OAuth application credentials

### 1. Clone the Repository

```bash
git clone https://github.com/Anirudhpande/Vectra.git
cd Vectra
```

### 2. Configure the Backend

The backend reads its configuration and secrets from environment variables.

| Variable | Purpose |
|---|---|
| `MONGODB_URI` | MongoDB connection string |
| `GOOGLE_CLIENT_ID` | Google OAuth client ID |
| `GOOGLE_CLIENT_SECRET` | Google OAuth client secret |
| `GITHUB_CLIENT_ID` | GitHub OAuth client ID |
| `GITHUB_CLIENT_SECRET` | GitHub OAuth client secret |

For local development, you can alternatively configure overrides in:

```text
demo/src/main/resources/application-local.properties
```

This file is gitignored and should not be committed.

Configure your OAuth redirect URIs:

**Google:**

```text
http://localhost:8080/login/oauth2/code/google
```

**GitHub:**

```text
http://localhost:8080/login/oauth2/code/github
```

> Never commit `.env` files, `application-local.properties`, real API keys, or other secrets. Use placeholder values in example configuration files.

### 3. Run the Backend

```bash
cd demo
./mvnw spring-boot:run
```

The backend starts at:

```text
http://localhost:8080
```

### 4. Run the Frontend

Open another terminal:

```bash
cd frontend
npm install
npm run dev
```

The frontend starts at:

```text
http://localhost:5173
```

To configure a different backend URL, set:

```env
VITE_API_BASE_URL=http://localhost:8080
```

### 5. Run Tests

```bash
cd demo
./mvnw test
```

---

## API Overview

All endpoints require an authenticated session except public routes.

State-changing requests require a CSRF token obtained from `GET /api/csrf`.

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/me` | Retrieve current user |
| `GET` | `/api/me/account` | Retrieve account details |
| `GET` | `/api/csrf` | Retrieve CSRF token |
| `POST` | `/api/credentials` | Register provider API key |
| `GET` | `/api/credentials` | List registered credentials |
| `GET` | `/api/credentials/{id}/models` | List models available for a key |
| `DELETE` | `/api/credentials/{id}` | Delete a credential |
| `POST` | `/api/chats` | Send a message or create a conversation |
| `GET` | `/api/chats` | List conversations |
| `GET` | `/api/chats/{conversationId}/messages` | Retrieve conversation messages |
| `DELETE` | `/api/chats/{conversationId}` | Delete a conversation |
| `POST` | `/api/attachments` | Upload an attachment |
| `GET` | `/api/attachments` | List user attachments |
| `GET` | `/api/attachments/{attachmentId}` | Retrieve attachment metadata |
| `GET` | `/api/attachments/{attachmentId}/content` | Retrieve attachment content |
| `DELETE` | `/api/attachments/{attachmentId}` | Delete an attachment |

Resources are always retrieved using both the resource ID and its owner.

This ensures that one user cannot access another user's credentials, conversations, or attachments.

---

## Design Principles

Vectra is being built around five fundamental ideas:

- **Provider Independence:** Switching between AI providers should not require switching applications.
- **User Ownership:** Users control their API credentials and provider selection.
- **Context Continuity:** Conversations should remain useful even when context windows differ between models.
- **Extensibility:** Adding another provider should require minimal changes to the existing architecture.
- **Transparency:** Users should have visibility into their API usage and costs.

---

## Current Development Status

Vectra is under active development.

| Component | Status |
|---|---|
| Google OAuth | Implemented |
| GitHub OAuth | Implemented |
| Authentication and Authorization | Implemented |
| Provider Credential Management | Implemented |
| Multi-Provider Integration | Implemented |
| Model Selection | Implemented |
| Conversation History | Implemented |
| Context Management | Implemented |
| Automatic Conversation Compaction | Implemented |
| Image Attachments | Implemented |
| PDF Attachments | Implemented |
| Attachment Library | Implemented |
| Document Extraction | Implemented |
| Image Generation | Implemented |
| Conversation Import (ChatGPT, Claude, Gemini) | Implemented |
| Import Lifecycle and Recovery | Implemented |
| DNS-Pinned Import Fetching | Implemented |
| Audio Support | Planned |
| Automatic Provider Fallback | Planned |
| Usage and Cost Analytics | Planned |
| Subscription and Billing | Planned |

*Implementation status does not imply that every edge case has comprehensive automated test coverage.*

---

## Launch

Vectra is targeting **January 1, 2027** for its public launch.

The primary focus before launch is:

- Completing the remaining core chat functionality.
- Improving reliability across provider integrations.
- Strengthening credential security.
- Implementing automatic provider fallback.
- Expanding multimodal capabilities.
- Improving onboarding and user experience.
- Introducing usage visibility and cost analytics.
- Completing additional security and recovery testing.

---

## Contributing

Vectra is currently an early-stage solo project.

Feedback, bug reports, and feature suggestions are welcome.

If you find a bug or have an improvement in mind, feel free to open an issue.

For security vulnerabilities, please report them privately instead of disclosing them through public issues.

---

## License

TBD.

A license will be added before the public release.

---

<p align="center">

**Vectra**

Bring your own keys. Keep your context.

Built with curiosity, Java, React, and a lot of coffee.

</p>
