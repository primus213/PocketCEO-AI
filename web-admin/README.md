# PocketCEO AI — Subscription Grant & Admin Web Console

Admin Portal for **PocketCEO AI** (created by **Vincent Ganiza / Traxxion Tech — PocketCEO LLC**).  
Authorizes **only** the verified admin account `traxxiontech@gmail.com` to grant, upgrade, and revoke user subscriptions across all plans:

| Plan | Monthly | Yearly | Workspaces | AI Chats / Day | AI Chats / Month | Doc Exports / Month |
|---|---:|---:|---:|---:|---:|---:|
| **Free** | $0 | $0 | 1 | 3 | 18 | 3 |
| **Standard** | $5 | $58 (Save 2%) | 2 | 5 | 35 | 9 |
| **Pro** | $15 | $180 | 5 | 10 | 65 | 18 |
| **Premium** | $25 | $300 | 10 | 20 | 150 | 28 |
| **Enterprise** | Custom | Custom | ∞ Unlimited | ∞ Unlimited | ∞ Unlimited | 50+ |

- Paid grants run for **1 Month (30 days)** or **1 Year (365 days)**.
- Once expired (`now > expiresAtMillis`), accounts are **automatically depreciated back to `FREE`**, stripping all paid limits.

## Deploy Anywhere

- **Vercel**: Connect the `web-admin/` directory (`vercel.json` + `api/index.js` pre-configured). Set `AUTH_SECRET`, `ADMIN_EMAIL=traxxiontech@gmail.com`, and Supabase keys in Vercel Environment Variables.
- **Render**: Create a Web Service from `web-admin/` or use `render.yaml`.
- **Railway**: Deploy `web-admin/` (`railway.json` + `Procfile` pre-configured).
- **VPS / Docker / PM2**:
  - Node directly: `npm install && cp .env.example .env && npm start`
  - PM2: `pm2 start ecosystem.config.cjs`
  - Docker: `docker build -t pocketceo-web-admin . && docker run -p 3000:3000 --env-file .env pocketceo-web-admin`
