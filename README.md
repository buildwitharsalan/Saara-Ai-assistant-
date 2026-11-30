# SAARA AI — private single-owner PWA starter

A GitHub Pages installable web app with Supabase Auth and a Supabase Edge Function proxy for Gemini. The browser never receives the Gemini API key or Supabase service-role key. No frontend build step is required; GitHub Actions publishes the static files.

## Security model

- Supabase Auth handles passwords and sessions; this repository does not store passwords.
- Public sign-ups must be disabled in Supabase. Create only your own user from the Supabase dashboard.
- The frontend checks the configured owner email for convenience; the Edge Function independently checks the verified Supabase user email against `SAARA_OWNER_EMAIL`. Do not rely on the frontend check alone.
- Gemini API key and Supabase service-role key are Supabase Edge Function secrets only.
- The SQL memory table uses Row Level Security and `auth.uid()` ownership.
- GitHub Actions secrets contain only the Supabase project URL and public anon/publishable key. Those are intended for browser use; RLS and server checks protect data/actions.

## 1. Create Supabase project (free tier subject to provider limits)

1. Create a project at https://supabase.com/ and save the project URL.
2. In Authentication settings, turn OFF public sign-ups. Use the dashboard's Users page to create your own user with your email and a strong unique password. Verify the email if required.
3. Open SQL Editor and run all of `supabase/schema.sql`.
4. Open Project Settings → API. Copy the Project URL and anon/public key. Never copy the `service_role` key into GitHub or this frontend.
5. In `src.js`, replace `SET_YOUR_EMAIL_IN_src.js` with the exact email used for your owner account. This is an identifier, not a password or secret.

## 2. Configure and deploy the private AI function

Install the Supabase CLI and sign in, then from this repository:

```bash
supabase login
supabase link --project-ref YOUR_PROJECT_REF
supabase secrets set SAARA_OWNER_EMAIL=you@example.com GEMINI_API_KEY=YOUR_GEMINI_KEY
supabase functions deploy saara-chat
```

The Supabase platform provides `SUPABASE_URL`, `SUPABASE_ANON_KEY`, and `SUPABASE_SERVICE_ROLE_KEY` to Edge Functions. Do not manually expose these in frontend files. Get a Gemini API key from https://aistudio.google.com/app/apikey and store it only with `supabase secrets set`.

## 3. Deploy frontend to GitHub Pages

1. Create a GitHub repository named `saara-ai` (or another name). For free GitHub Pages on GitHub Free, make the repository **public**; the app itself remains login-protected by Supabase. The source code will be visible, but no private credentials are included. and upload the contents of this folder to its root. Do not upload any `.env` file.
2. In repository Settings → Secrets and variables → Actions → New repository secret, add:
   - `VITE_SUPABASE_URL` = your Supabase Project URL
   - `VITE_SUPABASE_ANON_KEY` = your Supabase anon/public key
3. In Settings → Pages, set Build and deployment source to **GitHub Actions**.
4. Push to the `main` branch. The workflow publishes the static PWA automatically.

## 4. Install on Android

Open the deployed HTTPS GitHub Pages URL in Chrome → menu ⋮ → Add to Home screen / Install app. Microphone permission is required for speech input. Browser female voices vary by Android device and installed language packs.

## Local preview

For local preview, put your Supabase URL and anon key in `config.js` (the same values are public client config), update the owner email in `src.js`, then serve the folder over localhost using any static server. Do not put Gemini API key or service-role key in `config.js`.

## Important limitations

- This is a secure starter, not a fully featured JARVIS replacement yet. WhatsApp, phone calls, calendar, Gmail, persistent conversation history, and advanced long-term memory are not connected in this version. SQL memory table is prepared but memory UI/actions are not yet wired.
- AI usage, Supabase hosting, voice provider usage, and mobile data may incur charges or be subject to free-tier quotas. No unlimited-free guarantee.
- Cloud AI requests can continue when your phone is off, but your phone's microphone/speaker cannot operate while powered off. Calls to a normal SIM require a separate cloud telephony/call-forwarding setup.
- GitHub Pages serves only the frontend. The authenticated AI backend runs on Supabase Edge Functions.
- No web app can guarantee absolute security. Keep dependencies updated, use a unique password, enable MFA on GitHub/Supabase, and never commit secrets.
