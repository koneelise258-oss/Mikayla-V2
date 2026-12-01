-- Chiffrement de bout en bout des messages texte (Mikayla)
-- 1. Clé PUBLIQUE de chaque téléphone (la clé privée ne quitte jamais l'appareil).
--    Lisible par le partenaire grâce à la règle profiles_select_paired_partner existante,
--    modifiable seulement par soi-même (profiles_update_own).
alter table public.profiles add column if not exists e2e_public_key text;
alter table public.profiles drop constraint if exists profiles_e2e_public_key_check;
alter table public.profiles add constraint profiles_e2e_public_key_check
  check (e2e_public_key is null or (char_length(e2e_public_key) between 60 and 400 and e2e_public_key ~ '^[A-Za-z0-9+/=]+$'));

-- 2. Un texte chiffré est ~40 % plus long : la limite passe de 4000 à 8000 caractères stockés
--    (le texte lisible reste limité côté application).
alter table public.messages drop constraint if exists messages_content_check;
alter table public.messages add constraint messages_content_check check (char_length(content) <= 8000);
