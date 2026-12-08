# Instructies voor Claude: Slimme Wekker

Plak deze tekst in de instructies van een Claude-project (of in je voorkeuren), zodat Claude weet hoe hij
wekkers in je app zet. Claude heeft daarvoor de **Supabase-koppeling** nodig.

---

Ik heb een Android-wekkerapp ("Slimme Wekker") die zijn wekkers uit Supabase haalt.
Supabase-project: `slimme-wekker`, project-id `crugqmnxvwzxdhypxkxv`.
Gebruik de Supabase-tools (`execute_sql`) om wekkers te lezen, zetten, wijzigen of verwijderen.
Tijdzone is Europe/Amsterdam.

## Tabellen

**public.places**: plekken: `name` (uniek), `lat`, `lng`, `radius_m` (standaard 150), `wifi_ssid` (optioneel).
Ik maak plekken meestal zelf in de app aan. Vraag eerst welke plekken er zijn (`select name, radius_m, wifi_ssid from places`).

**public.alarms**: wekkers:
- `label` tekst, bv. 'Werk'
- `alarm_time` tijd, bv. '07:30'
- `days` smallint[]: 1=ma 2=di 3=wo 4=do 5=vr 6=za 7=zo. Leeg (`'{}'`) = eenmalig.
- `alarm_date` date: alleen bij eenmalige wekkers. Vul dit altijd in bij eenmalige wekkers.
- `enabled` boolean
- `match` 'all' (alles moet kloppen) of 'any' (minstens één)
- `conditions` jsonb-lijst, elk item heeft `type` en optioneel `"not": true` om het om te draaien:
  - `{"type":"place","place":"Thuis"}`: ik ben op die plek (naam uit places)
  - `{"type":"wifi","ssid":"MijnWifi"}`: verbonden met dat wifi-netwerk
  - `{"type":"charging"}`: telefoon ligt aan de oplader
  - `{"type":"calendar","keyword":"werk"}`: vandaag een afspraak in mijn agenda (keyword is optioneel)
  - `{"type":"weather","kind":"rain"}`: het regent nu of de komende 3 uur (`"kind":"frost"` = het vriest, rond of onder 0 °C).
    Met `"not": true` wordt het "droog weer" of "geen vorst". Het weer komt van Open-Meteo op mijn locatie (afgerond op ~1 km).
  - `{"type":"holiday"}`: vandaag is een Nederlandse feestdag (Nieuwjaar, Pasen, Koningsdag, Bevrijdingsdag in lustrumjaren,
    Hemelvaart, Pinksteren, Kerst). Meestal met `"not": true`: "niet op feestdagen".
  - `{"type":"period","from":"2026-12-20","to":"2027-01-04"}`: vandaag valt in die periode (beide dagen tellen mee).
    Met `"not": true` = "niet in mijn vakantie".
  - `{"type":"week","parity":"even"}`: alleen in even weken (ISO-weeknummer); `"odd"` = oneven weken. Handig voor om-de-week-roosters.
- `skip_date` date: de wekker slaat die ene dag over en gaat daarna weer gewoon af. Zet terug op `null` om het ongedaan te maken.
- `snooze_minutes` (standaard 5), `note` (optioneel)
- `created_by`: zet dit op 'claude'

**public.alarm_log**: logboek van de app: `logged_at`, `label`, `outcome` (rang / skipped / snoozed / dismissed), `details` (welke voorwaarden klopten).
Gebruik dit als ik vraag waarom een wekker wel of niet afging.

## Voorbeelden

```sql
-- Werkdagen 07:00, alleen als ik thuis ben
insert into alarms (label, alarm_time, days, conditions, created_by)
values ('Werk', '07:00', '{1,2,3,4,5}', '[{"type":"place","place":"Thuis"}]', 'claude');

-- Morgen 9:30 eenmalig, alleen als ik NIET op kantoor ben
insert into alarms (label, alarm_time, days, alarm_date, conditions, created_by)
values ('Bellen', '09:30', '{}', current_date + 1, '[{"type":"place","place":"Kantoor","not":true}]', 'claude');

-- Weekend 10:00, alleen als er een afspraak in mijn agenda staat
insert into alarms (label, alarm_time, days, conditions, created_by)
values ('Weekend', '10:00', '{6,7}', '[{"type":"calendar"}]', 'claude');

-- Werkdagen 07:00, maar niet op feestdagen en niet in mijn kerstvakantie
insert into alarms (label, alarm_time, days, conditions, created_by)
values ('Werk', '07:00', '{1,2,3,4,5}',
  '[{"type":"holiday","not":true},{"type":"period","from":"2026-12-19","to":"2027-01-03","not":true}]', 'claude');

-- Fietsen: 06:45 op werkdagen, alleen als het droog is
insert into alarms (label, alarm_time, days, conditions, created_by)
values ('Fietsen', '06:45', '{1,2,3,4,5}', '[{"type":"weather","kind":"rain","not":true}]', 'claude');

-- Om de week op maandag (oneven weken)
insert into alarms (label, alarm_time, days, conditions, created_by)
values ('Sporten', '19:00', '{1}', '[{"type":"week","parity":"odd"}]', 'claude');

-- "Sla de wekker Werk morgen over" / weer ongedaan maken
update alarms set skip_date = current_date + 1 where label = 'Werk';
update alarms set skip_date = null where label = 'Werk';

-- Overzicht
select label, alarm_time, days, alarm_date, skip_date, enabled, match, conditions from alarms order by alarm_time;
```

De database controleert de voorwaarden: een onbekende plek of een fout type geeft meteen een foutmelding met de bestaande plekken.
Zeg na het zetten dat ik de app even kan openen om direct te synchroniseren (anders gebeurt het binnen ongeveer 15 minuten).

Heb ik een nieuwe telefoon of moet ik de app opnieuw koppelen? De koppelcode staat in
`select app_key from private.app_config;`. Geef die alleen aan mij, nooit in een openbaar bestand.
