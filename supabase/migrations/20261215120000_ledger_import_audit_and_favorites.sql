create table if not exists public.ledger_import_batches (
  id uuid primary key default gen_random_uuid(),
  source_file text not null,
  imported_on date not null,
  total_accounts integer not null,
  missing_balances integer not null default 0,
  created_at timestamptz not null default now()
);
alter table public.ledger_import_batches enable row level security;
revoke all on public.ledger_import_batches from anon, authenticated;
grant all on public.ledger_import_batches to service_role;

create or replace function public.ledger_set_favorite(p_account_key text, p_is_favorite boolean)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if p_account_key is null or length(p_account_key) = 0 or length(p_account_key) > 300 then
    raise exception 'Invalid account key';
  end if;
  insert into public.ledger_shared_preferences (account_key, is_favorite, is_blocked, updated_at)
  values (p_account_key, p_is_favorite, false, now())
  on conflict (account_key) do update
    set is_favorite = excluded.is_favorite,
        updated_at = now();
end;
$$;
revoke all on function public.ledger_set_favorite(text, boolean) from public, anon, authenticated;
grant execute on function public.ledger_set_favorite(text, boolean) to service_role;
