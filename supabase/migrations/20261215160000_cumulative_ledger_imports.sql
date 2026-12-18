-- Cumulative ledger imports: upsert changed/new accounts and never delete rows
-- absent from a statement. Preferences are only upserted, so they remain intact.

create or replace function public.ledger_replace_snapshot(
  p_accounts jsonb,
  p_preferences jsonb,
  p_imported_on date
) returns void
language plpgsql
security definer
set search_path = public
as $function$
begin
  drop table if exists pg_temp.ledger_incoming_snapshot;
  create temporary table ledger_incoming_snapshot (
    account_key text primary key,
    account_number text,
    customer_name text,
    balance numeric,
    currency text,
    previous_balance numeric,
    changed_since_previous boolean,
    change_amount numeric,
    changed_on timestamptz
  ) on commit drop;

  insert into pg_temp.ledger_incoming_snapshot(account_key, account_number, customer_name, balance, currency)
  select
    coalesce(nullif(x->>'account_key',''), nullif(x->>'account_number',''), lower(x->>'customer_name')),
    nullif(x->>'account_number',''),
    x->>'customer_name',
    case when x->'balance' is null or x->'balance' = 'null'::jsonb or nullif(x->>'balance','') is null
      then null else (x->>'balance')::numeric end,
    coalesce(nullif(x->>'currency',''), 'YER')
  from jsonb_array_elements(coalesce(p_accounts, '[]'::jsonb)) as items(x);

  update pg_temp.ledger_incoming_snapshot incoming
  set previous_balance = existing.balance,
      changed_since_previous = existing.balance is distinct from incoming.balance
        or existing.currency is distinct from incoming.currency
        or existing.customer_name is distinct from incoming.customer_name,
      change_amount = case when existing.balance is null or incoming.balance is null then null
                           else incoming.balance - existing.balance end,
      changed_on = case when existing.balance is distinct from incoming.balance
        or existing.currency is distinct from incoming.currency
        or existing.customer_name is distinct from incoming.customer_name
        then now() else null end
  from public.ledger_shared_accounts existing
  where existing.account_key = incoming.account_key;

  insert into public.ledger_shared_accounts
    (account_key, account_number, customer_name, balance, currency, imported_on, updated_at,
     previous_balance, changed_since_previous, change_amount, changed_on)
  select i.account_key, i.account_number, i.customer_name, i.balance, i.currency, p_imported_on, now(),
         i.previous_balance, coalesce(i.changed_since_previous, true), i.change_amount,
         case when i.changed_since_previous is distinct from false then coalesce(i.changed_on, now()) else null end
  from pg_temp.ledger_incoming_snapshot i
  on conflict (account_key) do update set
    account_number=excluded.account_number,
    customer_name=excluded.customer_name,
    balance=excluded.balance,
    currency=excluded.currency,
    imported_on=excluded.imported_on,
    updated_at=excluded.updated_at,
    previous_balance=excluded.previous_balance,
    changed_since_previous=excluded.changed_since_previous,
    change_amount=excluded.change_amount,
    changed_on=excluded.changed_on;

  -- Intentionally no DELETE: accounts absent from this statement are retained.
  insert into public.ledger_shared_preferences(account_key, is_favorite, is_blocked, updated_at)
  select x->>'account_key', coalesce((x->>'is_favorite')::boolean, false),
         coalesce((x->>'is_blocked')::boolean, false), now()
  from jsonb_array_elements(coalesce(p_preferences, '[]'::jsonb)) as items(x)
  on conflict (account_key) do update set
    is_favorite=excluded.is_favorite, is_blocked=excluded.is_blocked, updated_at=now();
end;
$function$;
