# Drive’i töökoopiad ja festivali veebilehed

Üle vaadatud 7. septembril 2026. Staatus: **teostusplaan, mitte valmis funktsioon**. See dokument asendab `ARENDUSPLAAN.md` jaotiste 22–24 varasema pilve- ja avaldamiskava vastuolulised soovitused. Staatilise ekspordi kasutusjuhend jääb faili [VEEBIVAADE.md](VEEBIVAADE.md).

## 1. Otsus ja Luna plaani parandused

Säilitame Java desktopi, `.pplan` failid ja olemasoleva veebieksportija. Google Drive hoiab muudetavaid plaane; väike veebiteenus hoiab eraldi avaldatud vaatamisversioone ja festivali kataloogi. Esimene testkeskkond kasutab isiklikku Google Drive’i kausta. Tudengipäevade kausta ei ühendata arenduse käigus.

| Varasem suund | Täpsustatud otsus ja põhjus |
| --- | --- |
| Ajutine cache, offline esialgu ainult vaatamine | Püsiv lokaalne töökoopia, mida saab internetita avada, muuta ja salvestada ilma rakenduse seatud aegumiseta. |
| `Ctrl + S` tähendab Drive’i salvestamist | `Ctrl + S` salvestab esmalt turvaliselt kettale; „Saada pilve” on alguses eraldi tegevus. Kasutaja näeb mõlema salvestuse seisu. |
| Festivali grupeerimine hiljem | Festival ja valitud juurkaust kuuluvad esimesse pilvekasutuse etappi. |
| Enne üleslaadimist kontrolli muutmisaega | Ainult eelkontroll ei välista kahe kirjutaja võidujooksu. Tingimuslik kirjutamine vajab tõestust; selle puudumisel säilitatakse eraldi versioonifailid. |
| Odav staatiline hosting ilma backendita | Sobib avalikule ekspordile. Parooliga kaitstud andmete väljastamine ja programmist avaldamine vajavad serveripoolset teenust. |
| Keerukamad õigused hiljem | Kaitstud veebivaate esimene versioon peab juba kaitse jõustama. Google’i kaustaõiguste automaatne kasutamine on eraldi järgnev etapp. |
| Sünkroonimine võiks ühtlasi avaldada | Avaldamine on teadlik eraldi toiming koos profiili, sihtrühma ja eelvaatega. |

## 2. Kasutaja töövood

**Kohalik kasutus:** programmi avamine ning kohalike plaanide loomine ja muutmine ei nõua sisselogimist. „Uus plaan” pakub „Ainult selles arvutis” (vaikimisi) või „Ühenda pilvega”. Pilve valikul küsitakse Google’i kontot, ühendust ja festivali. Võrguvea korral säilib loodud kohalik plaan ning pilveühenduse saab hiljem lõpule viia.

**Pilveplaanid:** avavaates on „Pilveplaanid”, konto ja ühenduse nimi (arenduses „Isiklik testpilv”). Festivalide loendis kuvatakse plaanid, viimase teadaoleva pilvemuudatuse aeg, võimalusel muutja, kohaliku koopia olemasolu ja sünkroonimise seis. Nupp „Värskenda” küsib uut seisu; offline-loend näitab viimase kontrolli aega.

**Importimine:** „Ava töökoopiana” loob püsiva kohaliku `.pplan` faili ja pilveseose. „Impordi kohaliku koopiana” teeb iseseisva faili ilma hilisema automaatse seoseta. Mõlemad avanevad olemasoleva `PlanFileService` kaudu. Uusima pilveseisu tõmbamine ei kirjuta kohalikke salvestamata ega saatmata muudatusi üle.

**Muutmine ja tagasisaatmine:** `Ctrl + S` salvestab kettale ka internetita. „Saada pilve” laadib üles just salvestatud hetktõmmise, kontrollib lähteversiooni ja näitab edukat tulemust alles kinnitatud serverivastuse järel. Taustal üleslaadimise ajal tehtud uued muudatused jäävad eraldi saatmata seisuks. Esimeses versioonis ei ole nähtamatut automaatsünkroonimist ega automaatset konfliktide liitmist.

**Avaldamine:** „Avalda veebivaade…” töötab nii kohaliku kui pilvega seotud plaaniga. Valitakse veebifestival, andmeprofiil ja ligipääs, avatakse olemasolev eelvaade ning vajutatakse avaldamisnuppu. Programmi salvestamine ja Drive’i saatmine ei muuda veebiversiooni. Näidatakse eraldi „Arvutisse salvestatud”, „Pilve saadetud” ja „Veebis avaldatud” aega ning kas veebiversioon on vanem.

**Veebis:** püsiv portaali avaleht → festivalid → avaldatud plaanid → plaan. Tagasi festivali juurde pääseb igalt plaanilt. Otsida saab festivali ja plaani nime järgi. Kaitstud kataloog ei avalda enne autentimist festivalide/plaanide nimesid, pilte ega metaandmeid; avalik kataloog sisaldab ainult avalikuks loetlemiseks valitud vaateid. Loataotluse link võib olla avalik, kuid kataloogis loetlemata.

## 3. Drive’i kaustad ja identiteet

Esialgne kokkulepe: valitud juurkausta otsesed alamkaustad on festivalid ja nende otsesed `.pplan` failid plaanid. Näiteks `Plaanisepp-test / Kevad 2027 / Toiduala.pplan`. Juurkausta plaanid kuvatakse „Festival määramata” all. Suvalist kogu Drive’i rekursiivset otsingut ei tehta. Otseteid esimeses etapis ei järgita; neid näidatakse toetamata kirjetena.

Kaustade ja failide ID-d on identiteet; nimi on muudetav silt. Kohalik sidumisregister hoiab `connectionId`, konto Google `sub`, `rootFolderId`, valikulist `sharedDriveId`, `festivalFolderId`, `fileId`, kohaliku faili teed, lähteversiooni, lähtefaili räsi ja viimase õnnestunud vahetuse aega. Tokenid ei kuulu sellesse registrisse ega `.pplan` faili. `.pplan` olemasolev `festivalName` on kuvatav nimi, mitte pilvekausta identiteet; nime lahknevus ei liiguta faile automaatselt.

Kasuta olemasolevat failivormingut 28 ja kaasatud aluskaarte. Kontrolli importimisel ka vanu välise kaarditeega faile: puuduva kaardi korral peab kasutaja saama selle lisada, mitte saama eksitavat täieliku offline-koopia kinnitust. Pilveseose külgmetaandmed peavad säilima rakenduse taaskäivitamisel, kuid neid ei dubleerita undo hetkeseisu.

Tavaline jagatud My Drive’i kaust ja Shared Drive on eri juhtumid. Adapter arvestab lehekülgedega, `supportsAllDrives`, `includeItemsFromAllDrives`, vajadusel `driveId`/`corpora`, prügikasti, failipõhiste `capabilities` väärtuste ja tegelike API-vigadega. Shared Drive’i päriskontroll tuleb teha enne selle toe valmiks märkimist; isiklik kaust üksi seda ei tõesta. [Google’i Shared Drive’i juhend](https://developers.google.com/workspace/drive/api/guides/enable-shareddrives).

## 4. Google OAuth: esimene tehniline otsustuskoht

Desktop kasutab süsteemset brauserit, authorization code + PKCE voogu, juhuslikku `state` väärtust ja ainult loopback-aadressile seotud ajutist callback-serverit. Desktopi OAuth kliendi konfiguratsioon ei ole turvaliselt peidetav saladus. Refresh-token salvestatakse OS-i turvahoidlasse; kui hoidla puudub, kasuta sessioonipõhist sisselogimist, mitte vaikimisi avateksti. Konto eemaldamine kustutab tokenid, kuid ei kustuta kasutaja töökoopiaid. [Google’i native OAuth juhend](https://developers.google.com/identity/protocols/oauth2/native-app).

Google’i `drive.file` annab failipõhise ligipääsu rakendusega kasutatud/loodud failidele. Seda tuleb esmalt katsetada; **kausta valimist ei tohi käsitleda tõendina, et rakendus näeb kõiki olemasolevaid ja tulevikus teiste loodud alamfaile**. Google’i kaustapiiranguga täielikku Drive scope’i ei saa lihtsalt küsida. Laiem `drive` scope on restricted ning kaustaga piirdumine jääb sel juhul rakenduse enda kontrolliks. Avalik levitamine võib nõuda verifitseerimist; restricted andmete serverisse jõudmine võib lisada turbeauditi nõude. See on oluline võimalik kulu, mitte ainult programmeerimistöö. [Scope’ide ametlik kirjeldus](https://developers.google.com/workspace/drive/api/guides/api-specific-auth).

Etapis 0 tuleb kahe testkontoga tõestada: olemasolevate failide leidmine, teise kasutaja loodud uus fail, alamkaust, lugemine, kirjutamine ja ligipääsu eemaldamine. Kui `drive.file` ei kata soovitud kaustapõhist kasutust, dokumenteerib Sol valiku: failide selgesõnaline Pickeriga lubamine (kasutuspiirang) või laiema scope’i juurutamine koos levitamisnõuetega. Piirangut ei tohi kasutajale täieliku kaustatoena esitleda. Isikliku prototüübi laiem scope ei tõesta veel organisatsioonis levitamise valmidust.

Arenduse OAuth projekt on eraldi; lisatakse ainult testkasutajad. External/Testing staatuses on Drive’i scope’idega refresh-token üldjuhul seitsmepäevane. See tähendab pilve uuesti sisselogimist, **mitte kohaliku plaani aegumist**. Tootmisse minekul tuleb OAuth staatus eraldi korrastada. [Google OAuth tokenite aegumine](https://developers.google.com/identity/protocols/oauth2).

## 5. Püsiv töökoopia ja konfliktid

Töökoopiad asuvad kasutaja püsivas andmekataloogis, mitte ajutiste failide/cache-puhastuse all. Salvestus kasutab ajutist faili ja ohutut asendamist olemasoleva teenuse mustri järgi. Kohalik plaan peab avanema ka 90 päeva pärast ilma võrgu, kehtiva tokeni või sama pilveühenduseta. Seda toetab taastetest, mitte arvuti kella muutmine.

Olekud: `LOCAL_ONLY`, `SYNCED`, `LOCAL_CHANGES`, `REMOTE_CHANGED`, `CONFLICT`, `AUTH_REQUIRED`, `ACCESS_DENIED`; võrgu kättesaadavus on eraldi tunnus. Dirty-olek mälus on eraldi kettale salvestatud, kuid pilve saatmata olekust. Saadetava koopia räsi ja operatsiooni ID püsivad katkestuse üle. `403/404` ei kustuta kohalikku faili; `429/5xx` kasutab piiratud backoff’i ja katkestamise võimalust.

Konfliktis säilivad kohalik töökoopia, selle alusversioon ja uus pilveversioon. Kasutaja saab avada pilveversiooni eraldi või saata oma töö eraldi koopiana. Algversiooni asendamist ei tehta vaikimisi. Võrgu timeout pärast üleslaadimist nõuab serveriseisu kontrollimist, mitte pimedat kordussaatmist; dubleerimist vähendab operatsiooni ID.

**Kirjutamisvõidujooks:** `GET modifiedTime/version → PATCH` ei ole atomaarne. Etapp 0 peab kontrollima konkreetse Drive v3 binaarüleslaadimise tingimusliku kirjutamise tuge ja kahte samaaegset klienti. `version` ei ole automaatselt `If-Match` token. Kui usaldusväärset tingimuslikku asendamist ei tõestata, on MVP turvaline varuvariant iga saatmise eraldi muutumatu `.pplan` versioonifail (loogiline plaani ID, alusversiooni ID, operatsiooni ID); paralleelsed harud kuvatakse konfliktina. Ühist „latest” manifesti ei kirjutata kaitseta üle ning üksnes ajatempel ei vali konflikti võitjat. See varuvariant tähendab, et „sama pilveplaan” ei pruugi olla üks ja sama Drive’i fail; vormistus kinnitatakse etapi 0 otsuses.

Drive’i automaatselt säilivad binaarfaili revisions ei ole tähtajatu varundus. Töökoopia ja konfliktikoopiad peavad säilima sellest sõltumatult. [Drive’i revisjonide säilitamine](https://developers.google.com/workspace/drive/api/guides/manage-revisions), [files.update leping](https://developers.google.com/workspace/drive/api/reference/rest/v3/files/update).

Juurdepääsu hilisem eemaldamine peatab uued pilvetoimingud, kuid juba alla laaditud faili ei saa usaldusväärselt tagasi võtta. See on tähtajatu kohaliku töö nõude teadlik tagajärg.

## 6. Veebimajutus ja ligipääs

Soovitus on **Cloudflare Worker + privaatne R2 + D1**. Worker teenindab portaali/API-t ja kontrollib õigusi; R2 hoiab avaldatud andmeid ja kaarte; D1 festivale, avaldamiskirjeid, õigusi ja sessioone. Avalik kliendikood võib olla staatiline, kaitstud plaaniandmed peavad läbima Workerit. Drive’i jagamislinki ega sinna pandud HTML-i ei käsitleta veebimajutusena. Eraldi pidevalt töötavat Java serverit pole vaja. See on arhitektuurisoovitus, mitte juba seadistatud teenus.

| Ligipääs | Esimene teostus |
| --- | --- |
| Parooliga festival | Soovitatud MVP: üks festivali vaatamisparool avab selle kaitstud kataloogi ja lubatud avaldamised. Parooli omamine ei anna Drive’i ega avaldamise õigust. |
| Avalik vaade | Eraldi avaldamiskirje ja eraldi ekspordipakett; vaikimisi `PERMIT`. Püsilink ning soovi korral muutumatu versioonilink loataotluse jaoks. |
| Google + Drive’i õigus | Järgnev etapp: server kontrollib konkreetse külastaja tegelikku ligipääsu seotud festivalikaustale ja vajadusel lähtefailile. Pelgalt Google’i login või käsitsi e-posti lubatud loend ei võrdu Drive’i õigustega. |

Parool ei asu HTML-is/JavaScriptis ega URL-is. Server hoiab soolatud aeglast parooliräsi, piirab katseid ning väljastab `Secure`, `HttpOnly`, `SameSite` sessiooniküpsise. Paroolivahetus tühistab vanad sessioonid. Räsi algoritm ja tugevad parameetrid tuleb mõõta Worker Free CPU-piiri vastu; turvet ei nõrgendata tasuta paketti mahtumiseks. Vajadusel kasutatakse odavat tasulist taset.

Kaitse kehtib HTML-ile, JSON-ile, kaartidele, pisipiltidele, ekspordile, kataloogile ja vanadele versioonidele. R2 avalik URL on välja lülitatud. Privaatsete vastuste jaoks `Cache-Control: private, no-store`; alguses ei kasutata privaatsete andmete CDN- ega service-worker-cache’i. Avalike ja privaatsete objektide võtmed ning avaldamiskirjed on lahus. Peidetud nupp, juhuslik URL ja `noindex` ei ole ligipääsukontroll.

Google’i õiguste etapp vajab eraldi web OAuth klienti ja serveripoolset Drive’i kontrolli külastaja volitusega; korraldaja token ei tõesta külastaja õigust. Gruppide, päritud õiguste ja piiratud alamkaustade korral kasutatakse tegelikke Drive’i ligipääsukatseid, mitte omakirjutatud e-posti ACL-i kopeerimist. Õiguse tulemust võib hoida kuni 5 minutit; see on kavandatud maksimaalne uute päringute ligipääsu eemaldamise viivitus. Kontrolli ebaõnnestumisel uusi andmeid ei väljastata. Serveris tokenite hoidmise, scope’ide ja Google’i verifitseerimise mõju hinnatakse enne selle etapi lubamist. Juba nähtud või alla laaditud sisu tagasi võtta ei saa.

Avaldajad logivad samuti Google’iga sisse, kuid nende õigus on **serveris määratud**: testis ainult omaniku `sub`, hiljem halduri määratud organisatsiooni/festivali avaldajad. Tavaline Drive’i vaataja ega festivali parooli teadja ei või avaldada ega eemaldada veebivaateid. Desktop saab lühiealise teenuse sessiooni süsteemse brauseri ning ühekordse PKCE-ga seotud koodivahetuse kaudu; Cloudflare haldustokenit ei jagata rakendusega.

## 7. Avaldamise leping ja andmepiir

Taaskasuta `WebViewMapper`, `WebViewLegendMapper`, `WebViewExporter` ja olemasolevat `web-view/client.js` renderdust. Hostinguks on eelistatud versioonitud kliendikood + eraldi JSON ja kaart, et vältida suure aluskaardi dubleerimist. Senine üksik-HTML/ZIP jääb toimima; kogu vaadet ei kirjutata uude raamistikku ümber.

Veebiteenus ei serveeri suvalist üles laaditud aktiivset HTML-i oma autentimise päritolul. Võta vastu skeemiga piiratud ekspordiandmed ja valideeritud kaart, renderda usaldatud kliendikoodiga; rakenda suuruse-, MIME- ja skeemipiire, turvalist tekstikuvamist ning CSP-d. Kui üleminekuetapis kasutatakse olemasolevat HTML-i, vajab see eraldi isoleeritud päritolu/sandboxi lahendust, mida peab enne avaldamist turbeülevaatuses tõestama.

Andmeprofiil (`ORGANIZER`, `TECHNICIAN`, `PERMIT`) ja ligipääs (`PASSWORD`, `PUBLIC`, hiljem `GOOGLE_DRIVE`) on sõltumatud. Avaliku MVP puhul luba ainult `PERMIT`; muud avalikud profiilid jäävad teadlikuks hilisemaks laienduseks. Märkmed ja tehnilised andmed eemaldab mapper enne üleslaadimist. Server valideerib avaliku profiili lubatud väljad; `.pplan` algfaili veebiteenusesse ei saadeta. Objektinimed ja kaardile kantud tekst võivad endiselt sisaldada siseinfot, mistõttu eelvaade on avaldamisvoo osa.

Soovituslikud metaandmed: `workspaceId`, `festivalId`, `planId`, `publicationId`, `revisionId`, `profile`, `accessMode`, `listed`, `sourceHash`, valikuline `sourceDriveFileId/sourceVersion`, `exportedAt`, `publishedAt`, `publishedBySub`, `schemaVersion`, `viewerVersion`. Kohalikust plaanist avaldamisel pole Drive’i viide kohustuslik. Google’i õigustega avaldamine nõuab kontrollitavat Drive’i seost.

Avaldamine: loo autentitud üleslaadimissessioon → laadi muutumatu revisjoni failid → valideeri terviklikkus/räsid → vaheta aktiivse revisjoni viit D1 tingimusliku tehinguga. Poolik üleslaadimine ei asenda töötavat lehte. Korduspäring kasutab idempotentsusvõtit; paralleelse avaldamise korral kontrollitakse oodatud revisjoni. Ühe plaani era- ja avalik vaade uuenevad eraldi. Avaliku muutmine privaatseks ei tühista varem levitatud koopiaid.

Minimaalne API: portaali sessioon, `GET festivals`, `GET festivals/{id}/publications`, `POST uploads`, `POST publications/{id}/commit`, `POST publications/{id}/unpublish`, ning kaitstud revisjonifailide lugemine. Iga päring kontrollib workspace’i/festivali õigust serveris. Avaldamise eemaldamine lõpetab uued päringud ka versioonilinkidel; avalikud vahemälud vajavad tühjendamist ja lühikest TTL-i. Loataotluse versioon jääb muutumatuks seni, kuni avaldaja selle eemaldab.

## 8. Kulu ja töökindlus

Hinnad kontrollitud 7.09.2026; allpool on eeldus väikese kasutuse kohta, mitte tasuta teenuse garantii.

| Teenus | Planeerimise alus |
| --- | --- |
| Drive API | Tavakasutus lisatasuta, kuid rakenduvad kvoodid ja konto kettamaht. [Google’i piirangud](https://developers.google.com/workspace/drive/api/guides/limits). |
| Workers | Free: 100 000 dünaamilist päringut päevas, piiratud CPU; Paid algab 5 USD/kuus ja võib lisada kasutustasu. [Hinnakiri](https://developers.cloudflare.com/workers/platform/pricing/). |
| R2 Standard | Tasuta maht 10 GB-kuud, 1 miljon Class A ja 10 miljonit Class B operatsiooni kuus; väljuv andmeliiklus tasuta. Ületus on tasuline. [Hinnakiri](https://developers.cloudflare.com/r2/pricing/). |
| D1 | Free: 5 GB kokku, 5 miljonit loetud ja 100 000 kirjutatud rida päevas. [Hinnakiri](https://developers.cloudflare.com/d1/platform/pricing/). |
| Domeen | Esialgu teenuse alamdomeen; oma domeen valikuline hilisem aastakulu. |

Näidiseeldus: 100 plaani × 3 vaadet × 5 säilitatavat revisjoni × 5 MB = umbes 7,5 GB. 1000 külastust päevas × 10 dünaamilist päringut = 10 000 päringut. See võib tasuta mahu sisse mahtuda, kuid päris aluskaartide suurus, paroolikontrolli CPU, teised sama konto projektid ja pahatahtlik liiklus muudavad tulemust. Realistlik eesmärk: 0 USD kuus väikeses testis; umbes 5 USD kuus baasina, kui tasuta CPU ei piisa, lisaks võimalik ületus ja maksud.

R2 aktiveerimise makseviisi nõue ja konto tegelikud limiidid kontrollitakse seadistamisel. Eelarveteavitus ei ole kululukk: lisa maksimaalne üleslaadimise suurus, ruumikvoot, päringupiirangud ja kasutusmõõdikud. Vanade avaldamiste koristus ei kustuta loataotluse kinnitatud revisjone ega konfliktikoopiaid. Drive’i täitumine/veebiteenuse limiit jätab kohaliku salvestuse tööle. OAuth verifitseerimine või turbeaudit võib olla suurim kõrvalkulu; seda ei peideta tasuta majutuse lubaduse taha.

## 9. Teostusjärjekord Solile ja Terrale

Iga rida on eraldi piiritletud tööülesanne. Ära lase kogu tabelit korraga ühe suure muudatusena teostada. Sol lahendab kriitilised lepingud ja ülevaatuse; Terra rakendab kinnitatud etappe.

| Etapp / tegija | Töö ja failipiir | Valmimise tingimus |
| --- | --- | --- |
| 0 / Sol | Isiklik testkaust, OAuth scope’i ja samaaegse kirjutamise katsed; tulemused selle dokumendi kõrvale eraldi otsusena. Rakenduse üldist ümbertegemist ei tehta. | Kahe konto katsetulemused, valitud scope ja levitamispiirangud, tõestatud CAS või versioonifailide otsus; mõõdetud paroolikontrolli CPU. |
| 1 / Terra | `planner-gui` pilveteenused ja eraldi plaanide vaade; `planner-core` ainult vajalikud teenuselepingud. Login, juurkaust, festivalid, import, püsiv kohalik register. | Imporditud plaani saab pärast restarti ja internetita muuta/salvestada; lokaalne uus plaan ei nõua kontot. |
| 2 / Terra | Pilve saatmine, algversiooni jälgimine, konfliktid, retry, uue plaani pilvega sidumine. | Kaks klienti ei kaota kummagi muudatusi; katkestus/õiguste eemaldamine ei kaota kohalikku tööd. |
| 3 / Terra | Uus `web-portal/` Worker/R2/D1 projekt oma testidega, parooliga festivalikataloog ja avaldaja autentimine; algul sünteetiline eksport. | Otsene privaatse JSON-i/kaardi/revisjoni URL on kaitstud; paroolivahetus ja avaldaja/vaataja eristus töötavad. |
| 4 / Terra | Desktopi avaldamisdialoog/teenus, olemasolev mapper ja ekspordiressursid; privaatne ning avalik PERMIT, revisjonid, eemaldamine. | Programmist saadud link ja festivali avaleht töötavad; avalik pakett ei sisalda keelatud infot; poolik avaldamine ei riku eelmist. |
| 5 / Sol + Terra järjest | Sol vaatab õigused ja sünkroonimise üle, Terra parandab konkreetsed leiud ning kontrollib seadmeid. | Reaalsed Android, iPhone, tahvel ja desktop; kahte kasutajat hõlmav läbiv töövoog; dokumenteeritud kulu/mõõdetud suurte plaanide jõudlus. |
| 6 / hiljem | Google Drive’i õigustega veebivaade ning eraldi otsus PWA kohta. | Õiguse eemaldamine, grupi/päritud õigused ja tokenivead testitud; avaldamiseks nõutav OAuth staatus lahendatud. |

Etapid 1–5 annavad täieliku kasutusvoo parooliga piiratud ja avaliku veebiga. Google’i õigustel põhinev veeb ning brauseri offline/PWA pole esimese tulemuse eeltingimused. Desktopi offline-muutmine on eeltingimus.

Koodis alusta `PlanFileService` ja selle testidest, `RecentPlanFiles`, `WebViewMapper`, `WebViewExporter`, `WebViewExporterTest`, `planner-core/src/main/resources/web-view/` ning `scripts/test-web-view.cjs`. `PlanFileService.readMetadata` juba loeb plaani ja festivali nime. Pilvekoodekit ei dubleerita. Võrgutöö ei tohi blokeerida JavaFX thread’i; eraldi teenused ja controller peavad hoidma `PlaaniseppApp` muudatused väikesed. Esialgu ei lisata uut Gradle’i moodulit pelgalt abstraktsiooni pärast.

Võimalikud uued klassid: `CloudConnection`, `CloudPlanBinding`, `LocalWorkingCopyRepository`, `DrivePlanService`, `SyncCoordinator`, `PublicationService`, `CloudPlansController`. Täpne paigutus otsustatakse etapis 1; ärimudelit ja Google’i SDK-d ei seota põhjendamatult kokku.

## 10. Kontrollid ja üleandmine

Java muudatus: alusta `./gradlew :planner-core:test` või `./gradlew :planner-gui:test`; mooduliteülese voo puhul `./gradlew test`, Java 25 ja checked-in wrapper. Veebieksporti muutes käivita `./gradlew :planner-core:webViewBrowserFixture --no-daemon` ja `node scripts/test-web-view.cjs` vastavalt veebijuhendile. Portaalile lisa oma dokumenteeritud testikäsk etapis 3. Kõigi muudatuste puhul `git diff --check`.

Kohustuslikud stsenaariumid:

- Lokaalne uus plaan, pilvega uus plaan, hilisem sidumine, iseseisvaks koopiaks import, festivali valik.
- Offline-muutmine, restart, aegunud login, puuduv aluskaart, täis ketas ja katkestatud upload.
- Kahe konto samaaegne muutmine, vastuse kadumine pärast edukat upload’i, kausta/faili eemaldamine ja õiguste muutus.
- Vale parool, katselimiit, aegunud sessioon, paroolivahetus, teise festivali/organisatsiooni ID proovimine, otsesed andme- ja vanade revisjonide lingid.
- Avaliku PERMIT toorandmete kontroll, mitte ainult nähtavate nuppude kontroll; kasutajateksti XSS-katse ja vigane/suur üleslaadimispakett.
- Kaardi liigutamine, pinch, legend, otsing, tagasi festivali, print/PDF: desktop 1440 px, telefon 390 px, tahvel 768–1024 px, mõlemad suunad ning füüsilised seadmed. Mõõda laadimisaega ja mälu ühe päris suure plaaniga; emulatsioon üksi pole lõppkontroll.
- Kohalik muudetud plaan, Drive’i versioon ja avaldatud hetktõmmis erinevad: kõik kolm olekut peavad olema arusaadavad.

Üleminek Tudengipäevadele toimub pärast testpilve vastuvõttu: organisatsiooni haldur määrab juurkausta ja avaldajad; kontrollitakse kausta tüüpi, Google’i levitamisnõudeid ning tegelikke lugemis-/kirjutamisõigusi. Test- ja tootmiskeskkonnal on eraldi OAuth konfiguratsioon, andmehoidlad ja ühenduse ID. Pelgalt nähtava ühenduse nime vahetamine ei suuna olemasolevaid töökoopiaid teise kausta. Faile ega avalikke linke ei migreerita automaatselt.

### Esimese töökorra prompt Solile

> Loe `AGENTS.md` ja `docs/PILV_JA_VEEB.md`. Teosta ainult etapp 0: tõesta Google OAuth scope’i sobivus valitud isikliku testkausta olemasolevate ja kahe kasutaja loodud failidega ning Drive v3 samaaegse binaarkirjutamise konfliktikaitse. Kui tingimuslik asendamine pole tõestatav, määra muutumatute versioonifailide täpne leping. Kontrolli paroolikaitse tugeva räsi sobivust Worker Free piiridesse. Salvesta reprodutseeritavad katsed ja otsused faili `docs/PILV_TEHNILISED_OTUSED.md`, lisa piiratud järgmine ülesanne Terrale. Ära ühenda Tudengipäevade kausta. Puuduvate testkonto seadete korral tee esmalt sõltumatud kohalikud katsed ja kirjelda, milline tulemus ootab päris API kontrolli; ära märgi seda tõestatuks.

### Järgmise töökorra prompt Terrale

> Loe `AGENTS.md`, `docs/PILV_JA_VEEB.md` ja etapi 0 otsused. Teosta ainult etapp 1: Google’i login, valitav testjuurkaust, festivalide loend ja `.pplan` import püsivaks lokaalseks töökoopiaks. Säilita konto-vaba kohalik kasutus ja offline-muutmine. Taaskasuta `PlanFileService`, ära muuda failivormingut ega lisa avaldamist. Lisa taaskäivituse, võrguvea ja püsiva töökoopia testid. Käivita kitsad testid ning mooduliteülese muudatuse korral `./gradlew test`; uuenda etapi seisu ainult kontrollitud tulemuste põhjal.
