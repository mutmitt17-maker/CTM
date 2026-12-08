# CLIENT_BACKEND_GAPS.md — Écarts serveur pour l'application Android Client (Niveau 3)

Ce document recense exclusivement les contrats serveur **réellement vérifiés** dans `supabase/functions/`, `supabase/migrations/` et `web/config.js`, ainsi que les **manques et incohérences** rencontrés pour l'application Client finale. Aucun endpoint fictif ni aucune donnée simulée n'ont été ajoutés dans l'application.

---

## 1. Endpoints et tables déjà disponibles côté client

Lorsque le client est authentifié avec un JWT Supabase lié à un `app_user` (`role = 'client'`, `customer_id = <uuid>`) :

- `POST /functions/v1/api` (`action = "me"`) : retourne `{ id, role, status, agency_id, customer_id, locked_until }`.
- `POST /functions/v1/api` (`action = "contract_status"`, `params = { "p_contract": "<uuid>" }`) : retourne `{ currency, contract_status, device_state, status_color, lock_reason, lock_provider, overdue_days, penalty_outstanding_usd, total_outstanding_usd, open_task }`.
- Lectures PostgREST (`GET /rest/v1/...`) protégées par RLS :
  - `customer` (`id = current_customer_id()`)
  - `loan_application` (`customer_id = current_customer_id()`)
  - `loan_contract` (incluant `terms_snapshot` avec `device` et `imei`)
  - `repayment_schedule`
  - `payment`
  - `penalty`
  - `closure_document`
  - `merchant_account` (`current_app_role() IS NOT NULL`)
  - `credit_policy` (`current_app_role() IS NOT NULL`)
  - `agency` (`current_app_role() IS NOT NULL`)

---

## 2. Écarts et manques bloquants côté serveur

### Gap #1 — Edge Function `client-auth` absente (`send_otp` / `verify_otp`)
- **Constat** : `supabase/functions/` ne contient que `api`, `webhook-mobile-money`, `worker-biometrics`, `worker-device-commands`, `worker-notifications` et `worker-pdf`. Aucune fonction `client-auth` n'est présente.
- **Ce qui existe déjà en SQL** : la table `otp_challenge` et la RPC `verify_otp_challenge()` (migration `20261112160000_step2_auth_rbac_abac_audit.sql`), ainsi que `sendSms` / `sendWhatsApp` (`supabase/functions/_shared/providers.ts`).
- **Attendu par l'application Client** :
  - `POST /functions/v1/client-auth` avec `{"action": "send_otp", "phone": "+243XXXXXXXXX"}`
  - `POST /functions/v1/client-auth` avec `{"action": "verify_otp", "phone": "+243XXXXXXXXX", "code": "123456"}` retournant une session Supabase (`access_token`, `refresh_token`, `user`).
- **Question ouverte côté serveur** : aucun flux automatique ne crée aujourd'hui la ligne `app_user` (`role = 'client'`, `customer_id`) lors de l'enrôlement d'un client par un agent.

### Gap #2 — Catalogue & Simulateur publics inaccessibles au rôle `client` et à `anon`
- **Constat** :
  - La politique RLS sur `inventory_item` (`inventory_item_select`) restreint la lecture aux rôles `field_agent`, `distributor`, `agency_supervisor`, `risk_analyst` et `finance`. Le rôle `client` (et `anon` avant connexion) reçoit `[]` / refus RLS.
  - L'action `offline_catalogue` de `/functions/v1/api` vérifie `abac_allows('catalogue.read')` (rôles `distributor` et `field_agent` uniquement).
  - L'action `simulate_loan` de `/functions/v1/api` vérifie `abac_allows('credit.simulate')` (`field_agent` uniquement).
  - La table `credit_policy` exige `current_app_role() IS NOT NULL` (lisible une fois connecté comme `client`, mais inaccessible avant connexion).
- **Comportement dans l'app Client** : l'app interroge réellement `GET /rest/v1/inventory_item` et `GET /rest/v1/credit_policy`. Si `inventory_item` est vide/restreint par RLS, l'écran affiche un message transparent expliquant la restriction serveur (sans inventer de faux modèles) tout en permettant la simulation exacte sur un prix saisi en USD via `LoanCalculator` (`v1`) et les taux réels de `credit_policy`.
- **Action serveur requise** : ajouter une vue/RPC publique vitrine (`public_catalogue`) ou ouvrir en lecture les modèles commercialisables (`brand, model, color, retail_price, min_down_payment_pct`) sans exposer l'IMEI ni `purchase_price`.

### Gap #3 — Aucun endpoint de déclenchement Mobile Money (STK Push)
- **Constat** : `supabase/functions/webhook-mobile-money/index.ts` est un webhook opérateur/agrégateur signé par HMAC-SHA256 (`x-signature` avec `MOBILE_MONEY_WEBHOOK_SECRET`) et `record_manual_mobile_money_payment` est réservé à `finance` / `agency_supervisor`. Il n'existe aucune action `api` permettant au client d'initier un STK Push M-Pesa / Airtel Money / Orange Money depuis l'application.
- **Comportement dans l'app Client** : l'app affiche les numéros marchands actifs de `merchant_account`, pré-remplit la référence de contrat et le montant suggéré (`échéances échues + pénalités`, sinon reste de la prochaine échéance), et propose la vérification immédiate ou le suivi automatique du paiement et du déverrouillage MDM.
- **Prérequis back-office** : la table `merchant_account` est vide tant qu'un administrateur n'a pas appelé `set_merchant_account`. Tant qu'elle est vide ou inactive, l'app affiche « Paiement Mobile Money indisponible ».

### Gap #4 — Métadonnées de contact des agences absentes (`agency`)
- **Constat** : la table `agency` ne contient que `id`, `name`, `region` et `created_at`. Elle ne possède ni `phone`, ni `address`, ni `opening_hours`, ni numéro WhatsApp support.
- **Impact** : l'écran **Rappels & Aide** affiche la liste réelle des agences (`name`, `region`) retournée par Supabase, mais ne peut pas afficher de téléphone d'agence ni d'adresse physique sans extension du schéma `agency`.

### Gap #5 — Format du numéro de contrat (`CT-YYYY-NNNNNN` vs `CTM-YYYY-NNNNN`)
- **Constat** : la fonction SQL `generate_contract()` (`20261112170000_step3_kyc_calculator_scoring_contract.sql`, ligne 770) génère des numéros au format `'CT-' || YYYY || '-' || lpad(..., 6, '0')` (ex. `CT-2026-000123`), et non `CTM-YYYY-NNNNN`.
- **Impact** : l'application Client affiche et copie exactement le `contract_number` retourné par le serveur sans le réécrire.

### Gap #6 — Verrouillage matériel Device Owner (DPC Android Enterprise), télémétrie appareil & code PIN hors ligne
- **Constat côté serveur** :
  - `supabase/functions/_shared/mdm.ts` fonctionne uniquement en `MDM_MODE=dry-run` (`android_enterprise`, `knox_guard` et `apple_abm` lèvent `"not implemented yet"` en mode `live`).
  - Les RPC SQL `record_device_report(p_device, p_report)` et `record_attestation(...)` existent dans `20261112210000_step5_device_security_lock_orchestration.sql`, mais leur exécution est révoquée pour `authenticated` (`REVOKE EXECUTE ... FROM PUBLIC, anon, authenticated`) et `managed_device` exclut `current_app_role() <> 'client'`. L'application Client DPC ne peut donc pas encore pousser l'état matériel (`bootloader_locked`, `verified_boot_state`, `rooted`, `usb_debugging`, `developer_options`, `sim_hash`) ni lire directement `device_restriction_policy` / `device_command`.
  - Aucune table ni RPC de **code PIN de déverrouillage hors ligne** (`TOTP` ou jeton temporaire signé) n'est présente sur le backend pour débloquer un appareil sans connexion Internet.
  - L'action `request_mdm_enrollment` ne retourne pas encore le payload JSON QR Android Enterprise (`PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME` = `cd.ctm.client/.mdm.CtmDeviceAdminReceiver`, checksum SHA-256 de signature APK et URL de téléchargement) nécessaire au provisionnement Device Owner lors de la livraison (Tecno, Infinix, Itel).
- **Ce qui est implémenté dans l'app Client** :
  - Récepteur `CtmDeviceAdminReceiver` + `CtmDeviceOwnerManager` (`DevicePolicyManager`) appliquant `DISALLOW_FACTORY_RESET`, `DISALLOW_DEBUGGING_FEATURES`, `DISALLOW_INSTALL_UNKNOWN_SOURCES`, `DISALLOW_SAFE_BOOT`, `setUninstallBlocked` et `setLockTaskPackages` dès que l'application est provisionnée en **Device Owner**, et levant ces restrictions lorsque `device_state == 'released'`.
  - Persistance chiffrée locale (`OfflineLockStateStore`) + `CtmBootReceiver` (`BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED`) : maintient l'écran de verrouillage `DeviceLockScreen` dès le redémarrage du téléphone même hors ligne.
  - Contrôle périodique local (`DeviceHeartbeatWorker` via `WorkManager` toutes les 6 h), calculateur automatique du checksum SHA-256 de signature APK (`PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM`) + modèle JSON QR dans Diagnostics MDM, et vérificateur cryptographique `OfflinePinVerifier` (HMAC-SHA256 prêt à recevoir la graine serveur chiffrée).

