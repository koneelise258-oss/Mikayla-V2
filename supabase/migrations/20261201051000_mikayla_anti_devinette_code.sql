-- Sécurité : empêcher de deviner un code de jumelage (MIK-XXXX ≈ 1 million de possibilités, valable 24 h).
-- Avant : essais illimités → quelqu'un pouvait tomber sur un code en attente et rejoindre le couple.
-- Désormais : 8 mauvais codes par compte et par heure, et 60 au total toutes les 10 minutes
-- (les comptes anonymes étant gratuits, la limite globale empêche de contourner la limite par compte).
create table if not exists public.pairing_attempts (
  id bigserial primary key,
  user_id uuid not null,
  attempted_at timestamptz not null default now()
);
alter table public.pairing_attempts enable row level security; -- aucune règle : invisible depuis l'API
create index if not exists pairing_attempts_time_idx on public.pairing_attempts (attempted_at);
create index if not exists pairing_attempts_user_idx on public.pairing_attempts (user_id, attempted_at);

create or replace function public.join_couple(requested_code text)
 returns couples
 language plpgsql
 security definer
 set search_path to 'pg_catalog', 'public', 'auth', 'pg_temp'
as $function$
declare
  target_couple public.couples;
begin
  if auth.uid() is null then
    raise exception 'Utilisateur non authentifié';
  end if;

  requested_code := upper(trim(requested_code));
  if requested_code !~ '^MIK-[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{4}$' then
    return null;
  end if;

  -- Trop d'essais ratés : refus sans même chercher le code
  if (select count(*) from public.pairing_attempts
        where user_id = auth.uid() and attempted_at > now() - interval '1 hour') >= 8
     or (select count(*) from public.pairing_attempts
        where attempted_at > now() - interval '10 minutes') >= 60 then
    return null;
  end if;

  select * into target_couple
  from public.couples
  where pairing_code = requested_code
    and status = 'waiting'
    and user2_id is null
    and expires_at > now()
  for update;

  if target_couple.id is null then
    insert into public.pairing_attempts (user_id) values (auth.uid());
    delete from public.pairing_attempts where attempted_at < now() - interval '1 day';
    return null; -- l'appli affiche « code introuvable »
  end if;

  if target_couple.user1_id = auth.uid() then
    raise exception 'Impossible de rejoindre son propre espace';
  end if;

  update public.couples
  set user2_id = auth.uid(), status = 'paired', paired_at = now()
  where id = target_couple.id
  returning * into target_couple;

  return target_couple;
end;
$function$;
