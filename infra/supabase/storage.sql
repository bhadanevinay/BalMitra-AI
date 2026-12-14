-- Run manually in a FREE Supabase project. Never supply the service-role key to Android.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('lesson-audio', 'lesson-audio', false, 8388608, ARRAY['audio/mpeg'])
on conflict (id) do update set public = false, file_size_limit = 8388608,
allowed_mime_types = ARRAY['audio/mpeg'];
-- RLS is enabled by Supabase. No anon/authenticated policies are granted here.
-- A service role on the server alone can upload/delete/sign after ownership checks.
-- Audit existing policies for this bucket; do not run this against a shared bucket.
