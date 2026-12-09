# Demo data (dev server)

The dev server (`https://veiller-dev.adrien-roho.fr`) seeds fake accounts, circles and
measurements, so that every screen of the app has something to show. The code is in
`src/back/Veiller.Api/Demo/`; the personas come from the mockups.

## Accounts

Every account uses the password **`Veiller-Demo-2026`**.

| Email | Name | Role | What to expect |
|---|---|---|---|
| `laura@veiller.test` | Laura Gómez | Caregiver | **Start here.** Follows Rosa, Elena (admin of both) and Carlos |
| `juan@veiller.test` | Juan Rodríguez | Caregiver | Follows Rosa, and Carlos as admin |
| `ana@veiller.test` | Ana Pérez | Caregiver | Follows Carlos only |
| `pedro@veiller.test` | Pedro Ruiz | Caregiver | Request pending on Rosa's circle |
| `sofia@veiller.test` | Sofía Torres | Caregiver | No circle, no request: use it to join with a code |
| `rosa@veiller.test` | Rosa Martínez, 78 | Elder | Watch connected, data sent a few minutes ago |
| `carlos@veiller.test` | Carlos Ruiz, 81 | Elder | Premium circle |
| `elena@veiller.test` | Elena Gómez, 69 | Elder | Synced 3 hours ago, no measurements |

## Circles

| Circle | Plan | Admin | Other caregivers | Heart rate | Last night |
|---|---|---|---|---|---|
| Rosa | Free (2 of 2, full) | Laura | Juan | 128 bpm (high) | 5 h 10 |
| Carlos | Premium (3 of 8) | Juan | Ana, Laura | 72 bpm | 7 h 05 |
| Elena | Free (1 of 2) | Laura | - | none | none |

- Rosa's invitation code is **`VLR-7K2Q`**, valid for 30 days after each seed.
- Carlos shares his ECG; everybody else keeps the default consents.
- Rosa's heart rate is above the alert threshold, so the server opens a **critical alert**
  (banner on Laura's and Juan's home, then the alerts list and the alert detail).
- Rosa and Carlos have SpO₂ (96 % / 97 %), blood pressure (128/82 / 118/76), a week of screen
  time (Rosa used her phone far less today: "Análisis del día"), a position 150 m / 40 m north of
  their usual zone ("Casa", 500 m, Plaza de Bolívar, Bogotá). Elena has none of it.
- Battery is always empty: Health Connect does not expose the watch battery.

## Things to try

1. **Laura**: three patients, one with no data (Elena). Open Rosa, then the history
   (day, 7 days). 30 days is locked on the Free plan; open it on Carlos.
2. **Laura, Rosa's circle**: Pedro cannot be approved while the plan is full. Remove Juan,
   then approve Pedro.
3. **Sofía**: "Unirse a otro círculo", type `7K2Q`, send the request.
4. **Rosa**: "Avisar a mis cuidadores" (opens a manual critical alert, notifies Laura and Juan),
   then home screen (watch status, caregivers) and "Mis permisos".
5. **A new elder** (register in the app): consents, then a fresh invitation code. Join with
   it from a caregiver account: while the circle has no admin, the request shows up on the
   elder's home. The first approved caregiver becomes admin and handles the next requests.

6. **Laura, Rosa's circle**: "Reglas de alerta" (SpO₂ < 90, systolic > 160, 15 min out of zone),
   "Ubicación" (OpenStreetMap map, "Usar su ubicación actual como zona").
7. **Premium (simulated payment)**: Laura is the sponsor of Rosa's circle: "Mejorar a Premium" →
   "Suscribirse" → "Confirmar pago simulado". Then "Cancelar suscripción": the circle keeps Premium
   for 7 days; Juan (or anyone) can "Asumir suscripción", Laura can "Elegir cuidadores" (max 2).
   History export (PDF) needs Premium; the 30-day range answers 403 on the Free plan.

## Freshness and reset

- Measurements are rebuilt **every 15 minutes**, relative to now. "Last sync" therefore
  reads between 8 and 25 minutes for Rosa.
- Changes made to circles, consents and codes of the demo accounts stay until the API
  **restarts**. A restart restores the tables above (`docker compose restart api` on the
  server, or a deployment that ships a new API image).
- Accounts you register yourself are never touched.

## Turning it off

Remove `Seed__Enabled` from `infra/compose.yml` and redeploy. Existing demo rows stay in
the database; delete the `postgres_data` volume to start empty (this also deletes the real
accounts' data).

> The password is public (this repository is public), and so are the demo accounts. Keep the
> seed on development servers only, and never put real data in these accounts.
