# Ozone Player — Together Online Cloudflare Relay Server

100% Free Edge Relay Server for Ozone Player's **Together Online Play** (6-digit Room Codes & Global Music Sync), powered by **Cloudflare Workers + SQLite Durable Objects + WebSocket Hibernation**.

No cold-start sleep, globally consistent 6-digit room codes, and free-plan compatible (`100,000` requests/day).

---

## 🚀 Deployment Options

### Method A: Cloudflare Dashboard Git Integration (Recommended — Zero CLI / Zero Secrets)
1. Go to [dash.cloudflare.com](https://dash.cloudflare.com) and log in (or create a free account).
2. Click **Compute (Workers & Pages)** → **Create** → **Import a repository** (or **Continue with GitHub**).
3. Select the `OzonePlayer` repository.
4. Set:
   - **Root directory:** `server/cloudflare-worker`
   - **Deploy command:** `npx wrangler deploy`
5. Click **Save and Deploy**.
6. Copy your live Worker URL (e.g. `https://ozone-together-relay.<your-subdomain>.workers.dev`).

*(Note: Durable Objects require deploying with `wrangler.toml` via Git Integration, GitHub Actions, or Wrangler CLI — do not use Quick Edit alone.)*

### Method B: GitHub Actions Auto-Deploy
1. In Cloudflare Dashboard → **My Profile → API Tokens → Create Token** using the **Edit Cloudflare Workers** template.
2. Copy your **Account ID** from the Workers & Pages sidebar.
3. In your GitHub repository **Settings → Secrets and variables → Actions**, add:
   - `CLOUDFLARE_API_TOKEN`
   - `CLOUDFLARE_ACCOUNT_ID`
4. Run the **Deploy Together Cloudflare Worker** workflow in GitHub Actions (or push to `main`).

### Method C: Terminal via Wrangler CLI
```bash
cd server/cloudflare-worker
npx wrangler login
npx wrangler deploy
```

---

## 🔗 Connecting to Ozone Player

1. Open `OzoneTogetherServer.txt` at the root of the `main` branch.
2. Replace the URL with your Worker URL:
   ```
   https://ozone-together-relay.<your-subdomain>.workers.dev
   ```
3. Commit and push to `main`.
4. All Ozone Player apps automatically fetch `OzoneTogetherServer.txt` and switch over without an app update!
