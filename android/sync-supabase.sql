-- GammaERP shared shop — run this once in the Supabase SQL editor.
--
-- It creates four tables, one private storage bucket and the access rules that let
-- two signed-in phones see one shop and nothing else. The app stores whole rows as
-- JSON, so no business table is duplicated here and future app versions need no
-- server change.
--
-- After running it:
--   1. Authentication -> Providers -> Email: turn "Confirm email" off if you want
--      to create the account inside the app without opening an email.
--   2. Project Settings -> API: copy the Project URL and the anon public key into
--      GammaERP -> Settings -> Shared shop.

create extension if not exists pgcrypto;

create table if not exists public.shops (
  id uuid primary key default gen_random_uuid(),
  name text not null default '',
  owner_id uuid not null,
  created_at timestamptz not null default now()
);

create table if not exists public.shop_members (
  shop_id uuid not null references public.shops (id) on delete cascade,
  user_id uuid not null,
  email text not null default '',
  created_at timestamptz not null default now(),
  primary key (shop_id, user_id)
);

create table if not exists public.shop_devices (
  shop_id uuid not null references public.shops (id) on delete cascade,
  device_id text not null,
  user_id uuid not null,
  device_index integer not null,
  created_at timestamptz not null default now(),
  primary key (shop_id, device_id),
  unique (shop_id, device_index)
);

create table if not exists public.sync_rows (
  shop_id uuid not null references public.shops (id) on delete cascade,
  table_name text not null,
  row_id text not null,
  data jsonb,
  deleted boolean not null default false,
  updated_at timestamptz not null default now(),
  updated_by uuid not null,
  primary key (shop_id, table_name, row_id)
);

create index if not exists idx_sync_rows_updated on public.sync_rows (shop_id, updated_at);

-- A security-definer helper so row rules can ask "is this account a member?"
create or replace function public.is_member(p_shop uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.shop_members m
    where m.shop_id = p_shop and m.user_id = auth.uid()
  );
$$;

-- Each phone gets a number so two offline phones never mint the same record id.
create or replace function public.claim_device(p_shop uuid, p_device text)
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
  idx integer;
begin
  if auth.uid() is null or not public.is_member(p_shop) then
    raise exception 'not a member of this shop';
  end if;
  select device_index into idx
    from public.shop_devices
    where shop_id = p_shop and device_id = p_device;
  if idx is not null then
    return idx;
  end if;
  select coalesce(max(device_index), -1) + 1 into idx
    from public.shop_devices where shop_id = p_shop;
  insert into public.shop_devices (shop_id, device_id, user_id, device_index)
    values (p_shop, p_device, auth.uid(), idx);
  return idx;
end;
$$;

alter table public.shops enable row level security;
alter table public.shop_members enable row level security;
alter table public.shop_devices enable row level security;
alter table public.sync_rows enable row level security;

drop policy if exists shops_select on public.shops;
create policy shops_select on public.shops
  for select to authenticated using (public.is_member(id));

drop policy if exists shops_insert on public.shops;
create policy shops_insert on public.shops
  for insert to authenticated with check (owner_id = auth.uid());

drop policy if exists shops_update on public.shops;
create policy shops_update on public.shops
  for update to authenticated using (public.is_member(id));

drop policy if exists members_select on public.shop_members;
create policy members_select on public.shop_members
  for select to authenticated using (user_id = auth.uid() or public.is_member(shop_id));

drop policy if exists members_insert on public.shop_members;
create policy members_insert on public.shop_members
  for insert to authenticated with check (user_id = auth.uid());

drop policy if exists members_delete on public.shop_members;
create policy members_delete on public.shop_members
  for delete to authenticated using (user_id = auth.uid());

drop policy if exists devices_all on public.shop_devices;
create policy devices_all on public.shop_devices
  for all to authenticated using (public.is_member(shop_id)) with check (public.is_member(shop_id));

drop policy if exists rows_select on public.sync_rows;
create policy rows_select on public.sync_rows
  for select to authenticated using (public.is_member(shop_id));

drop policy if exists rows_insert on public.sync_rows;
create policy rows_insert on public.sync_rows
  for insert to authenticated with check (public.is_member(shop_id));

drop policy if exists rows_update on public.sync_rows;
create policy rows_update on public.sync_rows
  for update to authenticated using (public.is_member(shop_id)) with check (public.is_member(shop_id));

drop policy if exists rows_delete on public.sync_rows;
create policy rows_delete on public.sync_rows
  for delete to authenticated using (public.is_member(shop_id));

grant usage on schema public to anon, authenticated;
grant select, insert, update on public.shops to authenticated;
-- Joining a shop upserts, and an upsert needs UPDATE as well as INSERT.
grant select, insert, update, delete on public.shop_members to authenticated;
grant select, insert, update, delete on public.shop_devices to authenticated;
grant select, insert, update, delete on public.sync_rows to authenticated;
grant execute on function public.is_member(uuid) to authenticated;
grant execute on function public.claim_device(uuid, text) to authenticated;

-- Photos and payment proofs ------------------------------------------------------
-- One private bucket. Every object sits under this shop's id, so the same rules
-- that protect the rows protect the pictures: only a member of that shop may read
-- or write them. The app uploads to shop-files/<shop id>/<file name>.
insert into storage.buckets (id, name, public)
values ('shop-files', 'shop-files', false)
on conflict (id) do nothing;

drop policy if exists shop_files_read on storage.objects;
create policy shop_files_read on storage.objects
  for select to authenticated
  using (bucket_id = 'shop-files' and public.is_member(((storage.foldername(name))[1])::uuid));

drop policy if exists shop_files_insert on storage.objects;
create policy shop_files_insert on storage.objects
  for insert to authenticated
  with check (bucket_id = 'shop-files' and public.is_member(((storage.foldername(name))[1])::uuid));

drop policy if exists shop_files_update on storage.objects;
create policy shop_files_update on storage.objects
  for update to authenticated
  using (bucket_id = 'shop-files' and public.is_member(((storage.foldername(name))[1])::uuid))
  with check (bucket_id = 'shop-files' and public.is_member(((storage.foldername(name))[1])::uuid));
