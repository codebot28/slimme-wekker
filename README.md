# Slimme Wekker

Android-wekker die alleen afgaat als jouw voorwaarden kloppen: op (of juist niet op) een plek,
op een wifi-netwerk, aan de oplader, met een afspraak in je agenda, bij regen of vorst, op feestdagen,
in een periode (zoals je vakantie) of in even/oneven weken. Claude kan wekkers zetten via Supabase.

Verder: een wekker één keer overslaan, wekkers dupliceren, en optioneel een rekensom om de wekker te stoppen.

## Installeren op je telefoon

1. Download `SlimmeWekker.apk` van de nieuwste [release](../../releases/latest) op je telefoon en tik erop.
   Android vraagt of je apps uit deze bron wilt toestaan: zeg ja.
2. Open de app en plak je **koppelcode** (die staat niet in deze repo; je krijgt hem van Claude of uit `KOPPELCODE.txt`).
3. Loop de lijst "Nog even instellen" af. Belangrijk:
   - **Locatie: Altijd toestaan**, anders ziet de wekker je locatie niet als de app dicht is
   - **Batterijbeperking uitzetten**, anders haalt hij wekkers van Claude te laat op
   - **Updates zelf installeren**, zodat de app zichzelf kan bijwerken
4. Ga naar **Plekken**, sta thuis en tik op "+ Plek op mijn huidige locatie". Noem hem `Thuis`.

## Updates

Elke keer dat je de app opent, kijkt hij hier bij Releases of er een nieuwere versie is. Zo ja, dan
downloadt en installeert hij die. De eerste keer vraagt Android om een tik op "Bijwerken"; daarna gaat het
vanzelf (Android 12 en nieuwer). Tik onderaan op het versienummer om direct opnieuw te zoeken.

Ook zonder de app te openen kijkt hij elke zes uur: alleen op wifi, als de app dicht is en er het komende half uur
geen wekker afgaat.

Een nieuwe release ontstaat automatisch bij elke push naar `main` (zie `.github/workflows/release.yml`).
De APK wordt ondertekend met een sleutel die als GitHub-secret is opgeslagen. Android installeert alleen
updates met dezelfde sleutel, dus **bewaar `release.jks` en `keystore.properties` goed** (niet in git).
Zonder die sleutel kun je de app alleen nog bijwerken door hem te verwijderen en opnieuw te installeren.

## Hoe het werkt

- Op het tijdstip van de wekker controleert de app de voorwaarden (maximaal 20 seconden voor de locatie).
- Kloppen ze, dan gaat de wekker af, ook als je telefoon op stil staat. Kloppen ze niet, dan krijg je een
  stille melding met de reden.
- Kan iets niet bepaald worden (geen gps, geen toestemming), dan **gaat de wekker voor de zekerheid af**.
- "Test nu" in het bewerkscherm laat zien wat de wekker op dit moment zou doen en waarom.
- **Logboek** laat zien wat er de afgelopen keren gebeurde.

## Veiligheid

De Supabase-URL en de publishable key in de code zijn openbaar en mogen dat zijn. Alle tabellen zijn
afgeschermd met Row Level Security: zonder de geheime koppelcode (header `x-app-key`) kun je niets lezen of
schrijven. Die code zit niet in de repo en niet in de APK, alleen op je telefoon.

## Claude

Zie [CLAUDE-INSTRUCTIES.md](CLAUDE-INSTRUCTIES.md). Plak die tekst in een Claude-project.
De app haalt nieuwe wekkers elke ongeveer 15 minuten op, en meteen als je de app opent.

## Zelf bouwen

```powershell
.\gradlew.bat assembleDebug
```

Dat maakt een testversie (`nl.slimmewekker.debug`) die naast de echte app kan staan en zich niet bijwerkt.
