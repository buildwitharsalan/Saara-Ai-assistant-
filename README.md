# SAARA AI — Advanced private assistant starter

This version includes:
- Single-owner Supabase Auth login
- Gemini-powered Hinglish chat through a Supabase Edge Function
- Persistent chat history
- User-owned saved memories
- Personal task list
- Browser speech-to-text and text-to-speech (female voice is best-effort; depends on device voices)
- Foreground “Hey SAARA” wake phrase mode in supported browsers (screen/app must remain active; not an always-on background service)
- Installable PWA shell for Android/desktop
- Row Level Security for all user data

## Important: what is and is not connected
WhatsApp messaging, WhatsApp calling, normal SIM calls, Gmail sending/reading, calendar sync, and background reminders need provider accounts, API credentials, webhooks, permissions and sometimes paid usage. This starter deliberately does not pretend those integrations are live. Add them in a later integration phase using a trusted backend (for example, n8n/Supabase Edge Functions) and never expose provider secrets in browser code.

## 1. Supabase setup
1. Create a Supabase project.
2. Open Authentication → Providers / Sign-in settings and disable public sign-ups.
3. Open Authentication → Users and create only your own user. Use a strong password and verify the email.
4. Open SQL Editor and run the complete `supabase/schema.sql`.
5. In Project Settings → API, copy Project URL and anon/public key.
6. Edit `config.js`: set `supabaseUrl`, `supabaseAnonKey`, and `ownerEmail` to your values. These are browser config; anon key is public by design and RLS protects the tables.

## 2. Gemini key and secure backend
1. Create a Gemini API key in Google AI Studio.
2. Install Supabase CLI and sign in on a computer with the CLI.
3. From the project folder run:

```bash
supabase login
supabase link --project-ref YOUR_PROJECT_REF
supabase secrets set SAARA_OWNER_EMAIL=your-email@example.com GEMINI_API_KEY=YOUR_GEMINI_KEY GEMINI_MODEL=gemini-2.5-flash
supabase functions deploy saara-chat
```

The Gemini key stays in Supabase secrets. Never paste it into `config.js`, `src.js`, GitHub Pages files, screenshots or chat messages.

Optional: restrict CORS after deployment by setting `SAARA_ALLOWED_ORIGIN` to your exact GitHub Pages origin, e.g. `https://YOUR_GITHUB_USERNAME.github.io`. If you use a project subpath, origin still does not include the path.

## 3. Deploy the SAARA chat backend\n1. In Supabase Dashboard, open Edge Functions and create a function named `saara-chat` (or deploy the included `supabase/functions/saara-chat/index.ts` using the Supabase CLI).\n2. Set function secrets: `SAARA_OWNER_EMAIL`, `GEMINI_API_KEY`, and optionally `GEMINI_MODEL=gemini-2.5-flash`. `SUPABASE_URL` and `SUPABASE_ANON_KEY` are supplied by Supabase in the Edge Function environment.\n3. Deploy the function. The Gemini key must remain in Supabase secrets.\n\n## 4. Upload to your GitHub repository
1. Download and extract this ZIP.
2. Open your repository: `https://github.com/buildwitharsalan/Saara-Ai-assistant-`
3. Upload the extracted files and folders to the repository root (not the enclosing ZIP folder). Keep the `.github` folder.
4. Commit to the `main` branch.
5. Open Settings → Pages → Build and deployment → Source: GitHub Actions.
6. Open Actions and confirm “Deploy SAARA to GitHub Pages” succeeds.

If you use another repository name, the GitHub Pages URL will reflect it.

## 5. Test and install
1. Open the deployed Pages URL.
2. Sign in using the owner user created in Supabase.
3. Test chat, save a memory, add a task, reload and verify persistence.
4. On Android Chrome, open menu ⋮ → Install app / Add to Home screen.
5. Allow microphone access for speech input. Device/browser speech voices differ; this app selects a likely female Hindi/English voice if available but cannot guarantee a particular voice.

## Security checklist
- Public sign-ups disabled.
- Owner email set identically in `config.js` and `SAARA_OWNER_EMAIL` secret.
- Gemini key only in Supabase Edge Function secrets.
- Never use Supabase service-role key in frontend or GitHub Pages.
- Enable MFA on GitHub and Supabase.
- Use a strong unique password.
- Keep RLS enabled on every private table.
- This is a secure starter, not a guarantee of absolute security.

## Troubleshooting
- “SAARA setup required”: check values in `config.js`.
- “Not authorized”: owner email must exactly match the verified Supabase user and `SAARA_OWNER_EMAIL`.
- Function error: verify the function is deployed and Gemini key/model/quota are valid.
- Tables not found: rerun `supabase/schema.sql`.
- Microphone unavailable: use HTTPS Chrome and grant microphone permission.
\n## Wake phrase limitations\nThe “Hey SAARA” button uses browser speech recognition while the app is open in the foreground. Android browsers can suspend microphone access when the screen locks, the tab is backgrounded, battery saver is active, or the browser is closed. A true always-listening 24/7 wake word requires a dedicated Android app/service with microphone foreground-service permissions and battery settings; it is not provided by this PWA.\n