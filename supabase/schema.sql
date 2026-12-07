-- SAARA private single-owner schema. Run once in Supabase SQL Editor.
create extension if not exists pgcrypto;
create table if not exists public.saara_conversations (
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references auth.users(id) on delete cascade,
 title text not null default 'SAARA chat',
 created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create table if not exists public.saara_messages (
 id uuid primary key default gen_random_uuid(),
 conversation_id uuid not null references public.saara_conversations(id) on delete cascade,
 user_id uuid not null references auth.users(id) on delete cascade,
 role text not null check (role in ('user','assistant')),
 content text not null check (char_length(content) <= 12000),
 created_at timestamptz not null default now()
);
create table if not exists public.saara_memories (
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references auth.users(id) on delete cascade,
 memory text not null check (char_length(memory) <= 1000),
 created_at timestamptz not null default now()
);
create table if not exists public.saara_tasks (
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references auth.users(id) on delete cascade,
 title text not null check (char_length(title) <= 300),
 done boolean not null default false,
 created_at timestamptz not null default now()
);
create index if not exists saara_conversations_user_updated on public.saara_conversations(user_id,updated_at desc);
create index if not exists saara_messages_conversation_created on public.saara_messages(conversation_id,created_at);
create index if not exists saara_memories_user_created on public.saara_memories(user_id,created_at desc);
create index if not exists saara_tasks_user_created on public.saara_tasks(user_id,created_at desc);
alter table public.saara_conversations enable row level security;
alter table public.saara_messages enable row level security;
alter table public.saara_memories enable row level security;
alter table public.saara_tasks enable row level security;
drop policy if exists "owner conversations" on public.saara_conversations;
create policy "owner conversations" on public.saara_conversations for all to authenticated using (auth.uid()=user_id) with check (auth.uid()=user_id);
drop policy if exists "owner messages" on public.saara_messages;
create policy "owner messages" on public.saara_messages for all to authenticated using (auth.uid()=user_id and exists(select 1 from public.saara_conversations c where c.id=conversation_id and c.user_id=auth.uid())) with check (auth.uid()=user_id and exists(select 1 from public.saara_conversations c where c.id=conversation_id and c.user_id=auth.uid()));
drop policy if exists "owner memories" on public.saara_memories;
create policy "owner memories" on public.saara_memories for all to authenticated using (auth.uid()=user_id) with check (auth.uid()=user_id);
drop policy if exists "owner tasks" on public.saara_tasks;
create policy "owner tasks" on public.saara_tasks for all to authenticated using (auth.uid()=user_id) with check (auth.uid()=user_id);
