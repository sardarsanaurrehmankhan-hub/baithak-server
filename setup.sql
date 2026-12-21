-- Run once in the SQL Editor of a dedicated Supabase project.
-- Do not add a public policy. Only the game server's secret key may access this row.
create table if not exists public.baithak_approval_state (
  id integer primary key check (id = 1),
  snapshot text not null default '' check (length(snapshot) <= 400000)
);
alter table public.baithak_approval_state enable row level security;
revoke all on table public.baithak_approval_state from public, anon, authenticated;
grant select, update on table public.baithak_approval_state to service_role;
insert into public.baithak_approval_state(id, snapshot) values (1, '')
  on conflict (id) do nothing;
create or replace function public.baithak_save_approval(new_snapshot text)
returns text
language plpgsql security invoker set search_path = ''
as $$
declare saved text;
begin
  if new_snapshot is null or length(new_snapshot) > 400000 or new_snapshot !~ '^[0-9a-f]*$' then
    raise exception 'Invalid approval snapshot';
  end if;
  update public.baithak_approval_state set snapshot = new_snapshot where id = 1 returning snapshot into saved;
  if not found then raise exception 'Approval row missing'; end if;
  return saved;
end;
$$;
revoke execute on function public.baithak_save_approval(text) from public, anon, authenticated;
grant execute on function public.baithak_save_approval(text) to service_role;
