create table if not exists public.baithak_profile_photos (
  member_id text primary key check (member_id ~ '^[0-9a-f]{64}$'),
  thumb_hash text not null check (thumb_hash ~ '^[0-9a-f]{64}$'),
  image text not null check (length(image) between 4 and 160000 and image ~ '^[A-Za-z0-9+/]+={0,2}$')
);
alter table public.baithak_profile_photos enable row level security;
revoke all on public.baithak_profile_photos from public, anon, authenticated;
grant select, insert, update, delete on public.baithak_profile_photos to service_role;
