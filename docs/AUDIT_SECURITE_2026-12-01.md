# Audit de sécurité — 1er décembre 2026

## Corrigé

| Problème | Risque | Correction |
|---|---|---|
| Messages texte lisibles sur le serveur | Toute personne ayant accès à la base pouvait lire les conversations | Chiffrement de bout en bout (P-256 ECDH + AES-256-GCM), aperçus de notification compris |
| Code de jumelage devinable (MIK-XXXX, essais illimités pendant 24 h) | Un inconnu pouvait rejoindre un couple en attente | 8 mauvais codes par compte et par heure, 60 au total toutes les 10 min |
| L'écran principal acceptait « décrocher l'appel » de n'importe quelle appli | Une appli malveillante pouvait décrocher un appel à votre insu | Jeton secret : seules les notifications de Mikayla peuvent décrocher |
| APK « débogable » | Avec un ordinateur, on pouvait copier les données de l'appli | APK non débogable (installation par-dessus inchangée) |
| Secrets dans les journaux techniques | Secret d'installation, texte des notifications, codes de jumelage | Retirés des journaux |
| Photo de profil : « succès » sans enregistrement réel | Photo jamais visible chez le partenaire | Enregistrement vérifié, nouvel essai avec jeton rafraîchi |

## Déjà en place (vérifié)

- Toutes les tables ont des règles d'accès (RLS) : chacun ne voit que son couple.
- Photos et médias dans des dossiers privés, liens signés à durée limitée.
- Pas de sauvegarde cloud des données de l'appli, trafic non chiffré interdit.
- Clé de signature stable dans les secrets GitHub (jamais dans le dépôt).

## Limites connues (honnêtes)

- Le chiffrement de bout en bout couvre les **messages texte** (et leurs aperçus). Les photos, vidéos,
  vocaux, documents et jeux restent protégés par les règles d'accès et les liens signés, mais pas
  chiffrés de bout en bout.
- Les comptes sont anonymes (récupération par code) : la protection « mots de passe compromis »
  de Supabase ne s'applique pas.
- Si un téléphone est réinitialisé, il crée de nouvelles clés : ses anciens messages chiffrés ne sont
  plus lisibles sur CE téléphone (ils le restent sur l'autre).
- Le code de jumelage reste court (4 caractères) : la limite d'essais rend la devinette impraticable,
  un code plus long demanderait une mise à jour des deux téléphones.
