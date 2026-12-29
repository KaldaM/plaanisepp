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
| Odav staatiline hosting ilma backendita | Sobib avalikule ekspordile. Tiimi kataloog ja programmist avaldamine vajavad serveripoolset teenust. |
| Keerukamad õigused hiljem | Tiimi kataloog nõuab Google’i sisselogimist ja tiimi liikmesust. Korraldajad saavad kõigi festivalide plaane muuta. |
| Sünkroonimine võiks ühtlasi avaldada | Avaldamine on teadlik eraldi toiming koos profiili, sihtrühma ja eelvaatega. |

## 2. Kasutaja töövood

**Avavaade:** „Tiimi pilveplaanid…” avab festivali plaanid ja küsib vajaduse korral Google’i kontot. „Ava Google Drive’ist…” laseb valida üksiku faili. Sisse saab logida ka eraldi. Hiljutisi plaane ja kohalikke faile saab avada ilma Google’ita.

**Google’i konto olekuribal:** vajuta akna paremas alanurgas Google’i nupule või liigu sellele klahviga `Tab` ja vajuta tühikuklahvi. Menüüst saab sisse logida, vaadata aktiivse konto nime ja Google’i tagastatud e-posti aadressi ning vahetada kontot. Konto valik kehtib selles aknas. „Tiimi pilveplaanid…” näitab tiimi kataloogi, „Ava Google Drive’ist…” avab failivalija ja „Drive’i töökoopiad…” näitab selle arvutiga seotud plaane. Kui versioon jõudis Drive’i, kuid selle viide jäi tiimi kataloogi saatmata, ilmub selle töökoopia Google’i menüüsse „Uuenda tiimi plaani viidet”. Edaspidi võiks siin näidata ka avatud plaani saatmata muudatusi ja lahendamata konflikti.

**Google’i sisselogimine pärast taaskäivitust.** Esimesel sisselogimisel kinnita brauseris konto ja luba Plaanisepal ühendust uuendada. Järgmisel käivitamisel taastab Plaanisepp viimati valitud konto taustal. Kontot näed avavaates ja olekuribal. „Google → Logi välja” eemaldab sellest arvutist salvestatud seansi. Teistes avatud akendes kehtib nende varasem konto kuni loa aegumiseni. Konto vahetamise katkestamisel jääb varasem valik alles.

Kui Google’i seansi uuendamine võrguvea tõttu ebaõnnestub, näitab olekuriba „Google · Ühendus puudub”. Pärast interneti taastumist vali olekuribalt **Google → Proovi uuesti**. Plaanisepp kontrollib ühendust sama kontoga ja kuvab õnnestumisel taas konto nime. Plaani avamine proovib samuti seansi taastada. Kui oled välja loginud või Google on loa tühistanud, näed „Google · Sisse logimata”.

Linuxis vajab seansi säilitamine programmi `/usr/bin/secret-tool` ja avatud Secret Service’i võtmehoidlat. Windowsis kasutab Plaanisepp süsteemi Credential Lockerit. Turvahoidla puudumisel töötab sisselogimine avatud aknas. Google’i menüüs on siis sellekohane märkus. Sisselogimise JSON-fail peab jääma arvutisse. Kohalikke töökoopiaid saab avada ka ühenduseta.

**Google → Ühenduse seaded:** tiimi kataloogi aadress määrab, millisest serverist küsitakse festivalide ja plaaniversioonide loendit. Sisselogimise JSON-fail määrab Plaanisepa Google’i töölauakliendi. Seda faili vajab praegune testversioon esmasel seadistamisel või kliendi vahetamisel. Igapäevasel kontovahetusel vali „Vaheta Google’i kontot…”.

**Kohalik kasutus:** programmi avamine ning kohalike plaanide loomine ja muutmine ei nõua sisselogimist. „Uus plaan” pakub „Ainult selles arvutis” (vaikimisi) või „Ühenda pilvega”. Pilve valikul küsitakse Google’i kontot, ühendust ja festivali. Võrguvea korral säilib loodud kohalik plaan ning pilveühenduse saab hiljem lõpule viia.

**Pilveplaanid:** avavaates on „Pilveplaanid”, konto ja ühenduse nimi (arenduses „Isiklik testpilv”). Festivalide loendis kuvatakse plaanid, viimase teadaoleva pilvemuudatuse aeg, võimalusel muutja, kohaliku koopia olemasolu ja sünkroonimise seis. Nupp „Värskenda” küsib uut seisu; offline-loend näitab viimase kontrolli aega.

**Importimine:** „Ava töökoopiana” loob püsiva kohaliku `.pplan` faili ja pilveseose. „Impordi kohaliku koopiana” teeb iseseisva faili ilma hilisema automaatse seoseta. Mõlemad avanevad olemasoleva `PlanFileService` kaudu. Uusima pilveseisu tõmbamine ei kirjuta kohalikke salvestamata ega saatmata muudatusi üle.

**Muutmine ja tagasisaatmine:** `Ctrl + S` salvestab kettale ka internetita. „Saada pilve” laadib üles just salvestatud hetktõmmise, kontrollib lähteversiooni ja näitab edukat tulemust alles kinnitatud serverivastuse järel. Taustal üleslaadimise ajal tehtud uued muudatused jäävad eraldi saatmata seisuks. Esimeses versioonis ei ole nähtamatut automaatsünkroonimist ega automaatset konfliktide liitmist.

**Avaldamine:** „Avalda veebivaade…” töötab nii kohaliku kui pilvega seotud plaaniga. Valitakse veebifestival, andmeprofiil ja ligipääs, avatakse olemasolev eelvaade ning vajutatakse avaldamisnuppu. Programmi salvestamine ja Drive’i saatmine ei muuda veebiversiooni. Näidatakse eraldi „Arvutisse salvestatud”, „Pilve saadetud” ja „Veebis avaldatud” aega ning kas veebiversioon on vanem.

**Veebis:** korraldaja leiab pärast Google’iga sisselogimist tiimi plaanid festivalide kaupa. Välisele partnerile jagatakse konkreetse avaldatud vaatamisversiooni linki, mis avaneb sisselogimiseta. Avalik link kuvab üksnes jagatud plaani ja selle lubatud andmed. Tiimi kataloog, teised plaanid ja Drive’i tööfailid jäävad tiimi ligipääsu taha.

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

| Kasutaja | Ligipääs |
| --- | --- |
| Tudengipäevade korraldaja | Logib Google’iga sisse ning näeb ja muudab kõigi festivalide plaane. Haldur annab korraldajale toimetajaõiguse kõigis tiimi festivalides ja vastavad Google Drive’i kirjutusõigused asukohaskeemide kaustas. |
| Välise jagamislingi saaja | Avab konkreetse avaldatud vaatamisversiooni sisselogimiseta. Jagamislink ei anna õigust tiimi kataloogi, algfaili ega teistele plaanidele. |

Vaatajarolli kasutati testis õiguste eristamiseks. Tudengipäevade tavaseadistuses on kõik korraldajad toimetajad ja välistele partneritele kataloogikontosid ei looda. Tootmises peab uue festivali lisamine andma sama korraldajate ringi ligipääsu ka sellele festivalile. Kataloogi liikmesus ja Google Drive’i failiload jäävad eraldi kontrollideks.

Jagamislingid lubavad vaadata ainult avaldamisel valitud ekspordiandmeid. Vaikimisi kasutatakse piiratud `PERMIT` profiili. Link on edastatav ja selle omanik saab jagatud vaadet avada. Avaldamise saab lõpetada. Varem alla laaditud koopia võib saajale alles jääda. Autenditud kataloogi, tööversioonide ja privaatsete failide vastused kasutavad `Cache-Control: private, no-store`. Avalikke ja privaatseid andmeid teenindatakse eraldi.

Avaldamiseks logib korraldaja Google’iga sisse ning teenus kontrollib serveris tema tiimiõigust. Külastaja sisselogimist ja eraldi parooliga festivali vaadet esimeses versioonis ei kavandata.

## 7. Avaldamise leping ja andmepiir

Taaskasuta `WebViewMapper`, `WebViewLegendMapper`, `WebViewExporter` ja olemasolevat `web-view/client.js` renderdust. Hostinguks on eelistatud versioonitud kliendikood + eraldi JSON ja kaart, et vältida suure aluskaardi dubleerimist. Senine üksik-HTML/ZIP jääb toimima; kogu vaadet ei kirjutata uude raamistikku ümber.

Veebiteenus ei serveeri suvalist üles laaditud aktiivset HTML-i oma autentimise päritolul. Võta vastu skeemiga piiratud ekspordiandmed ja valideeritud kaart, renderda usaldatud kliendikoodiga; rakenda suuruse-, MIME- ja skeemipiire, turvalist tekstikuvamist ning CSP-d. Kui üleminekuetapis kasutatakse olemasolevat HTML-i, vajab see eraldi isoleeritud päritolu/sandboxi lahendust, mida peab enne avaldamist turbeülevaatuses tõestama.

Andmeprofiil (`ORGANIZER`, `TECHNICIAN`, `PERMIT`) ja ligipääs (tiimi sisene või sisselogimiseta jagamislink) on sõltumatud. Avaliku MVP puhul luba ainult `PERMIT`; muud avalikud profiilid jäävad teadlikuks hilisemaks laienduseks. Märkmed ja tehnilised andmed eemaldab mapper enne üleslaadimist. Server valideerib avaliku profiili lubatud väljad; `.pplan` algfaili veebiteenusesse ei saadeta. Objektinimed ja kaardile kantud tekst võivad endiselt sisaldada siseinfot, mistõttu eelvaade on avaldamisvoo osa.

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

Näidiseeldus: 100 plaani × 3 vaadet × 5 säilitatavat revisjoni × 5 MB = umbes 7,5 GB. 1000 külastust päevas × 10 dünaamilist päringut = 10 000 päringut. See võib tasuta mahu sisse mahtuda, kuid päris aluskaartide suurus, päringute CPU aeg ja teised sama konto projektid muudavad tulemust. Realistlik eesmärk: 0 USD kuus väikeses testis; umbes 5 USD kuus baasina, kui tasuta CPU ei piisa, lisaks võimalik ületus ja maksud.

R2 aktiveerimise makseviisi nõue ja konto tegelikud limiidid kontrollitakse seadistamisel. Eelarveteavitus ei ole kululukk: lisa maksimaalne üleslaadimise suurus, ruumikvoot, päringupiirangud ja kasutusmõõdikud. Vanade avaldamiste koristus ei kustuta loataotluse kinnitatud revisjone ega konfliktikoopiaid. Drive’i täitumine/veebiteenuse limiit jätab kohaliku salvestuse tööle. OAuth verifitseerimine või turbeaudit võib olla suurim kõrvalkulu; seda ei peideta tasuta majutuse lubaduse taha.

### Enne esimest pärisfestivali: andmemahu ja kulude ülevaatus

- [ ] Mõõda vähemalt ühe 20 üritusega festivali põhjal D1 kataloogi, Drive’i plaanifailide ja R2 veebivaadete mahtu eraldi. Kohalikus katses lisasid 20 plaani, igaühel 20 Drive’i versiooni ja üks jagamislink, D1 andmebaasile 216 KiB. Failide sisu sellesse arvu ei kuulu.
- [ ] Mõõda suurte aluskaartidega veebivaateid ning loe R2-s kokku ka eelmised versioonid, suletud linkide failid ja pooleli jäänud avaldamiste koopiad. Lingi sulgemine ei vabasta praegu ruumi.
- [ ] Otsusta säilitamisaeg ja festivali mahupiir. Hinda viie viimase veebiversiooni alleshoidmist lingi kohta. Säilita kinnitatud loataotluste versioonid ja kontrolli enne kustutamist, et ükski aktiivne link koopiat ei kasuta.
- [ ] Kontrolli konto tegelikku kuu kasutust, lugemis- ja kirjutamispäringuid ning botiliikluse mõju. Katseta, et piirang peatab uue avaldamise enne tasulise mahu täitumist ja senine link jääb avatuks.

## 9. Teostusjärjekord Solile ja Terrale

Iga rida on eraldi piiritletud tööülesanne. Ära lase kogu tabelit korraga ühe suure muudatusena teostada. Sol lahendab kriitilised lepingud ja ülevaatuse; Terra rakendab kinnitatud etappe.

| Etapp / tegija | Töö ja failipiir | Valmimise tingimus |
| --- | --- | --- |
| 0 / Sol | Isiklik testkaust, OAuth scope’i ja samaaegse kirjutamise katsed; tulemused selle dokumendi kõrvale eraldi otsusena. Rakenduse üldist ümbertegemist ei tehta. | Kahe konto katsetulemused, valitud scope ja levitamispiirangud, tõestatud CAS või versioonifailide otsus. |
| 1 / Terra | `planner-gui` pilveteenused ja eraldi plaanide vaade; `planner-core` ainult vajalikud teenuselepingud. Login, juurkaust, festivalid, import, püsiv kohalik register. | Imporditud plaani saab pärast restarti ja internetita muuta/salvestada; lokaalne uus plaan ei nõua kontot. |
| 2 / Terra | Pilve saatmine, algversiooni jälgimine, konfliktid, retry, uue plaani pilvega sidumine. | Kaks klienti ei kaota kummagi muudatusi; katkestus/õiguste eemaldamine ei kaota kohalikku tööd. |
| 3 / Terra | Uus `web-portal/` Worker/R2/D1 projekt oma testidega, Google’i sisselogimisega tiimikataloog ja avaldaja autentimine; algul sünteetiline eksport. | Otsene privaatse JSON-i/kaardi/revisjoni URL on kaitstud; tiimiväline konto ei saa privaatseid andmeid. |
| 4 / Terra | Desktopi avaldamisdialoog/teenus, olemasolev mapper ja ekspordiressursid; privaatne ning avalik PERMIT, revisjonid, eemaldamine. | Programmist saadud link ja festivali avaleht töötavad; avalik pakett ei sisalda keelatud infot; poolik avaldamine ei riku eelmist. |
| 5 / Sol + Terra järjest | Sol vaatab õigused ja sünkroonimise üle, Terra parandab konkreetsed leiud ning kontrollib seadmeid. | Reaalsed Android, iPhone, tahvel ja desktop; kahte kasutajat hõlmav läbiv töövoog; dokumenteeritud kulu/mõõdetud suurte plaanide jõudlus. |
| 6 / hiljem | Vajaduse korral täiendavad veebivaate õigused ja eraldi otsus PWA kohta. | Õiguse eemaldamine, grupi/päritud õigused ja tokenivead testitud; avaldamiseks nõutav OAuth staatus lahendatud. |

Etapid 1–5 annavad töötava tiimikataloogi ja sisselogimiseta jagatavad veebivaated. Brauseri offline/PWA võib lisanduda hiljem. Desktopi offline-muutmine on eeltingimus.

Koodis alusta `PlanFileService` ja selle testidest, `RecentPlanFiles`, `WebViewMapper`, `WebViewExporter`, `WebViewExporterTest`, `planner-core/src/main/resources/web-view/` ning `scripts/test-web-view.cjs`. `PlanFileService.readMetadata` juba loeb plaani ja festivali nime. Pilvekoodekit ei dubleerita. Võrgutöö ei tohi blokeerida JavaFX thread’i; eraldi teenused ja controller peavad hoidma `PlaaniseppApp` muudatused väikesed. Esialgu ei lisata uut Gradle’i moodulit pelgalt abstraktsiooni pärast.

Võimalikud uued klassid: `CloudConnection`, `CloudPlanBinding`, `LocalWorkingCopyRepository`, `DrivePlanService`, `SyncCoordinator`, `PublicationService`, `CloudPlansController`. Täpne paigutus otsustatakse etapis 1; ärimudelit ja Google’i SDK-d ei seota põhjendamatult kokku.

## 10. Kontrollid ja üleandmine

Java muudatus: alusta `./gradlew :planner-core:test` või `./gradlew :planner-gui:test`; mooduliteülese voo puhul `./gradlew test`, Java 25 ja checked-in wrapper. Veebieksporti muutes käivita `./gradlew :planner-core:webViewBrowserFixture --no-daemon` ja `node scripts/test-web-view.cjs` vastavalt veebijuhendile. Portaalile lisa oma dokumenteeritud testikäsk etapis 3. Kõigi muudatuste puhul `git diff --check`.

Kohustuslikud stsenaariumid:

- Lokaalne uus plaan, pilvega uus plaan, hilisem sidumine, iseseisvaks koopiaks import, festivali valik.
- Offline-muutmine, restart, aegunud login, puuduv aluskaart, täis ketas ja katkestatud upload.
- Kahe konto samaaegne muutmine, vastuse kadumine pärast edukat upload’i, kausta/faili eemaldamine ja õiguste muutus.
- Aegunud sessioon, tiimiväline konto, teise organisatsiooni ID proovimine, otsesed privaatsed andme- ja revisjonilingid ning avaldatud lingi sulgemine.
- Avaliku PERMIT toorandmete kontroll, mitte ainult nähtavate nuppude kontroll; kasutajateksti XSS-katse ja vigane/suur üleslaadimispakett.
- Kaardi liigutamine, pinch, legend, otsing, tagasi festivali, print/PDF: desktop 1440 px, telefon 390 px, tahvel 768–1024 px, mõlemad suunad ning füüsilised seadmed. Mõõda laadimisaega ja mälu ühe päris suure plaaniga; emulatsioon üksi pole lõppkontroll.
- Kohalik muudetud plaan, Drive’i versioon ja avaldatud hetktõmmis erinevad: kõik kolm olekut peavad olema arusaadavad.

Üleminek Tudengipäevadele toimub pärast testpilve vastuvõttu: organisatsiooni haldur määrab juurkausta ja avaldajad; kontrollitakse kausta tüüpi, Google’i levitamisnõudeid ning tegelikke lugemis-/kirjutamisõigusi. Test- ja tootmiskeskkonnal on eraldi OAuth konfiguratsioon, andmehoidlad ja ühenduse ID. Pelgalt nähtava ühenduse nime vahetamine ei suuna olemasolevaid töökoopiaid teise kausta. Faile ega avalikke linke ei migreerita automaatselt.

### Esimese töökorra prompt Solile

> Loe `AGENTS.md` ja `docs/PILV_JA_VEEB.md`. Teosta ainult etapp 0: tõesta Google OAuth scope’i sobivus valitud isikliku testkausta olemasolevate ja kahe kasutaja loodud failidega ning Drive v3 samaaegse binaarkirjutamise konfliktikaitse. Kui tingimuslik asendamine pole tõestatav, määra muutumatute versioonifailide täpne leping. Kontrolli paroolikaitse tugeva räsi sobivust Worker Free piiridesse. Salvesta reprodutseeritavad katsed ja otsused faili `docs/PILV_TEHNILISED_OTUSED.md`, lisa piiratud järgmine ülesanne Terrale. Ära ühenda Tudengipäevade kausta. Puuduvate testkonto seadete korral tee esmalt sõltumatud kohalikud katsed ja kirjelda, milline tulemus ootab päris API kontrolli; ära märgi seda tõestatuks.

### Järgmise töökorra prompt Terrale

> Loe `AGENTS.md`, `docs/PILV_JA_VEEB.md` ja etapi 0 otsused. Teosta ainult etapp 1: Google’i login, valitav testjuurkaust, festivalide loend ja `.pplan` import püsivaks lokaalseks töökoopiaks. Säilita konto-vaba kohalik kasutus ja offline-muutmine. Taaskasuta `PlanFileService`, ära muuda failivormingut ega lisa avaldamist. Lisa taaskäivituse, võrguvea ja püsiva töökoopia testid. Käivita kitsad testid ning mooduliteülese muudatuse korral `./gradlew test`; uuenda etapi seisu ainult kontrollitud tulemuste põhjal.

## 11. Plaani versiooniajalugu

Hiljem lisa tiimi plaani juurde **„Versiooniajalugu”**, kus on näha näiteks viis viimast Drive’i salvestust. Kuva salvestamise aeg ja võimalusel autor. Paralleelsed harud peavad olema eristatavad. Vana versiooni saab esmalt eraldi töökoopiana avada, et selle sisu enne taastamist kontrollida.

**Konfliktiharude avamine:** Kui aktiivseid harusid on kaks ja üks on juba avatud, vali konfliktiribal **Ava teine haru uues aknas**. Rohkemate harude puhul saad valida, millise kõrvale avad. Tiimi loendis avab **Ava uues aknas** valitud konfliktiharu eraldi töökoopiana. Esimese akna salvestamata muudatused säilivad. Teisest aknast saab vajalikud objektid üle kopeerida. Haru avamine ega kleepimine ei lahenda konflikti automaatselt. Saada ühendatud plaan pilve ja vali seejärel **Jäta haru aktiivseks…**.

**„Taasta see versioon”** avaldab vana plaanisisu uue Drive’i versioonina ja uuendab kinnituse järel kataloogiviidet. Praegune versioon jääb ajalukku. Taastamine nõuab festivali toimetajaõigust ja vajalikke Drive’i faililube. Viis kirjet on vaate vaikimisi piir. Drive’is säilitamise ja kustutamise kord otsustatakse eraldi.
