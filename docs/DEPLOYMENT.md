# Deployment

AssetProof ships as two containers plus a managed PostgreSQL database. Any host that runs containers works
(Render, Railway, Fly.io, AWS ECS/App Runner, Azure Container Apps, a VM with Docker). SRS 21 leaves the provider open.

## Recommended single-origin layout

```
https://app.example.com  ──► frontend container (nginx)
                               ├── /          React app
                               ├── /api/*  ─► backend:8080
                               └── /mcp    ─► backend:8080
backend container ──► managed PostgreSQL 16 (TLS)
```

One origin means no CORS configuration for the browser and a simple MCP URL: `https://app.example.com/mcp`.
The provided `frontend/nginx.conf` proxies to a host named `backend`; change `proxy_pass` if your platform uses another
internal hostname.

## Steps

1. **Database:** create a PostgreSQL 16 instance with automated daily backups and point-in-time recovery if the plan
   offers it (SRS 13.5, 21.6). Create a dedicated user that owns only the `assetproof` database.
2. **Secrets:** generate `JWT_SECRET` with `openssl rand -base64 48`. Store it and the database credentials in the
   platform's secret store, never in the repository.
3. **Backend:** build `backend/Dockerfile`; set `DB_URL` (`jdbc:postgresql://host:5432/assetproof?sslmode=require`),
   `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `CORS_ALLOWED_ORIGINS=https://app.example.com`. Flyway migrates the schema
   on start. Health check: `GET /api/v1/health`.
4. **Frontend:** build `frontend/Dockerfile` (leave `VITE_API_BASE_URL` empty for the single-origin layout).
5. **HTTPS:** terminate TLS at the platform load balancer or add certificates to nginx. All public traffic must be HTTPS
   (SRS 6.2). The backend honours `X-Forwarded-*` headers.
6. **Scheduler:** runs inside the backend every 15 minutes. With several backend instances it stays correct thanks to
   row locking; you may still set `SCHEDULER_ENABLED=false` on all but one instance to reduce load.
7. **Verify:** `BASE_URL=https://app.example.com node scripts/smoke-test.mjs`, then connect Claude from Settings.

## Separate origins (optional)

If the frontend is hosted on a CDN and the backend elsewhere, build the frontend with
`VITE_API_BASE_URL=https://api.example.com` and set `CORS_ALLOWED_ORIGINS` on the backend to the frontend origin.
