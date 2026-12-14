-- Customer Ledger schema
-- Run this file in Supabase SQL Editor.

create table if not exists public.accounts (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  account_number text,
  customer_name text not null,
  balance numeric(18,2) not null,
  currency text not null default 'YER',
  imported_on date not null default (now() at time zone 'utc')::date,
  updated_at timestamptz not null default now(),
  unique (user_id, imported_on, account_number)
);

create table if not exists public.account_preferences (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  account_key text not null,
  is_favorite boolean not null default false,
  is_blocked boolean not null default false,
  updated_at timestamptz not null default now(),
  unique (user_id, account_key)
);

create index if not exists accounts_user_date_idx
  on public.accounts(user_id, imported_on);
create index if not exists accounts_user_name_idx
  on public.accounts(user_id, customer_name);

alter table public.accounts enable row level security;
alter table public.account_preferences enable row level security;

drop policy if exists "Users manage their own accounts" on public.accounts;
create policy "Users manage their own accounts"
  on public.accounts for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

drop policy if exists "Users manage their own preferences" on public.account_preferences;
create policy "Users manage their own preferences"
  on public.account_preferences for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

grant select, insert, update, delete on public.accounts to authenticated;
grant select, insert, update, delete on public.account_preferences to authenticated;
