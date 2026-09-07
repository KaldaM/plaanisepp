# Plaanisepa failide teejuht

See dokument on koodi lugemise kaart, mitte kasutusjuhend. Eesmärk on vastata iga versioonihalduses oleva faili kohta kolmele küsimusele: **miks see olemas on**, **mis loogikat või tehnoloogiat see sisaldab** ja **kust seda tavaliselt kasutatakse**.

Projektis on versioonis `v0.9.0` 182 jälgitavat faili. Neist enamik jaguneb kaheks Gradle'i mooduliks:

- `planner-core` — JavaFX-ist sõltumatu domeen, arvutused, failivorming ja veebiekspordi andmed;
- `planner-gui` — JavaFX-i töölauarakendus, renderdamine, dialoogid, eksport, uuendamine ja operatsioonisüsteemi paketid.

`build/`, `.gradle/`, `.idea/` ja moodulite `build/` kataloogid on genereeritud või lokaalsed ning neid ei käsitleta lähtekoodi osana. Kui neis on palju faile, võib need projekti mõistmisel kõrvale jätta.

## 1. Kogu süsteem ühe pildina

```mermaid
flowchart LR
    User[Kasutaja] --> App[PlaaniseppApp<br/>JavaFX orkestreerija]
    App --> Helpers[GUI abiklassid<br/>dialoogid, geomeetria, eksport]
    App --> Plan[EventPlan<br/>keskne muutuv domeenimudel]
    Helpers --> Plan
    Plan --> Objects[PlannerObject alamklassid<br/>telk, ala, joon, aed, kilp, tekst...]
    Plan --> Power[Elektrivõrk<br/>allikas → väljund → ühendus → tarbija]
    Plan --> Inventory[Inventar ja checklist]
    Plan --> Layers[Ühine objekti/kaabli kihijärjekord]
    App --> Snapshots[PlanSnapshotService<br/>undo/redo]
    Snapshots --> FileCodec[PlanFileService<br/>Properties + ZIP]
    App --> FileCodec
    FileCodec <--> PPlan[.pplan ZIP-pakett]
    App --> Reports[TXT / PDF / PNG eksport]
    App --> WebDialog[WebViewExportDialog]
    WebDialog --> WebExport[WebViewMapper + WebViewExporter]
    WebExport --> WebZip[staatiline ZIP<br/>HTML + JS + JSON + PNG]
    App --> Maps[MaaAmetWmsClient<br/>EPSG:3301 WMS]
    App --> External[GitHub Releases<br/>Tartu ArcGIS]
```

Kõige tähtsam mõttemudel on: **`EventPlan` on tõde, `PlaaniseppApp` näitab ja muudab seda, teenused arvutavad või teisendavad seda ning `PlanFileService` teeb sellest püsiva faili.**

## 2. Tehnoloogiad ja nende roll

| Tehnoloogia | Kus | Milleks |
|---|---|---|
| Java 25 | kogu Java-kood | records, pattern matching `switch`, `List.getFirst/getLast`, HTTP klient ja põhirakendus |
| JavaFX 26.0.2 | `planner-gui` | aknad, kontrollid, kaardil olevad kujundid, hiire- ja klaviatuurisündmused |
| Gradle 9.7 Wrapper | juur ja moodulite `build.gradle` | kompileerimine, testid, käivitamine ning `jpackage` paketid |
| Jackson 2.18.3 | core'i veebimudel ja GUI HTTP-teenused | JSON-i lugemine ja kirjutamine |
| Apache PDFBox 2.0.31 | `PdfReportExporter` | PDF-i lehed, tekst, pildid, legend ja koormusribad |
| Java `HttpClient` | WMS, ArcGIS ja GitHub | väliste HTTPS API-de kasutamine |
| ZIP + `Properties` | `PlanFileService` | ühefaililine `.pplan`, milles on andmed ja kaardipildid |
| HTML/CSS/JavaScript/SVG | `web-view` | ilma serverita avatav telefoni- ja brauserivaade |
| JUnit 5 | mõlema mooduli testid | domeeni, failivormingu ja GUI-st eraldatud loogika regressioonitestid |
| Playwright/Node.js | `scripts/test-web-view.cjs` | eksporditud veebivaate päris brauseri regressioonitest |
| GitHub Actions | `.github/workflows` | CI ning Linuxi/Windowsi release-pakettide ehitus |

## 3. Käivitus ja põhiandmevood

### Rakenduse käivitus

```mermaid
sequenceDiagram
    participant OS as Operatsioonisüsteem
    participant Launcher as PlaaniseppLauncher
    participant App as PlaaniseppApp
    participant Startup as StartupPlanDialog
    participant Files as PlanFileSession
    participant Core as PlanFileService / PlanFactory
    OS->>Launcher: käivita, võimalik .pplan argument
    Launcher->>App: JavaFX launch(args)
    App->>Startup: vali hiljutine, ava või loo uus
    alt olemasolev fail
        Startup->>Files: load(path)
        Files->>Core: load(path)
    else uus plaan
        App->>Core: createEmptyPlan()
    end
    App->>App: createContent + redrawMap + refresh paneelid
```

Arenduskeskkonnas on Gradle'i `mainClass` otse `PlaaniseppApp`; pakendatud rakendus kasutab väikest `PlaaniseppLauncher` vahekihti.

### Muudatuse, undo ja salvestuse voog

1. JavaFX-i sündmusekäsitleja muudab `EventPlan` objekti.
2. `PlaaniseppApp.markDirty()` märgib dokumendi muudetuks ja loob `PlanSnapshotService` abil serialiseeritud snapshot'i.
3. `PlanHistory` hoiab piiratud undo/redo pinu ning väldib võrdsete olekute dubleerimist.
4. `redrawMap()` ja vastavad `refresh...()` meetodid ehitavad vaate mudelist uuesti.
5. Salvestamisel kirjutab `PlanFileService` kõigepealt ajutise ZIP-i, valideerib varad ja asendab alles siis sihtfaili.

### Elektri voog

```mermaid
flowchart LR
    Source[PowerSource<br/>elektrikapp] --> Outlet[PowerOutlet<br/>tüüp + W piir]
    Outlet --> Conn[PowerConnection<br/>kaabel + trajektoor]
    Conn --> Consumer[PowerConsumer<br/>telk / ala / joon / kujund / alajaotuskilp]
    Consumer --> Equipment[Equipment<br/>seadmete W]
    Conn -. alternatiiv .-> Equipment
    Panel[DistributionPanel] --> Outlet2[järgmised väljundid]
    Conn --> Panel
```

`DistributionPanel` on korraga tarbija ja allikas. Seetõttu arvutab `EventPlan.powerDemandWatts(...)` nõudlust rekursiivselt allavoolu ning `wouldCreatePowerCycle(...)` takistab tsüklit.

## 4. Juurkataloogi ja ehituse failid

| Fail | Eesmärk ja kasutus |
|---|---|
| `.gitignore` | Jätab Gitist välja Gradle'i cache'i, build-väljundid, IDE failid ja ajutised failid. Neid ei pea projekti loogika otsingusse kaasama. |
| `.gitattributes` | Sunnib Unix/Windows Gradle wrapper'i skriptidele õiged reavahetused. |
| `README.md` | Kasutaja ja uue arendaja esimene sissejuhatus: funktsioonid, käivitamine, `.pplan`, installimine ja release. |
| `settings.gradle` | Nimetab root-projekti, lisab `planner-core` ja `planner-gui`, seadistab Maven Centrali ning Java toolchain'i automaatse leidmise. Gradle alustab mitmemoodulilise projekti lugemist siit. |
| `build.gradle` | Ühised seaded: grupp, versioon `0.9.0`, Java 25 toolchain/release, JUnit 5 ja testiplatvorm. Mõjutab mõlemat moodulit. |
| `planner-core/build.gradle` | `java-library`, Jackson ning `webViewBrowserFixture` JavaExec ülesanne, mis genereerib Playwrighti kontrollpaketid. |
| `planner-gui/build.gradle` | JavaFX-i application-moodul, PDFBox/Jackson/core sõltuvused, käivitusklassid ning Linuxi/Windowsi `jpackage` ülesanded. Pakendamise vea korral alusta siit. |
| `gradlew` | Unix/macOS Gradle Wrapper käivitaja; tavaliselt kasuta `./gradlew ...`. |
| `gradlew.bat` | Sama Windowsile. |
| `gradle/wrapper/gradle-wrapper.properties` | Lukustab Gradle'i versiooni 9.7.0 ja allalaadimise reeglid. |
| `gradle/wrapper/gradle-wrapper.jar` | Gradle'i binaarne bootstrap; loeb eelmist properties-faili ja hangib õige Gradle'i. Ära muuda käsitsi. |

## 5. Dokumentatsioonifailid

| Fail | Eesmärk ja kasutus |
|---|---|
| `docs/PROJEKTI_ULEVAADE.md` | Projekti taust, eesmärgid, ajalooline areng ja arhitektuuri senine kirjeldus. Hea kontekst küsimusele „miks see nii kujunes?”. |
| `docs/ARENDUSPLAAN.md` | Pikk aktiivne backlog, tehtud etapid, vastuvõtukriteeriumid ja järgmised ideed. Funktsiooni staatuse või kavatsuse uurimist alusta siit, kuid kinnita hetkeseis koodist. |
| `docs/VEEBIVAADE.md` | Staatilise veebiekspordi formaat, profiilide andmepiir, brauserikäitumine ja kontrollid. Veebivaate muutmisel on see põhidokument. |
| `docs/FAILIDE_TEEJUHT.md` | Käesolev koodikaart. Vastab küsimusele „millisest failist alustada?”. |

## 6. `planner-core`: kaardiallikad

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `map/BaseMapBounds.java` | Immutable record Eesti koordinaatsüsteemi ristkülikule (`minX/minY/maxX/maxY`). Valideerib lõplikkuse ja positiivse ulatuse, arvutab laiuse/kõrguse meetrites. Kasutavad WMS klient, `EventPlan`, salvestus ja GUI kaardidialoog. |
| `map/BaseMapDownload.java` | Ühe allalaadimise komplekt: piirid, pildimõõtmed, tavakaardi ja ortofoto baidid. Kaitseb byte-massiive kloonimisega ning tuletab `pixelsPerMetre = width / bounds.widthMetres()`. |
| `map/RegularMapStyle.java` | Tavakaardi stiilivalik, praegu värviline või hallkaart; GUI kuvab selle kasutajasõbraliku tekstina ja WMS klient valib kihi/teenuse. |
| `map/MaaAmetWmsClient.java` | Maa- ja Ruumiameti WMS 1.1.1 klient EPSG:3301 jaoks. Ehitatakse `GetMap` URL, piiratakse mõõtmeid/baite, suured pildid laetakse kuni 4000 px paanidena ja liidetakse `BufferedImage` abil. Kartograafiline kaart küsitakse stabiilse 6,45 px/m tihedusega ning skaleeritakse soovitud väljundiks; ortofoto küsitakse otse. Kasutavad `BaseMapSelectionDialog` ja `PlaaniseppApp`. |

## 7. `planner-core`: domeenimudel

### Keskne plaan ja ühised lepingud

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `model/EventPlan.java` | Projekti keskne agregaat ja suurim core-fail. Hoiab metaandmeid, kaarte, kõiki objekte, aiagraafi, elektriühendusi, kihte, inventari, checklisti ning nähtavus-/lukustusolekuid. Siin jõustatakse risti üle objektide invariandid: ühenduste valideerimine, tsükliteta elektrigraaf, väljundi koormus, aiavõrgu topoloogia, seotud andmete kustutamine, kihtide sünkroniseerimine ja kaardivahetuse koordinaaditeisendus. Peamised kasutajad on `PlaaniseppApp`, kõik kokkuvõtteteenused, `PlanFileService`, snapshot'id ja veebieksport. |
| `model/PlannerObject.java` | Kõigi kaardiobjektide baasklass: stabiilne ID, nimi, positsioon, grupp, märkmed, nähtavus, lukustus, nimesilt, opacity ja üldine pööre. `moveTo` austab lukku. Alamklassid lisavad tüübi geomeetria ja sisu. |
| `model/Position.java` | Lihtne immutable `(x,y)` pikslikoordinaat. Kasutus on kogu geomeetrias, kaablites, siltides ja failivormingus. |
| `model/PlanLayerEntry.java` | Ühise z-järjekorra viide: kas `OBJECT` või `CABLE` ja selle ID. Võimaldab kaablit telgi ja aia vahele kihistada, mitte hoida kahte eraldi nimekirja. |

### Joonistatavad objektid

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `model/Tent.java` | Füüsiliste meetrimõõtudega ristkülik, värv, läbipaistvus, pööre, preset, seadmed, inventar ja elektriühenduse nihe. Kaardil on positsioon vasak ülanurk. |
| `model/TentPreset.java` | Telgi visuaalne/semantiline preset (`STANDARD`, `DJ_TRUCK`) ning tolerantne vana salvestusväärtuse parser. |
| `model/CustomObject.java` | Üldine ristkülik või ring: mõõdud, kuju, värv, opacity, pööre, seadmed, inventar ja elektriühendus. Kasutatakse lavade, konteinerite jm vabade objektide jaoks. |
| `model/CustomObjectShape.java` | `SQUARE`/`CIRCLE` valik ja eestikeelne kuvamisnimi. |
| `model/AreaObject.java` | Hulknurk absoluutsete punktidega. Objekti liigutamisel nihutab kõiki punkte sama deltaga; sisaldab seadmeid, inventari ja elektriankrut. |
| `model/LineObject.java` | Murdjoon absoluutsete punktidega, värvi, joonepaksuse ja seadmetega. Kasutatakse vabade marsruutide/joonte jaoks ja võib olla elektritarbija. |
| `model/FenceRow.java` | Füüsiliste standardlõikude rida. Hoiab lõikude arvu/pikkust, värvi, kõrgust, paksust, pöördenurka ning algus-/lõpp-liigendi ID-sid. Arvutab otsapunkti, joondab rea kahe liigendi vahele ja hoiab füüsilist pikkust. Koos `EventPlan` aiameetoditega moodustab graafi. |
| `model/FenceJoint.java` | Aiagraafi immutable identiteediga, kuid liigutatava asukohaga tipp. Mitu `FenceRow` objekti võivad jagada sama joint'i. |
| `model/MarkerObject.java` | Väike kaardimarker, mille tüüp määrab vaikimisi värvi. |
| `model/MarkerType.java` | WC, turva, info, start/finiš, saun ja liige koos kuvamisnime ning vaikevärviga. GUI ja veebiklient joonistavad tüübi järgi eri ikooni. |
| `model/TextObject.java` | Vaba või teise objektiga seotud tekstikast. Saab sünkroniseerida märkmeid, inventari, inventarikoondit või väljundeid, näidata viitejoont ning hoida viiteankru nihet. Allika eemaldamine muudab teksti turvaliselt staatiliseks. |
| `model/TextObjectSourceType.java` | Seotud teksti sisu allikas: puudub, märkmed, objekti inventar, kogu inventar või elektrikilbi väljundid. |

### Inventar ja checklist

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `model/InventoryContainer.java` | Leping objektile, millel on inventariread (`Tent`, `AreaObject`, `CustomObject`). Tagastatavad nimekirjad on mudelites muutmatud vaated; muutmine käib meetoditega. |
| `model/InventoryItem.java` | Inventarirea nimi, mittenegatiivne kogus ja märkmed. Normaliseerib sisendi ja valideerib kogust. |
| `model/InventoryItemNames.java` | Keskne nimede/aliaste äratundmine sisseehitatud „aed” ja „aiakivi” ridade jaoks, et vabatekst ei lõhuks koondloogikat. |
| `model/ChecklistItem.java` | Stabiilse UUID-ga kasutaja checklisti rida, tekst ja tehtud olek; keelab tühja teksti. |
| `model/ChecklistSuggestionStatus.java` | Sisseehitatud soovituse olek: ootel, tehtud või ebaoluline. `EventPlan` salvestab ainult vaikeolekust erinevad väärtused. |

### Elektrimudel

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `model/PowerConsumer.java` | Minimaalne leping: ID, nimi ja nõutud vatid. Teenused saavad nii eri objektitüüpe ühetaoliselt käsitleda. |
| `model/PowerConnectable.java` | `PowerConsumer`, mille kaabli lõpp-punkti saab objekti keskme suhtes nihutada. |
| `model/EquipmentContainer.java` | Elektriga ühendatav seadmekonteiner. Vaikimisi `requiredWatts()` on seadmete vattide summa. Seda rakendavad telk, ala, joon ja kujund. |
| `model/Equipment.java` | Üks seade: stabiilne ID, nimi, mittenegatiivne võimsus ja valikuline alternatiivse `PowerConnection` ID. Tühi ühenduse ID tähendab tarbija vaikekaablit. |
| `model/ConnectorType.java` | 230 V Schuko ning 16/32/63 A tööstusvool koos vaikimisi võimsuspiiriga. Määrab kaabli stiili, väljundi tüübi ja valideerimise. |
| `model/PowerOutlet.java` | Elektrikilbi üks väljund: ID, kasutaja nimi, pistikutüüp ja positiivne W piir. |
| `model/PowerSource.java` | Kaardil olev elektrikapp: `PlannerObject` + väljundid, värv ja adaptiivse renderduse baassuurus. `totalCapacityWatts()` summeerib väljundid. |
| `model/DistributionPanel.java` | Alajaotuskilp: pärib allika väljundid, kuid rakendab ka tarbija/ühendatava lepingu. Tema enda `requiredWatts()` on 0, sest tegelik ülesvoolu nõudlus tuletatakse allavoolu ühendustest. |
| `model/PowerConnection.java` | Immutable record elektriühenduse ja kaabli kohta: allikas, tarbija, tüüp, väljund, märkmed, pikkusjupid, vahepunktid, sildi nihe ja vaikimisi/alternatiivne roll. Konstruktor normaliseerib teksti, kopeerib punktid ja loob puuduva UUID. |
| `model/PowerConnectionValidationResult.java` | Ühenduse loomise põhjuslik tulemus: sobiv, allikas/tarbija puudu, iseendaga ühendus, tsükkel või sobiv väljund puudu. GUI teisendab selle inimese veateateks. |
| `model/EquipmentPowerAssignmentResult.java` | Seadme alternatiivsele ühendusele määramise tulemus: edu või täpne puuduv/vale omanikuga viide. |

## 8. `planner-core`: arvutus- ja teisendusteenused

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `service/GeometryCalculator.java` | Puhas matemaatika: murdjoone pikkus, hulknurga ümbermõõt, shoelace-valemiga pindala ning ringi/ristküliku pindala. Teisendab pikslid meetriteks `pixelsPerMeter` abil. Kasutavad kaardi mõõdud, raportid ja veebilegend. |
| `service/FenceRingGenerator.java` | Teeb soovitud raadiusest suletud korrapärase aiaringi. Ümardab ümbermõõdu standardlõikude arvuks ning arvutab täpse võimaliku raadiuse valemiga `segment / (2*sin(pi/n))`; tagastab ka hälbe. |
| `service/FenceInventoryService.java` | Koondab aiad koguarvuks/pikkuseks, grupi, lõigupikkuse ja loogilise ühendatud võrgu kaupa. Kasutavad inventarivaade ja raportid. |
| `service/InventorySummaryService.java` | Ühendab aiad, telgid, eraldiseisvad read ja objektipõhise inventari. Aiakivide automaatne arv = ridade sisemised piirid + unikaalsed joint'id; lisab võrgu käsiparanduse, kuid ei luba tulemust alla nulli. Tagastab ka panused objekti kaupa, et GUI saaks koguse allikani navigeerida. |
| `service/PowerHierarchyService.java` | Ehitab raporti/GUI jaoks puu `source → outlet → connection/consumer → equipment` ning ühendamata tarbijad. Kasutab koormuse arvutamiseks `EventPlan` meetodeid, mitte ei dubleeri elektrireegleid. |
| `service/PowerSummary.java` | Kompaktne ühe allika capacity/used/remaining väärtusobjekt. |
| `service/PowerSummaryService.java` | Teeb `PowerHierarchyService` tulemusest lihtsa allikate koormusnimekirja. Kasutab põhiakna kokkuvõttepaneel. |
| `service/PlanFactory.java` | Loob brändineutraalse uue plaani sisseehitatud tavakaardiga ja genereerib UUID-sid. |
| `service/PlanFileService.java` | `.pplan` koodek ja projekti teine suur kriitiline fail. Kirjutab mudeli võtme-väärtuse `Properties` kujule, pakib selle ja pildid ZIP-i, loeb praegust ning vanu formaate, migreerib puuduvad väljad, kontrollib uuema versiooni tõrget, ZIP-kirjete suurust/nime ja pildi signatuuri. Salvestus on crash-safe: ajutine fail + atomic move võimalusel. Vorminguversioon on 28. Kõik uued püsivad mudeliväljad peavad jõudma siia ja round-trip testi. |
| `service/PlanSnapshot.java` | Undo/redo väärtusobjekt: serialiseeritud properties + võimalik kasutajakaart + WMS aluskaardid. Rakendab sügavat võrdsust, sh byte-massiivid. |
| `service/PlanSnapshotService.java` | Loob/restaureerib snapshot'i `PlanFileService` sama serialiseerimisloogika kaudu. Cache'ib muutumatu pakitud kaardi vara, et iga hiireliigutus ei kopeeriks asjatult suurt pilti. |
| `service/WebViewMapper.java` | Selge lubatud väljade nimekirjaga adapter `EventPlan → WebPlan`. Teeb geomeetria, sildid, kaablid, nähtavuse sõltuvused ja kolm profiili (`ORGANIZER`, `TECHNICIAN`, `PERMIT`). Oluline turvapiir: korraldaja/loataotluse JSON-ist jäetakse tehnilised või sisemised väljad päriselt välja. |
| `service/WebViewLegendMapper.java` | Muudab joonistatavad osad loogilisteks otsingu/legendi kirjeteks. Ühendab ainult mudeli järgi sama aiavõrgu osad, koondab mõõdud/värvid/märkmed ja määrab ikooni. |
| `service/WebViewLegendIcon.java` | Veebilegendi 16×16 vektorjoonte koordinaadid. Need on meelega core'is, sest veebiekspordil ei tohi olla JavaFX sõltuvust; test hoiab need GUI `ObjectTypeIcon` kujunditega võrdsed. |
| `service/WebViewExporter.java` | Loob ajutise faili kaudu ZIP-i `index.html`, `plan.json` ja valikulise `map.png`. Süstib HTML-i sisse JS-i, JSON-i ja base64-kaardi, et `file://` avamine töötaks; escape'ib `<`, `>` ja `&`, et plaani tekst ei saaks `script` elementi sulgeda. |

## 9. `planner-core`: veebivaate ressursid

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `src/main/resources/web-view/index.html` | Täielik serverita veebikest ja selle CSS: tööriistariba, kihid, objektipaneel, SVG-kaart, infopaneel, mobiilipaigutus ning A4 landscape print-vaade. Sisaldab asenduskohti kliendiskriptile, JSON-ile ja base64 kaardile. |
| `src/main/resources/web-view/client.js` | Brauseri rakendus. Joonistab `WebPlan` objektid SVG-ks, hoiab pan/zoom/pinch olekut, arvutab adaptiivseid ekraanimõõte, valikut ja halo't, nähtavuse sõltuvusi, grupi- ja kihilüliteid, otsingut, nimesilte, mõõtkavariba ning printimiseks eraldi SVG koopia. See ei muuda ega salvesta plaani. |

`client.js` keerukaimad kohad on:

- `render(o)` — tüübi järgi SVG kuju, transformatsioon, hit-area ja valikukontuur;
- `isVisible(id, visiting)` — rekursiivne sõltuvuste nähtavus koos puuduva viite ja tsükli turvalise peitmisega;
- `fit()`/`zoom()`/pointer-sündmused — ühine hiire ja touch'i vaate teisendus;
- `preparePrint()` — kopeerib hetkevaate print-SVG-ks ilma valikucontour'ita ja lisab mõõtkava/legendi;
- `adaptive(base)` — hoiab kilbid, markerid, tekstid ja jooned eri kaarditiheduse/suumi korral loetavad.

## 10. `planner-gui`: põhirakendus

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `gui/PlaaniseppLauncher.java` | Minimaalne pakendatud käivitusklass, mis kutsub `Application.launch(PlaaniseppApp.class, args)`. Eraldi klass väldib JavaFX launcheri erijuhtumeid self-contained paketis. |
| `gui/PlaaniseppApp.java` | 15 493-realise rakenduse keskne orkestreerija. Ehitab kogu JavaFX UI, seob kontrollid sündmustega, joonistab kaardi, haldab valikut/drag'i/pööret/shape-edit'i, kihte, organizer/technician vaadet, mõõtmist, undo/redo't, inventari, elektrit, tekste, eksporti, salvestamist, startup'i ja uuendusi. Peaaegu kõik GUI abiklassid on siit kasutuses. Uue funktsiooni UI voo otsing algab tavaliselt vastava nimega `create...`, `refresh...`, `draw...`, `show...`, `apply...` või `autoApply...` meetodist. |

`PlaaniseppApp` ei ole üks algoritm, vaid mitu alamsüsteemi ühes klassis. Orienteerumiseks kasuta ligikaudseid meetodirühmi:

| Otsitav prefiks/nimi | Vastutus |
|---|---|
| `start`, `createContent`, `createMenuBar`, `createToolbar` | rakenduse käivitus ja põhikest |
| `createMapLayersPanel`, `redrawMap`, `draw...`, `register...Visual` | JavaFX kaardipuu loomine |
| `select...`, `toggle...Selection`, `draw...Highlight` | ühe- ja mitmikvalik |
| `make...Draggable`, `begin/continue/finish...Drag`, `...Rotation...` | hiirega liigutamine ja pööramine |
| `startPlacement`, `place...`, `finishPending...` | objektide lisamise olekumasin |
| `createDetailPanel`, `refreshDetails`, `autoApply...` | valitud objekti vorm ja automaatne mudelisse rakendamine |
| `refreshObjectList`, `createObjectGroupRow`, `reveal...` | grupeeritud objektivaade, otsing ja nähtavus |
| `refreshLayer...`, `move...Layer`, `...DropIndicator` | ühine objektide/kaablite z-järjekord |
| `drawPowerConnection`, `refreshPower...`, `applyEquipmentPower` | elektri UI ja kaablid |
| `drawFenceRow`, `...FenceEndpoint...`, `...FenceNetwork...` | aiagraafi joonistamine ja muutmine |
| `startMeasurement...`, `rebuildMeasurementSegments` | ajutine mõõteriist; ei kuulu `EventPlan` salvestusse |
| `createTextObject`, `synchronizeLinkedText...` | staatilised ja mudeliga seotud tekstikastid |
| `refreshInventory`, `...Inventory...` | inventari koond, muudatused ja navigeerimine |
| `markDirty`, `resetPlanHistory`, `restorePlanSnapshot` | undo/redo ja dokumendi olek |
| `savePlan...`, `openPlan...`, `newPlan` | failisessioon |
| `exportSummary`, `exportPdf`, `exportMapImage`, `exportWebView` | väljundid |
| `checkLatestRelease`, `downloadReleaseAsset`, `openDownloadedRelease` | rakendusesisene uuendamine |

Selle faili suurus on projekti peamine navigeerimisraskus. Funktsiooni muutmisel loe alati koos vähemalt nelja kohta: sündmuse algus (`create/show/start`), mudelimuutus (`apply/update` või `EventPlan`), vaate taastamine (`refresh/redraw`) ja test/snapshot-salvestus.

## 11. `planner-gui`: kaardi, geomeetria ja paigutuse abiklassid

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `gui/BaseMapSelectionDialog.java` | JavaFX dialoog Maa-ameti ala valimiseks. Võtab EPSG:3301 piirid, arvutab optimaalse eraldusvõime, teeb debounce'itud taustal preview-päringu ja lubab kaarti hiirega nihutada/suumida. Tagastab `BaseMapDownload`; kasutab `MaaAmetWmsClient`. |
| `gui/CablePathHelper.java` | Ehitab kaablipunktid: allika keskpunkt + routePoints + tarbija elektriankur. Telgi keskme arvutab mõõtudest, ala/joone oma bounding box'ist. Kasutavad joonistus, pikkus ja veebiga kooskõla testid. |
| `gui/CableDisplayHelper.java` | Kaabli värv/paksus/tüübi lühinimi, mõõdetud pikkus, tekstisilt ja geomeetrilise teepikkuse keskpunktis olev sildi vaikekoht. Alternatiivne ühendus saab „Erand” prefiksi. |
| `gui/CablePolylineHelper.java` | Väike JavaFX `Polyline` adapter, mis loob joone ning uuendab route point'i või viimast punkti. |
| `gui/CableRouteGeometry.java` | Leiab punktile lähima murdjoone segmendi projektsiooni abil; kasutatakse uue kaablivahepunkti õigesse indeksisse sisestamiseks. |
| `gui/CableRouteEditor.java` | Mudelitaseme GUI-adapter kaabli vahepunkti lisamiseks, asendamiseks, eemaldamiseks ja puhastamiseks nii vaikimisi kui alternatiivsel ühendusel. |
| `gui/MapImageSnapshotter.java` | JavaFX `snapshot` eksport kogu kaardist või nähtavast viewport'ist. Võtab ajutiselt visuaalse zoom-transformi maha, teeb õiges pikslialas pildi ja taastab skaala `finally` plokis. |
| `gui/MapScaleBarCalculator.java` | Valib jooksva `pixelsPerMeter × zoom` põhjal loetava 1/2/5×10ⁿ meetripikkuse ja vormistab m/km sildi. Kasutavad desktopi kaardi mõõtkava ja test. |
| `gui/MarkerIconFactory.java` | Ehitab markeritüübi JavaFX primitive-kujudest. Need ikoonid on kaardi markerid, mitte objektinimekirja 16×16 legendiikoonid. |
| `gui/ObjectTypeIcon.java` | Objektinimekirja ja PDF/veebilegendi vektorikoonide enum. `graphic()` teeb JavaFX `Polyline` komponendi; koordinaate võrreldakse `WebViewLegendIcon`-iga. |
| `gui/TextReferenceGeometry.java` | Lõikab viitejoone pööratud tekstikasti servani, mitte keskpunktini. Teisendab joone vektori kasti lokaalkoordinaati, leiab ristumise ja pöörab tagasi. |
| `gui/PlacementDetailsDialog.java` | Ühine „mida lisada?” JavaFX vorm telgi, kilbi, kujundi, teksti, markeri, ala, joone ja aia jaoks. Dünaamilised väljad, valideerimine, värv/opacity/mõõdud ning aiaringi eelvaade. Tagastab immutable `PlacementDetails` record'i. |
| `gui/PlanSettingsDialog.java` | Plaani nimi, festival, map scale, sildifondid ja aluskaardi vahetus. Annab kaardivaliku callback'i `BaseMapSelectionDialog`/failivaliku avamiseks. |

## 12. `planner-gui`: inventar, elekter ja raportitekst

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `gui/CableInventorySummaryService.java` | Koondab kaablid tüübi, kaardil mõõdetud pikkuse, alternatiivühenduse ja kasutaja „pikkusjuppide” teksti järgi. Regex mõistab mh kordusmärget nagu `3x20 m`; eristab parsitud juppe ja ülevaatamist vajavat vabateksti. |
| `gui/CableInventoryTextFormatter.java` | Muudab eelneva teenuse read eestikeelseks inventaritekstiks: ühendus, tüübi kokkuvõte, jupiarv ja pikkus. |
| `gui/FenceReportTextFormatter.java` | Lisab raportisse aiakogused, pikkused, grupid, kõrguse ja aiakivid `FenceInventoryService`/`InventorySummaryService` põhjal. |
| `gui/FestivalSummaryTextFormatter.java` | Teeb festivaliülese kokkuvõtte ainult kasutuses olevatest imporditud Tartu elektrikappidest ning ühendab nende plaanide nimed. |
| `gui/ObjectReportTextFormatter.java` | Loetleb grupid, objektid, mõõdud, märkmed ja inventari; oskab organizer-profiilis tehnilised objektid ning nendega seotud tekstid välja jätta. |
| `gui/PlanOverviewTextFormatter.java` | Raporti päis ja plaani üldarvud. |
| `gui/PowerReportTextFormatter.java` | Vormistab `PowerHierarchyService` puu: kilbid, väljundid, koormus, tarbijad, seadmed ja ühendamata tarbijad. |
| `gui/CableReportTextFormatter.java` | Lisab kaabliinventari raportiosa. |
| `gui/ReportTextExporter.java` | Komponeerib eelnevad formatterid valitud `ReportExportScope` järgi üheks TXT sisuks. |
| `gui/PowerLoadLevel.java` | Koormusastme enum ja lävendid/värvid (normaalne, hoiatus, ülekoormus), sh nullmahtuvuse turvaline käsitlus. Kasutab GUI ja PDF. |

## 13. `planner-gui`: failid, ajalugu ja eelistused

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `gui/ApplicationPreferences.java` | Avab stabiilse vana package-nimega Java `Preferences` node'i, et ümbernimetamine ei kaotaks kasutaja seadeid. |
| `gui/PlanDocumentState.java` | Hoidmata muudatus, viimase salvestuse edu/viga, akna pealkiri ja olekuriba tekst. Eraldab dokumendi oleku JavaFX kontrollidest. |
| `gui/PlanFileNames.java` | Lisab `.pplan` laiendi, asendab eksitava `.zip` laiendi ja käsitleb tõstutundetult. |
| `gui/PlanFileDialogs.java` | JavaFX open/save chooser ning salvestamata muudatuste „salvesta / ära salvesta / tühista” dialoog. |
| `gui/PlanFileSession.java` | Õhuke olekukiht `PlanFileService` ümber: aktiivne fail ja viimane kataloog uuenevad ainult õnnestunud load/save järel. |
| `gui/RecentPlanFiles.java` | Kuni 10 hiljutist olemasolevat plaani `Preferences`-is, MRU järjestus, duplikaatide ja kadunud failide puhastus. |
| `gui/StartupPlanFileResolver.java` | Normaliseerib käsurea esimese võimaliku `.pplan` tee absoluutseks; kasutatakse failiseose kaudu käivitamisel. |
| `gui/StartupPlanDialog.java` | Käivitusaken: hiljutised plaanid festivali kaupa puus ning valikud avada, luua või jätkata. |
| `gui/PlanHistory.java` | Geneeriline piiratud undo/redo ajalugu. `record` puhastab redo, ignoreerib võrdset olekut ja eemaldab vanima üle limiidi; `replaceCurrent` sobib preview-muudatuse commit'iks. `PlaaniseppApp` kasutab `PlanSnapshot` väärtustega. |

## 14. `planner-gui`: eksport

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `gui/MapImageExportScope.java` | PNG ulatus: kogu plaan või praegune vaade. |
| `gui/ReportExportScope.java` | Raporti detailsus/profiil (nt kompaktne ja detailsemad vaated). |
| `gui/PdfExportOptions.java` | PDF-i valikute immutable record: raporti ulatus, kaart ja legend. |
| `gui/PdfObjectLegendItem.java` | Ühe PDF legendirea andmed: ikoon, värv, nimi, detail ja koormusinfo. |
| `gui/ExportOptionsDialog.java` | JavaFX valikud PNG/TXT/PDF sisuulatuse jaoks. |
| `gui/ExportFileNames.java` | Turvalised vaikimisi nimed ja `.png`/`.pdf`/`.txt` laiendid. |
| `gui/ExportFileChooser.java` | Eksporditüübipõhised JavaFX save chooser'id. |
| `gui/PdfReportExporter.java` | PDFBoxi põhine dokument: map snapshot lehele sobitamine, tekstiraporti reamurdmine ja leheküljestamine, objektilegendi lehed, värvinäidised, kilbi taust ning koormusribad. Lisab lõpus leheküljenumbrid. |
| `gui/WebViewExportDialog.java` | Valib veebiprofiili ja faili, teisendab JavaFX kaardipildi PNG-ks, kutsub `WebViewExporter`, teeb brauseri eelvaateks ajutise lahtipakitud HTML-i ning näitab andmepiiri/jagamisjuhiseid. |

## 15. `planner-gui`: välised teenused ja uuendamine

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `gui/TartuPowerCabinetImportService.java` | Küsib Tartu ArcGIS FeatureServeri kihist plaani EPSG:3301 alasse jäävad püsivoolukilbid ja manused. Jackson loeb JSON-i. Imporditud allika ID kirjutatakse märkmetesse; `newCabinets` väldib kordusimporti ka siis, kui nimi on hiljem muudetud. |
| `gui/GitHubReleaseService.java` | Loeb asünkroonselt GitHub API viimase release'i, parsib semveri numbriliselt, platvormi ja sobiva asset'i ning nõuab GitHubi SHA-256 digestit. Ei blokeeri JavaFX thread'i. |
| `gui/ReleaseAssetDownloadService.java` | Laeb asset'i `.part` faili, arvutab voona SHA-256, võrdleb release'i digestiga ja alles siis teeb atomic/fallback move'i lõplikku asukohta. Vea korral kustutab kontrollimata ajutise faili. |

## 16. `planner-gui`: kujundusressursid

| Fail või failirühm | Eesmärk ja kasutus |
|---|---|
| `resources/ee/matteus/plaanisepp/gui/plaanisepp.css` | JavaFX CSS-i värvitokenid, light/dark reeglid, toolbar/sidebar/list/dialog/popup olekud ja pseudo-klassid. `UiTheme` paigaldab selle ainult UI chrome'ile, et kaardi eksport ei muutuks tumeda teema tõttu. |
| `gui/UiTheme.java` | Hoiab dark-mode eelistust, paigaldab CSS-i nõrkade viidetega surface'idele/popup'idele, lokaliseerib JavaFX-i sisemisi värvidialoogi tekste ja tõlgib mudeliolekud pseudo-klassideks. Eriti oluline reegel: map/export subtree ei tohi saada UI theme'i. |
| `resources/maps/tavakaart.png` | Sisseehitatud näidistavakaart uue plaani fallback'iks; `PlanFactory` viitab sellele classpath URL-iga. |
| `resources/maps/ortofoto.png` | Sisseehitatud ortofoto fallback/algne alternatiivkaart; `PlaaniseppApp` oskab sisseehitatud kaarte vahetada. |
| `resources/icons/plaanisepp.png` | Suur lähte-/runtime rakenduse ikoon JavaFX aknale. |
| `resources/icons/plaanisepp-16.png` | Linuxi hicolor 16×16 rakenduse ja MIME ikoon. |
| `resources/icons/plaanisepp-22.png` | Linuxi hicolor 22×22 rakenduse ja MIME ikoon. |
| `resources/icons/plaanisepp-32.png` | Linuxi hicolor 32×32 rakenduse ja MIME ikoon. |
| `resources/icons/plaanisepp-48.png` | Linuxi hicolor 48×48 rakenduse ja MIME ikoon. |
| `resources/icons/plaanisepp-64.png` | Linuxi hicolor 64×64 rakenduse ja MIME ikoon. |
| `resources/icons/plaanisepp-app-256.png` | Linuxi `jpackage` rakenduse ikoon ja 256×256 hicolor variant. |
| `resources/icons/plaanisepp-app.ico` | Windowsi rakenduse/installer'i mitmesuuruseline ikoon. |
| `resources/icons/plaanisepp-plan-128.png` | Linuxi `.pplan` failitüübi ikoon. |
| `resources/icons/plaanisepp-plan.ico` | Windowsi `.pplan` failitüübi ikoon. |

## 17. Operatsioonisüsteemi pakendifailid

| Fail | Eesmärk ja kasutus |
|---|---|
| `src/main/jpackage/linux/plaanisepp.desktop` | Freedesktop launcher'i mall: nimi, executable, ikoon, kategooria ja MIME tüübid. `jpackage` asendab placeholder'id. |
| `src/main/jpackage/linux/plaanisepp.spec` | Kohandatud RPM spec-mall. Paigaldab app-image'i, eri mõõdus ikoonid ja `.pplan` MIME ikoonid, säilitab vana paketinime upgrade'i `Provides/Obsoletes` kaudu ning värskendab desktop/MIME cache'e. |
| `src/main/jpackage/linux/pplan.properties` | Linuxi `.pplan` file association: laiend, MIME, kirjeldus ja PNG ikoon. |
| `src/main/jpackage/windows/pplan.properties` | Sama Windowsi installerile, ICO ikooniga. |

## 18. CI, release ja brauseritest

| Fail | Eesmärk, loogika ja kasutus |
|---|---|
| `.github/workflows/ci.yml` | Iga push/PR: checkout, Temurin Java 25, Gradle setup ja `./gradlew clean test --no-daemon`. |
| `.github/workflows/release.yml` | `v*` tag: kontrollib tagi ja Gradle versiooni võrdsust, ehitab Linuxi RPM + tar.gz ning Windowsi EXE, kogub SHA256SUMS ja loob/uuendab GitHub Release'i. |
| `scripts/test-web-view.cjs` | Playwrighti Chromiumi test genereeritud `file://` veebipaketile. Kontrollib SVG kuju/suurust, aiavõrku, valikut, nähtavust, otsingut, printi, desktop/mobile paigutust, pan/pinch'i ning organizer/technician/permit andmepiiri. |

## 19. Core'i testifailid

Kõik selles ja järgmises jaotises olevad failid kasutavad JUnit 5. Test on sageli kõige kiirem täpne spetsifikatsioon küsimusele „mis peaks juhtuma ääreolukorras?”.

| Testifail | Mida see lukustab |
|---|---|
| `core/map/MaaAmetWmsClientTest.java` | EPSG:3301 URL, hallkaardi teenus, px/m ja liiga suure päringu varajane keeld. |
| `core/model/DistributionPanelTest.java` | Allavoolu koormuse kandumine üles ja elektritsükli keeld. |
| `core/model/EquipmentContainerTest.java` | Seadme ID, vaikimisi/alternatiivne toide, ühine käitumine ja muutmatu list. |
| `core/model/EventPlanChecklistTest.java` | Checklist add/rename/complete/move/remove ja soovituste olekute salvestus. |
| `core/model/EventPlanGeometryScalingTest.java` | Kogu piksligeomeetria skaleerimine ning bounds'i vahetusel maailma-asukoha säilimine. |
| `core/model/EventPlanObjectLayerTest.java` | Ühe/mitme loogilise objekti ja kaabli stabiilne kihiliigutus. |
| `core/model/EventPlanPowerConnectionTest.java` | Ühenduste valideerimine, alternatiivid, ID säilimine, seadmete jaotus, reconnect/edit/default promotion ja vigaste viidete puhastus. |
| `core/model/FenceRowTest.java` | Aia füüsiline geomeetria, joint'id, avatud/suletud/hargnev võrk, lukud, split/remove/migration ja numbriline stabiilsus. |
| `core/model/PowerConnectableTest.java` | Elektriankru suhtelisuse säilimine objekti liigutamisel. |
| `core/model/TextObjectTest.java` | Allikaviite eemaldamise ohutu muutumine staatiliseks tekstiks. |
| `core/service/FenceInventoryServiceTest.java` | Aedade koond grupi ja füüsilise pikkuse järgi. |
| `core/service/FenceRingGeneratorTest.java` | Suletud ring, tegelik raadius/hälve ja vigaste sisendite keeld. |
| `core/service/GeometryCalculatorTest.java` | Joone/hulknurga/ringi/ristküliku mõõtude valemid. |
| `core/service/InventorySummaryServiceTest.java` | Aiavõrgud, joint'i ühekordne lugemine, käsiparandused, eraldiseisev ja objektipõhine inventar. |
| `core/service/PlanFactoryTest.java` | Uue plaani neutraalne algolek. |
| `core/service/PlanFileServiceTest.java` | `.pplan` kõige põhjalikum leping: versioonid, migratsioonid, kõik objektiväljad, ZIP/pilditurve, atomic-save, kaardid, kihid, elekter ja round-trip. |
| `core/service/PlanSnapshotServiceTest.java` | Sõltumatu restore, snapshot equality ja pildicache. |
| `core/service/PowerHierarchyServiceTest.java` | Kogu elektripuu, seadmed, väljundid ja ühendamata tarbijad. |
| `core/service/WebViewBrowserFixture.java` | Testi-andmete generaator kolmele veebiprofiilile; Gradle'i `webViewBrowserFixture` käivitab seda enne Playwrighti. |
| `core/service/WebViewExporterTest.java` | JSON skeem/profiilid, geomeetria, turvaline HTML-süst, ZIP, nähtavus, markerid ja kaablid. |
| `core/service/WebViewLegendMapperTest.java` | Aiavõrgu loogiline koondamine ning legendi detailid/identiteedid. |

## 20. GUI testifailid

| Testifail | Mida see lukustab |
|---|---|
| `gui/ApplicationPreferencesTest.java` | Eelistuste vana node jääb package-rename järel alles. |
| `gui/CableInventorySummaryServiceTest.java` | Kaardipikkus, jupid, alternatiivid ja `3x20 m` parser. |
| `gui/CablePathHelperTest.java` | Ala/joone bounding-box keskpunkt ning elektriankru nihe. |
| `gui/CableRouteEditorTest.java` | Alternatiivse kaabli route'i sõltumatu muutmine ja erandi silt. |
| `gui/FestivalSummaryTextFormatterTest.java` | Ainult voolu andvad Tartu kilbid ja plaanide koond. |
| `gui/GitHubReleaseServiceTest.java` | Release JSON, numbriline semver, puuduv meta ja SHA-256. |
| `gui/MapScaleBarCalculatorTest.java` | Loetav meetermõõt ja km vorming. |
| `gui/ObjectReportTextFormatterTest.java` | Kujundi õige ringi/ristküliku nimi legendis. |
| `gui/ObjectTypeIconTest.java` | Kõigi ikoonide graafika loomine. |
| `gui/PdfReportExporterTest.java` | Aiaraport, eraldi legendileht ja mõistlik leheküljestus. |
| `gui/PlaaniseppAppOrganizerViewTest.java` | Organizer-vaade peidab elektriobjektid ja seadme toiteinfo. |
| `gui/PlaaniseppAppPlacementShortcutTest.java` | Numbriklahvide järjekord tava- ja organizer-menüüs ning abi tekst. |
| `gui/PlaaniseppAppUpdateLauncherTest.java` | Windowsi installeri käivitus ja Exploreri avamise käsk. |
| `gui/PlanDocumentStateTest.java` | Dirty/clean/save-error, aknapealkiri ja viimase eduka salvestuse säilimine. |
| `gui/PlanFileNamesTest.java` | `.pplan` laiendi normaliseerimine. |
| `gui/PlanFileSessionTest.java` | Aktiivse faili/kataloogi muutumine ainult õnnestunud operatsioonil. |
| `gui/PlanHistoryTest.java` | Undo/redo, redo puhastus, võrdsed olekud, limiit ja current-state asendus. |
| `gui/PowerLoadLevelTest.java` | Koormuslävendid ja nulliga jagamise vältimine. |
| `gui/RecentPlanFilesTest.java` | MRU järjestus, puuduvad failid, duplikaadid ja kümne faili piir. |
| `gui/ReportTextExporterTest.java` | Kõik raportiosad, organizer andmepiir, aiavõrgu ühekordsus ja elektrierandid. |
| `gui/StartupPlanFileResolverTest.java` | Käsurea tee puudumine/normaliseerimine ja ainult esimene argument. |
| `gui/TartuPowerCabinetImportServiceTest.java` | Allika märkmed/ID, kordusimpordi vältimine ja samanimelised eri ID-d. |
| `gui/TextReferenceGeometryTest.java` | Viitejoone kasti serva lõikamine mitme pöördenurga juures. |
| `gui/UiThemeTest.java` | Theme'i piir kaardi suhtes, taaskasutatud rea pseudo-olekud, drop-indikaator ja ressursi pakkimine. |
| `gui/UserGroupChoicesTest.java` | Sisemised süsteemigrupid ei ilmu kasutaja grupivalikusse. |
| `gui/WebViewExportDialogTest.java` | Turvaline veebiekspordi vaikimisi failinimi. |
| `gui/WebViewLegendIconTest.java` | Core'i veebilegend ja GUI legend kasutavad täpselt sama vektorgeomeetriat. |

## 21. Keerukaimad algoritmid lahti seletatult

### 21.1 Aiavõrk kui graaf, mitte lihtsalt jooned

`FenceRow` on graafi serv ja `FenceJoint` on tipp. `EventPlan.fenceNetworkRows(id)` teeb ühendatud komponendi läbimise. Ühe nurga lohistamisel ei saa muuta ainult kahte koordinaati: `reshapeFenceNetwork` levitab piiranguid üle võrgu, sest iga rea füüsiline pikkus peab jääma samaks. Avatud võrgu äärepunkt annab süsteemile ankru; suletud ringis peab kuju lahenduma ilma „esimese” reata. Pärast arvutust `alignFenceRowsKeepingLengths` ja `synchronizeFenceRows` joondavad kõik read joint'idega.

`splitFenceRow` lisab füüsilise segmendipiiri kohta uue joint'i ja teise rea. `removeFenceJoint` lubab eemaldamist ainult siis, kui topoloogia saab kahe naaberrea ühendamisega säilida. Legacy parent/continuation viited teisendab `migrateLegacyFenceConnections` joint-mudeliks.

### 21.2 Elektrikoormuse rekursioon

Tavalise telgi nõudlus tuleb seadmete summast. Kui tarbija on `DistributionPanel`, peab ülesvoolu ühendus kandma tema kõikide väljundite taga olevat nõudlust. `powerDemandWatts(connection, visitedSourceIds)`:

1. leiab ühenduse tarbija;
2. võtab sellele ühendusele määratud seadmed;
3. kui tarbija on ka `PowerSource`, lisab tema allikast väljuvate ühenduste rekursiivse nõudluse;
4. kasutab visited-setti kaitseks vigase või legacy tsükli eest.

Uue ühenduse eel teeb `wouldCreatePowerCycle` graafiotsingu vastassuunas. `selectOutlet` kontrollib tüüpi ja jääkvõimsust; `usedWatts` oskab edit'i ajal praegust tarbijat ignoreerida.

### 21.3 Kaardivahetuse reprojektsioon

Objektid on pildipikslites, WMS bounds aga EPSG:3301 meetrites. Uue kaardi bounds'i ja tiheduse korral arvutab `reprojectPixelGeometry`:

- `factor = newPixelsPerMetre / previousPixelsPerMetre`;
- X-nihe bounds'ide vasakservade vahest;
- Y-nihe bounds'ide ülaservade vahest, sest pildil kasvab Y alla, maailmakoordinaadis põhja suund üles.

`transformPixelGeometry` rakendab sama affine teisenduse objektipositsioonidele, area/line punktidele, joint'idele, kaablivahepunktidele, ankru- ja sildinihetele ning teeb seda ka lukustatud objektidel sisemise ignore-lock meetodi kaudu. Lukustus on kasutajatoimingute, mitte failimigratsiooni/georefereerimise piirang.

### 21.4 `.pplan` tagasiühilduvus ja ohutus

`PlanFileService` kirjutab tüübi kaupa võtmed (`object.N...`, ühendused, kihid jne) `plan.properties` faili ning kaardid eraldi ZIP-kirjetesse. Lugemisel määravad `formatVersion` ja puuduvad võtmed fallback'id. Vanad plaintext-properties plaanid on eraldi legacy tee; ZIP-formaadi versiooni ei lubata plaintextina teeselda.

Ohutuselemendid:

- uuema formaadi avamine peatatakse, mitte ei arvata välju ära;
- ZIP-kirjete nimed ja suurused valideeritakse;
- PNG/JPEG signatuur ja dekodeeritav pilt kontrollitakse;
- byte-massiive kopeeritakse;
- salvestus kirjutab esmalt ajutisse faili ja ei riku ebaõnnestumisel vana plaani.

### 21.5 Undo/redo serialiseeritud snapshot'idega

UI ei klooni käsitsi kümneid muutuvaid domeeniklasse. `PlanSnapshotService.create` kasutab sama properties-kuju nagu failisalvestus. See annab kaks kasu: snapshot katab automaatselt suure osa püsivast mudelist ning `PlanSnapshot.equals` saab korduvad olekud välja filtreerida. Risk on samuti selge: kui uus väli jääb `PlanFileService` serialiseerimisest välja, puudub see nii failist kui undo/redo'st.

### 21.6 Veebiekspordi andmepiir

`WebViewMapper` ei serialiseeri domeeniobjekti automaatselt. Ta ehitab uued map'id lubatud võtmetega ja teeb profiili järgi filtreerimise. See on oluline, sest CSS-iga peitmine ei oleks andmekaitse: kasutaja saaks JSON-ist sisu ikkagi lugeda. `PERMIT` eemaldab peidetud objektid ja sisemised väljad core'is enne HTML-i loomist; `ORGANIZER` eemaldab elektri; `TECHNICIAN` sisaldab tehnilist infot.

`WebViewExporter` paneb sama JSON-i nii eraldi `plan.json` faili kui HTML-i sisse. HTML-i sisemine koopia väldib kohaliku `file://` fetch-piirangut. Script-elementi murdvad märgid escape'itakse enne asendust.

## 22. Millisest failist promptides alustada

| Kui küsid... | Palu esmalt vaadata... | Seejärel... |
|---|---|---|
| „Muuda telgi/ala/joone andmeid” | `EventPlan.java` + vastav model klass | `PlaaniseppApp` detaili `autoApply...` ja `draw...` |
| „Lisa uus objektitüüp” | `PlannerObject.java`, olemasolev lähim alamklass, `EventPlan.java` | `PlaaniseppApp`, `PlanFileService`, `WebViewMapper`, legendid, raportid, testid |
| „Paranda elektri arvutust” | `EventPlan` power meetodid | `PowerHierarchyService`, `PowerSummaryService`, power testid ja GUI refresh |
| „Paranda kaabli välimust/teed” | `CablePathHelper`, `CableDisplayHelper`, `CableRouteEditor` | `PlaaniseppApp.drawPowerConnection`, `WebViewMapper`, `client.js` |
| „Muuda aiatööriista” | `FenceRow`, `FenceJoint`, `EventPlan` fence meetodid | `FenceRingGenerator`, `PlaaniseppApp` fence meetodid, `FenceRowTest` |
| „Inventari kogus on vale” | `InventorySummaryService` | `FenceInventoryService`, `CableInventorySummaryService`, GUI `refreshInventory` |
| „Salvestatud fail ei taastu” | `PlanFileService` | vastav model, `PlanFileServiceTest`, `PlanSnapshotService` |
| „Undo ei taasta uut välja” | `PlanFileService` write/read | `PlanSnapshotService`, `PlanHistory`, `markDirty` call site |
| „Kaart on vales kohas või mõõdus” | `EventPlan.reprojectPixelGeometry` | `MaaAmetWmsClient`, `BaseMapSelectionDialog`, `PlaaniseppApp` zoom/render |
| „Desktopi UI kontroll ei uuene” | `PlaaniseppApp` vastav `create...` + `refresh...` | mudelimuutus ja `markDirty/redrawMap` |
| „Tume teema/dialoog näeb vale välja” | `plaanisepp.css` | `UiTheme`, kontrolli et map subtree ei oleks theme'i sees |
| „TXT raport” | `ReportTextExporter` | valdkonna `...TextFormatter` + summary service |
| „PDF” | `PdfReportExporter` | `PdfExportOptions`, `PdfObjectLegendItem`, map snapshot |
| „Veebivaate sisu” | `WebViewMapper` | `WebViewLegendMapper`, `client.js`, `index.html`, `WebViewExporterTest` |
| „Veebivaate paigutus/touch/print” | `index.html` + `client.js` | `scripts/test-web-view.cjs`, `docs/VEEBIVAADE.md` |
| „Uuenduse allalaadimine” | `GitHubReleaseService` | `ReleaseAssetDownloadService`, `PlaaniseppApp` update meetodid, release workflow |
| „Installer/release” | `planner-gui/build.gradle` | `release.yml`, jpackage ressursid |
| „Tartu kilbid” | `TartuPowerCabinetImportService` | `PlaaniseppApp` `importTartu...`/attachment meetodid |

Hea tulevane prompt võib olla näiteks:

> „Kaabli pikkuse kokkuvõte loeb `3x20 m` valesti. Alusta `CableInventorySummaryService` parserist ja selle testist; kontrolli, et `CableInventoryTextFormatter` ning `PlaaniseppApp.refreshInventory` jääksid kooskõlla.”

või:

> „Lisan objektile uue salvestatava välja. Kontrolli vastavat model klassi, `PlanFileService` write/read + round-trip testi, `PlanSnapshotService` undo mõju, `PlaaniseppApp` detaili auto-apply'd ja vajadusel `WebViewMapper` andmepiiri.”

## 23. Praktiline lugemisjärjekord

Kui eesmärk on projekt uuesti päriselt pähe saada, tasub lugeda selles järjekorras:

1. `README.md` — mida kasutaja rakendusega teeb.
2. `EventPlan.java` väljad ja avalike meetodite nimed — mis on süsteemi seisund ja reeglid.
3. `PlannerObject` ning objektide alamklassid — millest plaan koosneb.
4. `PowerConnection`, `PowerSource`, `DistributionPanel`, `PowerHierarchyService` — elektrimudel.
5. `FenceRow`, `FenceJoint`, `FenceRowTest` — aiagraaf.
6. `PlanFileServiceTest` ja alles siis `PlanFileService` — failivormingu leping enne detailset koodekit.
7. `PlaaniseppApp.start/createContent/redrawMap/refreshDetails/markDirty` — UI karkass.
8. Üks konkreetne vertikaalvoog otsast lõpuni, näiteks telgi lisamine: placement dialoog → `placeTent` → model → `markDirty` → `redrawMap` → save/test.
9. `WebViewMapper` → `WebViewExporter` → `index.html` → `client.js` — teine, read-only kasutajaliides.
10. Alles siis `ARENDUSPLAAN.md` — et seostada kood järgmiste ideedega.

## 24. Arhitektuurilised tähelepanekud

- Core/GUI moodulipiir on sisuliselt hea: arvutusi ja failivormingut saab testida ilma JavaFX-i käivitamata.
- `EventPlan` on teadlikult tugev agregaat, kuid sinna on kogunenud mitu valdkonda: kaart, aiagraaf, elekter, kihid, checklist ja nähtavus. Muudatusi tehes tuleb vältida invariandi dubleerimist GUI-s.
- `PlaaniseppApp` on 15k+ reaga selge „god class”. See ei tähenda, et seda tuleb kohe ümber kirjutada, kuid uue suure funktsiooni puhul tasub puhas arvutus või iseseisev olekumasin esmalt eraldi klassi tõsta.
- Mudel on valdavalt mutable ja UI joonistab palju osi uuesti. Seetõttu on `markDirty`, snapshot'i hetk ja `refresh/redraw` järjekord funktsionaalsuse osa, mitte ainult presentatsioon.
- `.pplan` ja undo kasutavad sama serialiseerimise alust. See on tugev järjepidevuse võit, kuid muudab `PlanFileService` iga uue püsiva välja kohustuslikuks kontrollpunktiks.
- Desktopi ja veebivaate renderdus on kaks eri implementatsiooni. Geomeetria/ikoonide/adaptiivse mõõdu reeglid peavad jääma testidega sünkrooni; neid ei jaga ühine renderdusmootor.
