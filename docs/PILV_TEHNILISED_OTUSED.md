# Pilve tehnilised otsused: etapp 0

Kuupäev: 8. september 2026

Ulatus: ainult isiklik testpilv, Google OAuth/Drive v3 konfliktikaitse ja festivali parooliräsi.

Tudengipäevade kausta ega kontot ei ühendatud.

## 1. Tulemus ja tõendatuse piir

Etapi 0 kohalik osa on reprodutseeritud, kuid Google Drive'i ja Cloudflare Workeri päriskatsed ei ole tehtud. Töökeskkonnas ei olnud OAuth desktop-kliendi konfiguratsiooni, kummagi testkonto tokenit, isikliku testkausta ID-d, Workeri projekti ega Cloudflare'i kontoseadeid. Kontrolliti failinimesid, keskkonnamuutujate **nimesid** ja hoidla tekstiviiteid; saladuste väärtusi ei väljastatud.

| Küsimus | Olek | Järeldus |
| --- | --- | --- |
| `drive.file` näeb valitud kausta olemasolevat, kuid rakendusega avamata faili | **OOTAB PÄRIS API KATSET** | Ei ole tõestatud. |
| Kasutaja A näeb kasutaja B hiljem loodud faili ja alamkausta ainult juurkausta varasema valimise tõttu | **OOTAB PÄRIS API KATSET** | Ei ole tõestatud ega kuulu `drive.file` dokumenteeritud garantiisse. |
| Mõlema kasutaja lugemine/kirjutamine ning ligipääsu eemaldamise järel tõrge | **OOTAB PÄRIS API KATSET** | Ei ole tõestatud. |
| Drive v3 binaarse `files.update` atomaarne CAS | **OOTAB PÄRIS API KATSET** | `version` ei ole eeltingimuse parameeter ja `If-Match` käitumine pole kasutatava upload-endpoint'i lepingus kinnitatud. MVP ei tugine sellele. |
| Muutumatute revisjonifailide paralleelne kohalik mudel | **TÕESTATUD KOHALIKULT** | Mõlemad harud säilisid, konflikt leiti ja sama operatsiooni kordus ei tekitanud koopiat. |
| Tugev parooliräsi Workers Free 10 ms CPU piires | **EI SOBI** | Kohalik mõõtmine ületas piiri 7,8–35,7 korda; parameetreid ei vähendata. Päris Workeri mõõtmine on enne portaali valmiks märkimist endiselt nõutav. |

Etappi 0 ei tohi tervikuna „päris API-ga tõestatud” olekusse märkida enne jaotise 2.3 ja 3.2 katseid. Puuduvad välised eeldused ei blokeeri valitud kaotust vältivat faililepingut.

## 2. OAuth scope

### 2.1 Ametlik leping

Google kirjeldab `https://www.googleapis.com/auth/drive.file` scope'i kui ligipääsu failidele, mille rakendus loob või mille kasutaja avab/jagab rakendusega Google Pickeri või rakenduse failivalija kaudu. Scope on non-sensitive ja soovitatud per-file kasutuseks. See ei anna dokumenteeritud kaustapärimise garantiid kõigile olemasolevatele ega hiljem mõne teise kasutaja loodud järglastele. Faili `isAppAuthorized` väljal saab kontrollida, kas rakendus on konkreetse faili jaoks lubatud.

Allikad: [Drive scope'ide ametlik kirjeldus](https://developers.google.com/workspace/drive/api/guides/api-specific-auth), [Drive'i vigade käsitlemine ja `isAppAuthorized`](https://developers.google.com/workspace/drive/api/guides/handle-errors), [failide otsing](https://developers.google.com/workspace/drive/api/guides/search-files).

### 2.2 Otsus OAUTH-0

MVP scope on `drive.file` ainult järgmise ausa kasutuslepinguga:

- rakendus näeb ja haldab enda loodud muutumatuid revisjonifaile;
- olemasolev või teise rakenduse/kasutaja loodud `.pplan` tuleb Pickeris failina selgesõnaliselt lubada;
- juurkausta valimist ei esitata kõigi praeguste või tulevaste järglaste autoriseerimisena;
- enne importi kontrollitakse konkreetse faili `isAppAuthorized`, `capabilities.canDownload` ja `capabilities.canEdit` väärtust ning käsitletakse tegelikku `403/404` vastust;
- fail, mida teine kasutaja loob väljaspool Plaaniseppa, ei ilmu automaatselt enne selgesõnalist lubamist.

Seega ei ole `drive.file` sobiv dokumendis `PILV_JA_VEEB.md` kirjeldatud **täielikuks automaatseks kaustavaateks**. Kui just see tootenõue jääb muutmata, on tehniliselt vajalik laiem `https://www.googleapis.com/auth/drive` scope. See on restricted scope; enne selle valimist tuleb eraldi vastu võtta Google'i verifitseerimise, võimaliku turbeauditi ja kogu Drive'i ulatuses antud volituse mõju. Laiemat scope'i ei valitud vaikimisi ega ühendatud ühegi päriskaustaga.

### 2.3 Kahe konto päris API vastuvõtukatse

Katse tehakse eraldi arenduse OAuth projektis, mille staatus on External/Testing ja kus testkasutajateks on ainult kontod A ja B. Scope'i komplekt peab tokeniinfo järgi olema täpselt `openid`, `email`, `profile` ja `drive.file`; varasemad laiemad nõusolekud eemaldatakse enne katset. Kasutatakse uut selgelt märgistatud isiklikku kausta `Plaanisepp-stage0-<kuupäev>`. Katset ei tehta Tudengipäevade kaustas ega selle koopias.

Fikseeri enne autoriseerimist järgmised ID-d ja SHA-256 väärtused lokaalsesse salastamata katselogisse:

| Tähis | Looja ja loomise viis |
| --- | --- |
| `R` | Konto A loob isikliku testjuurkausta ja jagab konto B-ga `writer` õiguse. |
| `E` | Konto A loob `R` alla olemasoleva `.pplan` faili Drive'i veebiliideses enne rakenduse autoriseerimist. |
| `A1` | Konto A loob pärast autoriseerimist faili Plaaniseppa matkiva Drive API kliendiga. |
| `B1` | Konto B loob pärast mõlema konto juurkausta valimist faili Drive'i veebiliideses, mitte Plaaniseppa kliendiga. |
| `BF/B2` | Konto B loob Drive'i veebiliideses alamkausta ja selle sisse `.pplan` faili. |

Iga konto kohta salvesta päringu aeg, HTTP staatus, `fileId`, `isAppAuthorized`, `capabilities.canDownload`, `capabilities.canEdit`, `version`, `sha256Checksum` ja vastuse sisu SHA-256; tokenit, e-posti ega faili sisu ei logita.

1. Mõlemad kontod autoriseerivad sama desktop OAuth kliendi `drive.file` scope'iga ja valivad Pickeris ainult `R`.
2. Mõlemad teevad lehekülgedega `files.list` päringud `R`, `BF` ja nende otseste laste kohta (`trashed=false`, `spaces=drive`, `supportsAllDrives=true`, kuigi see katse on My Drive'is).
3. Mõlemad proovivad `files.get` ning `alt=media` lugemist failidele `E`, `A1`, `B1` ja `B2`.
4. Kirjutamist proovitakse ainult eraldi katsekoopial: laadi binaarsisu üles, loe see tagasi ning võrdle SHA-256. Olemasolevat `E` faili ei muudeta.
5. Luba Pickeris `E`, `B1` ja `B2` ükshaaval ning korda samme 2–4. See eristab juurkausta valiku mõju faili selgesõnalisest lubamisest.
6. Konto A eemaldab konto B ligipääsu katsekoopiale. Konto B uus `get`, `list`, download ja update peavad ebaõnnestuma; kohalik koopia peab jääma puutumata.

`drive.file` täidab siin valitud **per-file** lepingu, kui pärast iga faili Pickeris lubamist on mõlemal õigustatud kontol list/get/download/update korratavalt edukad ning ligipääsu eemaldamine peatab uued toimingud. Katse ei muuda scope'i kaustapõhiseks: Pickeris lubamata `E`, `B1` ja `B2` puudumine on oodatav kasutuspiirang, mitte rakenduse viga.

## 3. Drive v3 kirjutamisvõidujooks

### 3.1 Miks `files.update` CAS-i ei valitud

Drive v3 `files.update` dokumenteerib binaarse `PATCH /upload/drive/v3/files/{fileId}` päringu ja `File.version` on ainult väljundina monotoonselt kasvav number. Meetodi leping ei anna `version`-põhist eeltingimuse parameetrit. Drive v3 `File` ressursis ei ole v2 `etag` välja. Üldise HTTP `If-Match` päise olemasolu või käitumist ei loeta tõendatuks pelgalt seetõttu, et mõni teine Google API seda toetab.

Allikad: [Drive v3 `files.update`](https://developers.google.com/workspace/drive/api/reference/rest/v3/files/update), [Drive v3 `File` väljad](https://developers.google.com/workspace/drive/api/reference/rest/v3/files), [binaarüleslaadimine](https://developers.google.com/workspace/drive/api/guides/manage-uploads).

### 3.2 Päris CAS-katse, mis võib otsuse hiljem ümber lükata

Loo ainult isiklikku testkausta üks mõlemale kontole kirjutatav binaarfail. Mõlemad kliendid loevad sama `version` väärtuse ja kogu vastuse HTTP päised, ootavad tõkkel ning saadavad erineva sisuga upload-`PATCH` päringu sama võimaliku `If-Match` väärtusega.

Katse läbib ainult siis, kui 20 järjestikuses voorus:

- täpselt üks sama eeltingimusega päring õnnestub;
- teine saab dokumenteeritava eeltingimuse konflikti (`412` või muu püsivalt eristatav konfliktivastus), mitte `2xx`;
- lõppsisu räsi võrdub võitja räsiga;
- timeout'i järel saab sama operatsiooni seisu üheselt tuvastada;
- tulemus kordub nii simple/multipart kui rakenduses kasutatava resumable upload'i lõpliku commit'i korral.

Kui ETag puudub, päist eiratakse, mõlemad upload'id õnnestuvad või tulemus sõltub upload'i liigist, jääb CAS **tõestamata**. Kuni katse pole läbitud, on allolev leping kohustuslik.

## 4. Muutumatute revisjonifailide leping REV-1

### 4.1 Üks revisjon on üks Drive'i fail

Iga „Saada pilve” loob uue faili `files.create` kaudu; olemasoleva revisjonifaili sisu ega identiteedimetaandmeid ei muudeta. Drive'i failinimi on ainult kasutajale kuvatav silt kujul `<puhastatud-plaaninimi> — <revisionId>.pplan`. Identiteet ei sõltu nimest ega `modifiedTime` väärtusest.

Faili MIME on `application/vnd.plaanisepp.pplan`, sisu on muutmata vormingu 28 `.pplan` ZIP-pakett. `appProperties` sisaldab loomisel vähemalt:

| Võti | Väärtus |
| --- | --- |
| `pplan.kind` | `revision` |
| `pplan.contract` | `1` |
| `pplan.planId` | lokaalselt genereeritud juhuslik UUID, sama kogu loogilise plaani harudel |
| `pplan.revisionId` | selle revisjoni juhuslik UUID |
| `pplan.baseFileId` | täpselt selle Drive'i revisjonifaili ID, millest muutmine algas; esimesel revisjonil puudub |
| `pplan.operationId` | ühe saatmiskatse juhuslik UUID, mis püsib katkestuse ja retry üle |
| `pplan.sha256` | üleslaaditud `.pplan` baitide 64 märgiga väiketäheline SHA-256 hex |
| `pplan.format` | `.pplan` sisemise vormingu number, praegu `28` |

Need kaheksa private `appProperties` välja jäävad alla Drive'i piiride: kuni 30 private omadust ühe rakenduse kohta ja kuni 124 UTF-8 baiti ühe võtme ning väärtuse kohta. Neid ei kirjutata hiljem ümber. Allikas: [Drive'i custom property leping ja piirid](https://developers.google.com/workspace/drive/api/guides/properties).

### 4.2 Atomaarne loomine ja idempotentsus

1. Rakendus genereerib `planId`, `revisionId` ja `operationId`, arvutab SHA-256 ning kirjutab need koos saatmisolekuga püsivasse kohalikku registrisse.
2. Rakendus küsib `files.generateIds` kaudu ette Drive'i `fileId` ning salvestab ka selle enne upload'i.
3. Metadata ja sisu commit'itakse ühe `files.create` operatsioonina (suure faili korral resumable upload). Fail läheb täpselt valitud festivalikausta.
4. Edu järel loetakse fail ID järgi tagasi ja nõutakse `id`, `parents`, `size`, `sha256Checksum`, `appProperties`, `capabilities`, `trashed` ning `version`. Edu kinnitatakse ainult siis, kui parent, räsi ja kõik identiteediväljad klapivad.
5. Katkestuse järel tehakse esmalt `files.get` eelsalvestatud ID-ga. Kui ID puudub, jätkatakse sama create-operatsiooni; kui fail on olemas ja identiteet/räsi klapib, on operatsioon valmis. Sama eelloodud ID-ga edukalt loodud faili kordus annab Drive'i dokumentatsiooni järgi `409 Conflict` ega loo duplikaati.
6. Olemasolev sama ID teise `operationId` või räsiga on andmetervikluse viga, mitte õnnestunud retry.

Allikas: [Drive'i eelloodud ID ja retry `409` leping](https://developers.google.com/workspace/drive/api/guides/create-file).

### 4.3 Konflikti tuvastamine

Rakendus loendab festivalikausta kõik nähtavad `pplan.kind=revision` failid ja rühmitab need `planId` järgi. Revisjon on haru pea, kui ükski sama plaani revisjon ei viita selle Drive'i ID-le väljal `pplan.baseFileId`.

- üks pea: plaanil on üks pilveharu;
- kaks või enam pead: `CONFLICT`; kellaaeg, `version`, nimi ega loendi järjekord ei vali võitjat;
- puuduva/ligipääsmatu alusfailiga revisjon: mittetäielik graaf või `ACCESS_DENIED`, mitte vaikimisi uusim;
- Drive'is väliselt muudetud revisjon, mille `sha256Checksum` ei võrdu `pplan.sha256` väärtusega: rikutud muutumatuse leping ja konflikt, mitte uus korrektne revisjon.

Ühist muudetavat `latest` faili või manifesti ei ole. Konflikti korral saab kasutaja avada harud eraldi või saata ühe haru uue loogilise plaanina uue `planId` all. Esimene MVP ei liida harusid ega kustuta konflikti tekitanud revisjone.

### 4.4 Kohalik reproduktsioon

Käsk:

```bash
node scripts/stage0/immutable-revision-race.mjs
```

8.09.2026 tulemus Node.js 22.23.1 peal:

```json
{
  "concurrentResults": ["CREATED", "CREATED"],
  "retryResult": "ALREADY_COMMITTED",
  "headFileIds": ["drive-left-id", "drive-right-id"],
  "conflictDetected": true,
  "lostPayloads": 0
}
```

Katse kasutab kohaliku failisüsteemi exclusive-create operatsiooni Drive'i `generateIds + files.create` mudeli asendajana. See tõestab harugraafi ja idempotentsuse invarianti, mitte Google'i serveri käitumist.

## 5. Festivali parooliräsi ja Workers Free

### 5.1 Leping HASH-1

OWASP-i esimene valik on Argon2id vähemalt 19 MiB, 2 iteratsiooni ja paralleelsusega 1; kui Argon2id pole saadaval, scrypt `N=2^17, r=8, p=1`. PBKDF2-HMAC-SHA256 soovituslik töötegur on 600 000. Cloudflare Workers toetab Web Crypto PBKDF2-t ja `node:crypto` scrypti, kuid ei toeta native `argon2`/`argon2Sync` API-t. Workers Free CPU piir on 10 ms päringu kohta ja mälu 128 MB.

Allikad: [OWASP Password Storage Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html), [Workers Web Crypto](https://developers.cloudflare.com/workers/runtime-apis/web-crypto/), [Workers `node:crypto`](https://developers.cloudflare.com/workers/runtime-apis/nodejs/crypto/), [Workers piirid](https://developers.cloudflare.com/workers/platform/limits/).

Otsus: parooliga portaali ei kavandata Workers Free 10 ms CPU piirile. Räsi töötegurit ei vähendata. Etapi 3 eeldus on Workers Paid või eraldi samaväärselt turvaline autentimisteenus. Esimene teostatav Worker-leping on Web Crypto PBKDF2-HMAC-SHA256, 600 000 iteratsiooni, 16-baidine juhuslik sool ja 32-baidine tulemus; võrdlus on constant-time, sisendile rakendatakse dokumenteeritud maksimaalne baitide arv ning serveripoolne pepper hoitakse Workeri secret'ina. D1 kirje hoiab algoritmi, iteratsioonide arvu, soola, räsi ja `passwordVersion` väärtust. Paroolivahetus suurendab versiooni ning muudab vanad sessioonid kehtetuks.

Argon2id jääb eelistatud hilisemaks variandiks ainult siis, kui konkreetne auditeeritud WASM-teostus ja päris Workeri mõõtmine valitakse. OWASP-i scrypti miinimum vajab ligikaudu 128 MiB töömälu, mis jätab 128 MB Workeri limiidis runtime'ile ebapiisava varu.

### 5.2 Kohalik mõõtmine

Käsk:

```bash
node scripts/stage0/password-hash-benchmark.mjs 5
```

Keskkond: Linux x64, AMD Ryzen 5 5600H, Node.js 22.23.1, OpenSSL 3.5.8. Viie proovi tulemus:

| Algoritm | CPU mediaan | CPU min–max | Seinaaeg mediaan | Free 10 ms |
| --- | ---: | ---: | ---: | --- |
| WebCrypto PBKDF2-HMAC-SHA256 / 600 000 | 77,63 ms | 76,98–82,11 ms | 77,65 ms | ei mahu |
| scrypt / `N=131072,r=8,p=1` | 356,84 ms | 355,42–359,65 ms | 357,80 ms | ei mahu |

Kohalik protsessor ei võrdu Cloudflare'i serveriga, seega numbrid ei ole Workeri benchmark. Need on piisavad, et Free taset mitte turvaliseks eelarveks kinnitada: nõutav varu puudub juba enne routingut, D1 päringuid, rate limit'it ja sessiooniloomet. Enne etapi 3 vastuvõttu korratakse sama kontrolli `wrangler dev` CPU profile'is ja kasutataval tasulisel remote Workeril; mõõdetakse p50/p95 vähemalt 100 vale ning õige parooliga katsel.

## 6. Piiratud järgmine ülesanne Terrale

Kuni jaotiste 2.3 ja 3.2 päriskatsed ootavad kontoseadeid, ei tohi Terra ehitada automaatset täielikku Drive'i kaustavaadet ega `files.update`-põhist sünkroonimist. Järgmine ülesanne on ainult etapi 1 lokaalne, providerist sõltumatu vundament:

> Loe `AGENTS.md`, `docs/PILV_JA_VEEB.md` ja `docs/PILV_TEHNILISED_OTUSED.md`. Teosta ainult etapi 1 lokaalne osa `planner-gui` moodulis ja minimaalsed teenuselepingud `planner-core` moodulis: püsiv lokaalse töökoopia register, konto-vaba kohaliku plaani säilimine ning adapteri test-double'ist imporditud olemasoleva `.pplan` püsiv töökoopia. Register peab hoidma REV-1 jaoks `connectionId`, konto `sub`, `rootFolderId`, `festivalFolderId`, `fileId`, `planId`, `revisionId`, `baseFileId`, lähteräsi ja viimase kinnitatud vahetuse aja, kuid mitte tokeneid. Taaskasuta `PlanFileService`; ära lisa Google SDK-d, OAuth UI-d, päris Drive'i listimist/saatmist, konflikti upload'i ega avaldamist. Lisa restardi, offline avamise ja puuduva aluskaardi testid. Käivita `./gradlew :planner-gui:test`; `planner-core` muutmisel ka `./gradlew :planner-core:test`, ning `git diff --check`. Ära muuda `docs/PILV_JA_VEEB.md` ega ühenda Tudengipäevade kausta. Lõpeta, kui test-double'i import säilib pärast uut repository-instantsi ja kohalik uus plaan töötab ilma pilvekonto objektita.

See ülesanne ei märgi etappi 1 tervikuna valmiks; päris OAuth/Picker/Drive adapter jääb OAUTH-0 live-katse taha.


## 7. Etapi 1 kohaliku vundamendi ülevaatus — 8. september 2026

Terra eraldi tööpuust toodi põhprojekti `CloudPlanAdapter`, `CloudPlanRevision`, `LocalPlanWorkingCopyRepository` ja selle testid. Need on teenusekiht: olemasolev rakenduse kasutajaliides ei kasuta neid veel. Google OAuth, Picker, festivalide pärisloend, pilve saatmine ja veebis avaldamine on endiselt tegemata.

Ülevaatusel parandati registri kirjutamisvea käsitlus: ebaõnnestunud lisamine ei jää mällu registreerituks; kettale kirjutatud plaan säilib taastamiseks ning veateade sisaldab selle asukohta. Aluskaardi oleku registrisse kirjutamise vea korral taastatakse registri eelmine mäluolek. Negatiivset kirjete arvu ei käsitleta tühja registrina.

Viis töökoopia testi katavad impordi ja seose säilimist, offline-muutmise salvestust ning uut avamist, kontota kohalikku plaani, vana välise kaardi taastamist, registri kirjutamisviga ning vale räsiga impordi koristust. `./gradlew :planner-gui:test` läbis Java 25-ga. Ühendatud põhiprojekti kontroll hõlmab lisaks `./gradlew test`, REV-1 kohalikku katset ja `git diff --check`.

Järgmine töö on isikliku Google'i testkeskkonna seadistamine ja etapi 0 päriskatsed, seejärel etapi 1 OAuth/Drive adapter ning kasutajaliides. Registri kasutamine tuleb siduda ühe koordineeritud kirjutajaga; mitme sama registrit muutva rakenduseprotsessi tugi ei ole selles vundamendis lahendatud. Tööpuu vanu dokumentatsioonikoopiaid ei tooda hiljem põhiprojekti uuesti üle.
