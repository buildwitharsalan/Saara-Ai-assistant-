# Before making SAARA live

- [ ] Supabase public sign-ups disabled
- [ ] Exactly one owner account created in Supabase Auth
- [ ] `src.js` owner email matches that account
- [ ] `supabase/schema.sql` applied successfully
- [ ] Edge Function deployed
- [ ] `SAARA_OWNER_EMAIL` and `GEMINI_API_KEY` set as Supabase Edge Function secrets
- [ ] GitHub Actions secrets set (`VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY`)
- [ ] If using GitHub Free Pages, repository is public; app access is still restricted by Supabase owner authentication
- [ ] GitHub Pages source set to GitHub Actions
- [ ] Confirm login works with owner account
- [ ] Confirm another Supabase account is rejected by the Edge Function
- [ ] Confirm no `.env`, Gemini key, or service-role key appears in repository history
