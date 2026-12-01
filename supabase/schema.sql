-- Ethiopiyano (Deen Research) — Supabase PostgreSQL Schema & RLS
-- Run this in the Supabase SQL Editor for project: qfdjqubrauhagwbsfjfc

-- 1. Profiles
create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    name text,
    email text,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

alter table public.profiles enable row level security;

drop policy if exists "Users can view own profile" on public.profiles;
create policy "Users can view own profile"
    on public.profiles for select
    using (auth.uid() = id);

drop policy if exists "Users can upsert own profile" on public.profiles;
create policy "Users can upsert own profile"
    on public.profiles for insert
    with check (auth.uid() = id);

drop policy if exists "Users can update own profile" on public.profiles;
create policy "Users can update own profile"
    on public.profiles for update
    using (auth.uid() = id);

-- 2. Folders (unlimited nesting via parent_id, partitioned by research_section)
create table if not exists public.folders (
    id uuid primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    research_section text not null check (research_section in ('CHRISTIAN', 'ISLAM')),
    parent_id uuid null,
    name text not null,
    sort_order integer not null default 0,
    created_at_ms bigint not null,
    updated_at_ms bigint not null,
    deleted_at_ms bigint null
);

create index if not exists idx_folders_user_updated on public.folders(user_id, updated_at_ms);
create index if not exists idx_folders_section on public.folders(user_id, research_section);

alter table public.folders enable row level security;

drop policy if exists "Users manage own folders" on public.folders;
create policy "Users manage own folders"
    on public.folders for all
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

-- 3. Documents
create table if not exists public.documents (
    id uuid primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    folder_id uuid null,
    research_section text not null check (research_section in ('CHRISTIAN', 'ISLAM')),
    title text not null default '',
    content_json text not null default '[]',
    plain_text text not null default '',
    is_favorite boolean not null default false,
    created_at_ms bigint not null,
    updated_at_ms bigint not null,
    deleted_at_ms bigint null
);

create index if not exists idx_documents_user_updated on public.documents(user_id, updated_at_ms);
create index if not exists idx_documents_section on public.documents(user_id, research_section);
create index if not exists idx_documents_folder on public.documents(folder_id);

alter table public.documents enable row level security;

drop policy if exists "Users manage own documents" on public.documents;
create policy "Users manage own documents"
    on public.documents for all
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

-- 4. Tags
create table if not exists public.tags (
    id uuid primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    name text not null,
    created_at_ms bigint not null,
    updated_at_ms bigint not null,
    deleted_at_ms bigint null
);

create index if not exists idx_tags_user_updated on public.tags(user_id, updated_at_ms);

alter table public.tags enable row level security;

drop policy if exists "Users manage own tags" on public.tags;
create policy "Users manage own tags"
    on public.tags for all
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

-- 5. Document Tags
create table if not exists public.document_tags (
    document_id uuid not null references public.documents(id) on delete cascade,
    tag_id uuid not null references public.tags(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    created_at_ms bigint not null default 0,
    primary key (document_id, tag_id)
);

alter table public.document_tags enable row level security;

drop policy if exists "Users manage own document_tags" on public.document_tags;
create policy "Users manage own document_tags"
    on public.document_tags for all
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

-- 6. Attachments Metadata
create table if not exists public.attachments (
    id uuid primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    document_id uuid null references public.documents(id) on delete cascade,
    file_name text not null,
    mime_type text not null,
    file_size bigint not null default 0,
    remote_path text null,
    is_inline_image boolean not null default false,
    caption text null,
    created_at_ms bigint not null,
    updated_at_ms bigint not null,
    deleted_at_ms bigint null
);

create index if not exists idx_attachments_user_updated on public.attachments(user_id, updated_at_ms);
create index if not exists idx_attachments_document on public.attachments(document_id);

alter table public.attachments enable row level security;

drop policy if exists "Users manage own attachments" on public.attachments;
create policy "Users manage own attachments"
    on public.attachments for all
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

-- 7. Private Storage Bucket for Research Attachments
insert into storage.buckets (id, name, public)
values ('research-attachments', 'research-attachments', false)
on conflict (id) do nothing;

drop policy if exists "Users upload own attachment objects" on storage.objects;
create policy "Users upload own attachment objects"
    on storage.objects for insert
    with check (
        bucket_id = 'research-attachments'
        and auth.uid()::text = (storage.foldername(name))[1]
    );

drop policy if exists "Users read own attachment objects" on storage.objects;
create policy "Users read own attachment objects"
    on storage.objects for select
    using (
        bucket_id = 'research-attachments'
        and auth.uid()::text = (storage.foldername(name))[1]
    );

drop policy if exists "Users update own attachment objects" on storage.objects;
create policy "Users update own attachment objects"
    on storage.objects for update
    using (
        bucket_id = 'research-attachments'
        and auth.uid()::text = (storage.foldername(name))[1]
    );

drop policy if exists "Users delete own attachment objects" on storage.objects;
create policy "Users delete own attachment objects"
    on storage.objects for delete
    using (
        bucket_id = 'research-attachments'
        and auth.uid()::text = (storage.foldername(name))[1]
    );

-- Force PostgREST to reload schema cache immediately
notify pgrst, 'reload schema';
