# Plaanisepa ühise festivalikataloogi esimene etapp

Kataloog talletab festivale, liikmete õigusi ja Drive’i plaaniversioonide viiteid. Drive’i failide andmed ja avaldatud veebivaated jäävad eraldi. Töölauarakenduse ühendus ja Cloudflare’i päriskeskkonna katse on järgmine etapp.

## Kohalik kontroll

Node.js 22 või uuem. Käivita sellest kataloogist `npm ci` ja `npm test`. Testid kasutavad migratsiooni päris lokaalses SQLite’is ja imiteerivad D1 liidest. Google’i ID-tokenite kontrolli test signeerib tokenid kohalike võtmetega.

## Testkeskkonna seadistus

Cloudflare Workeri konfiguratsiooni mall on `wrangler.example.toml`. Kohalikus `wrangler.toml` failis määra eraldi testandmebaas ja selle Google OAuthi kliendi ID, kellele töölaua rakendus küsib ID-tokenit. Rakenda kataloogi andmebaasile kõik `migrations/` kaustas olevad migratsioonid järjekorras. Lisa testfestivali rida koos tegeliku testkausta ID-ga. Lisa selle festivali mõlema testkonto Google’i `sub` väärtus tabelisse `festival_members` rolliga `editor`. Google Drive’i `permissionId` on eraldi tunnus ja seda ei kasutata siin Google’i `sub` asemel.

Kõik allolevad päringud vajavad `Authorization: Bearer <Google ID token>`. Google’i ID-token peab olema allkirjastatud, kehtiv ja väljastatud konfiguratsioonis märgitud OAuthi kliendile. Festivali liikmesust kontrollitakse andmebaasist iga päringu jaoks. Tiimi ligipääs kataloogile ei anna failiõigusi Drive’is.

| Meetod ja tee | Otstarve | JSON sisend |
| --- | --- | --- |
| `GET /v1/festivals` | Tagastab liikmele nähtavad festivalid, plaanid ja praegused harud. | — |
| `PUT /v1/festivals/{festivalId}/plans/{planId}` | Registreerib toimetaja valitud plaani ja selle algversiooni. | `name`, `driveFolderId`, `driveFileId`, `sha256` |
| `GET /v1/festivals/{festivalId}/plans/{planId}/revisions` | Näitab liikmele viit viimati kataloogi lisatud versiooni ja nende haruolekut. | — |
| `PUT /v1/festivals/{festivalId}/plans/{planId}/revisions` | Registreerib uue versiooni varem registreeritud alusfaili järgi. | `driveFolderId`, `driveFileId`, `baseFileId`, `sha256` |

Töölaua klient kontrollib Drive’ist, et fail ja kontrollsumma kuuluvad valitud kausta, enne kui saadab viite kataloogi. Kataloog ise kontrollib esitatud kausta ID vastavust festivali konfiguratsioonile ja kirjutaja liikmesust. Failide sisu ega Drive’i ligipääsutokeneid teenus ei küsi.

Korduv sama kirjutus on ohutu. Kui kaks korraldajat saadavad uuenduse samast alusfailist, sisaldab loend mõlemat haru olekuga `conflict`. Klient peab laskma harude vahel valida. Edukale Drive’i saatmisele järgnenud kataloogiühenduse vea korral tuleb sama viite registreerimist korrata, kasutades juba kinnitatud Drive’i faili ID-d.

Päriskatses registreeri esimese kontoga `Pilvekatse`, ava kataloog teise kontoga ning kontrolli, et nähtav on ainult jagatud testfestival. Seejärel tuleb Plaanisepas lisada teadaoleva Drive’i ID otseavamine ja vajadusel ühele failile piiratud Google Picker. Testi Tudengipäevade kaustast eraldi.

## Plaanisepa ühendamine kohaliku kataloogiga

Kopeeri konfiguratsioonimall faili `wrangler.toml`. Kohalikus testis sobib andmebaasi ID-ks juhuslik UUID ja Google’i kliendi ID-ks testprojekti Desktop app kliendi ID. Käivita `web-portal` kataloogis järgmised käsud.

```bash
npx wrangler@4 d1 migrations apply plaanisepp-catalog-test --local
npx wrangler@4 dev --local --ip 127.0.0.1 --port 8787
```

Käivita Plaanisepp Java 25-ga (`./gradlew :planner-gui:run`). Kui avad esimest korda **Fail → Tiimi pilveplaanid…**, kinnita kohalik aadress `http://127.0.0.1:8787`. Plaanisepp jätab selle meelde. Aadressi saab vahetada menüüst **Google → Ühenduse seaded → Tiimi kataloogi aadress…**.

1. Ava **Fail → Tiimi pilveplaanid…** ja logi Google’i testkontoga sisse. Kui sellel kontol pole veel liikmesust, kuvab Plaanisepp kopeeritava Google’i kontotunnuse. Lisa see haldurina testfestivali liikmeks. Korda teise kontoga. Konto vahetamiseks vali **Google → Vaheta Google’i kontot…**. Festivali nime kõrval on näha, kas valitud konto on vaataja või toimetaja.
2. Ava esimese kontoga testfestivali kaustaga seotud `Pilvekatse` töökoopia. Vali **Tiimi pilveplaanid → Testfestival 2026 → Lisa avatud plaan**. Kataloogi läheb viimase kinnitatud Drive’i versiooni viide.
3. Ava teise kontoga **Tiimi pilveplaanid → Testfestival 2026 → Pilvekatse → Ava plaan**. Kui failile pole varem luba antud, kuvab Google’i failivalija kataloogis oleva konkreetse faili. Töölauarakendus kontrollib faili kausta ja kontrollsummat.

Kui plaan on kataloogis juba registreeritud, lisab „Saada pilve” pärast kinnitatud Drive’i salvestust uue versiooniviite. Kui kataloog ei vasta, jääb viide töökoopia registrisse ootele. Sama käsk proovib hiljem ootel viiteid samas järjekorras uuesti. Kui pärast Drive’i salvestust pole tehtud uusi muudatusi, proovib kordus üksnes kataloogi uuendada ja uut Drive’i faili ei teki.

**Töökoopia saatmine teise kontoga.** Vali Google’i menüüst „Vaheta Google’i kontot…“ ja seejärel „Saada pilve…“. Uuel kontol peab olema festivali toimetajaõigus tiimi kataloogis ja õigus lisada faile plaani algsesse Drive’i kausta. Vajadusel kinnita brauseris sama kaust. Alusversioon peab olema aktiivne. Kui eelmine saatmine jäi pooleli, lõpeta see esmalt saatmist alustanud kontoga.

Uue kohaliku plaani puhul käivita esmalt **Fail → Saada pilve…**. Plaanisepp salvestab kohaliku töökoopia ja laseb esimesel saatmisel valida Drive’is festivali kausta. Eduka saatmise järel saad valida **Tiimi pilveplaanid → festival → Lisa avatud plaan**. Juba kataloogis olevate plaanide sirvimiseks ja avamiseks võib aktiivne plaan olla ka kohalik.

Kui Drive’i versioon on juba kinnitatud, kuid kataloog jäi ootele vaatajaõiguse tõttu, vali **Google → Vaheta Google’i kontot…** ning logi sisse festivali toimetajana. Ava sama töökoopia ja vali **Google → Uuenda tiimi plaani viidet**. See valik on nähtav siis, kui avatud töökoopial on ootel viiteid. See saadab ainult kinnitatud versiooni viite. Drive’i faili ei laeta uuesti üles. Kataloogi rollid ja Google Drive’i failiload on eraldi.

**Versiooniajalugu.** Vali **Tiimi pilveplaanid → plaan → Versiooniajalugu**. Vaade eristab praegust seisu, konfliktiga harusid ja vanu versioone. Kuvatud aeg on kataloogi lisamise aeg. Lisaja nime kasutame siis, kui Google lisab selle allkirjastatud profiiliteabesse. Varasemate kirjete puuduvaid aegu ja nimesid ei oletata. Valitud revisjon avaneb uue kohaliku töökoopiana. Taastamine uue Drive’i revisjonina on järgmine etapp.

Versiooniajaloo **Tagasi** viib valitud plaani juurde tiimi loendis. Loend ja ajalugu kuvavad kinnitatud Drive’i faili muutmisaja ja muutja nime, kui Drive need tagastab. Ühe konfliktiharu uuendamine jätab teised harud alles, seega püsib konflikti olek kuni teadliku lahendamiseni.

**Konfliktiteade ja võrdlus.** Kui saadad samast alusversioonist tehtud teise muudatuse, annab kataloog salvestuse vastuses märku konfliktist (`conflict: true`). Ka esimese saatja avatud pilvetöökoopia kontrollib aktiivseid versioone pärast Drive’i toimingut ja seejärel 15-sekundilise pausiga. Päring `GET /v1/festivals?planId=<plaani ID>` kasutab kehtivat kataloogiseanssi ja sama liikmesuse kontrolli nagu tiimi loend. Kui seanss aegub, ava „Tiimi pilveplaanid…” uuesti. Taustakontroll ise sisselogimist ei käivita.

Vali teatel või tiimi loendis **Võrdle versioone…**. Brauseris avanevad kõrvuti kaks kinnitatud pilveversiooni. Töökoopias tehtud saatmata muudatused jäävad võrdlusest välja. Pealkirjade all on nimetatud kuni kuus objekti, mille tunnus puudub teises versioonis. Sama objekti liigutamist või ümbernimetamist saad kontrollida kaartidel. Võrdlus kasutab ajutisi kohalikke faile, mille Plaanisepp sulgemisel eemaldab. Kumbagi haru võrdlemisel ei muudeta.

**Konflikti lahendamine.** Tiimi loendis vali soovitud konfliktiharu ja vajuta **Jäta haru aktiivseks**. Kataloog võrdleb ekraanil nähtud harusid hetkeseisuga ja kinnitab valiku ainult siis, kui harude hulk pole vahepeal muutunud. Ülejäänud harud jäävad ajalukku ja Drive’i failid säilivad. Kui hiljem saadetakse mõne kõrvalejäetud haru põhjal uus versioon, võib kataloog kuvada uue konflikti.

`POST /v1/festivals/{festivalId}/plans/{planId}/resolve` ootab välju `chosenFileId` ja `expectedHeads`. Ainult festivali toimetaja saab valiku kinnitada. Enne teenuse uuendamist tuleb rakendada uus migratsioon.

## Teenusekontoga lugemine kohalikus testis

Jaga ainult isikliku testfestivali kaust teenusekontole vaatajana. Määra Gitist välja jäetud failis `.dev.vars` õigustega `0600` kaks väärtust, `DRIVE_READER_FOLDER_ID` (täpne kausta ID) ja `DRIVE_READER_ACCOUNT` (teenusekonto e-post). Eemalda vana käsitsi lisatud `DRIVE_READER_TOKEN`. Kui kausta ID puudub, kasutatakse tavakäivitusega senist failipõhist avamist.

Käivita oma arvuti terminalis kaustas `web-portal`. Google Cloud CLI võib olla otsinguteel või kataloogis `~/.local/share/plaanisepp-drive-test/google-cloud-sdk`.

1. Käivita üks kord `npm run drive:login`. Vali Google’i konto, millele on antud selle teenusekonto juures roll **Service Account Token Creator**. Kohalik gcloud hoiab seanssi eraldi profiilis `~/.local/share/plaanisepp-drive-test/config`.
2. Peata varasem Wrangler ja käivita `npm run dev:drive`. Järgmisel käivitamisel piisab samast käsust, kuni Google nõuab uut sisselogimist. Plaanisepa kontot saab katse ajal eraldi vahetada.

Käivitusskript küsib [Google IAM-ilt](https://docs.cloud.google.com/iam/docs/reference/credentials/rest/v1/projects.serviceAccounts/generateAccessToken) teenusekontole tunnise `drive.readonly` loa. See kirjutab ajutisse privaatsesse faili ainult kausta ID ja lugemisloa. Viis minutit enne aegumist vahetab skript loa ja muudab `wrangler.toml` muutmisaega, et kohalik Wrangler loeks seaded uuesti. Tõrke korral proovib skript minuti pärast uuesti. Sulgemisel kustutab skript ajutise faili.

Töölaua ID-tokeniga `GET /v1/plans/{planId}/revisions/{fileId}/content` kontrollib festivali liikmesust, kataloogi versiooniviidet ja festivali kausta seost. Enne allalaadimist kontrollib teenus Drive’i faili otsest ülemkausta, prügikasti olekut, failinime, allalaadimisõigust, suurust ja SHA-256 väärtust. Töökoopia import kontrollib faili sisu räsi ka arvutis. Kui saatja ei saa teise korraldaja alusfaili metaandmeid Drive’ist lugeda (403/404), kontrollib sama tee `HEAD`-päring alusversiooni. Drive’i kausta kirjutamine käib kasutaja oma konto kaudu.

1. Ava kontoga B **Fail → Tiimi pilveplaanid… → Testfestival 2026 → Pilvekatse4 → Ava plaan**. Kontrolli olekuribalt teenusekonto kasutamist ning viimati lisatud telki.
2. Lisa B-ga telk, saada pilve ja oota mõlema kinnitust. Ava uus versioon A-ga ning korda saatmist vastassuunas. Kontrolli, et mõlemad telgid säilivad. Märgi konto valik, kausta lubamine ja üksikfaili valimine eraldi.
3. Ava plaan uuesti pärast teist teadet „Drive’i lugemisluba uuendatud.” ja pärast kataloogi taaskäivitust. Kontrolli, et mõlemal korral avaneks uusim versioon ilma failivalijata.

## Teenusekontoga lugemine Cloudflare’i testportaalis

Kasuta sama testkausta ja vaatajaõigusega teenusekontot. Luba Google Cloudis Drive, IAM, STS ja IAM Service Account Credentials API. Lisa Google Workload Identity Pooli OIDC pakkuja väljastajaga `https://oidc.cloudflare.com/accounts/ACCOUNT_ID`, vaikimisi auditooriumiga ja seosega `google.subject=assertion.sub`. Asenda `WORKER_ID` paigaldatud Workeri ID-ga ning piira pakkuja tingimusega `assertion.sub == 'worker:WORKER_ID' && assertion.execution == 'deployed'`. Anna ainult selle kogumi subjektile `worker:WORKER_ID` teenusekonto juures roll **Workload Identity User**.

Täida `wrangler.example.toml` näite järgi testportaali seadistuses lugeja muutujad ja `oidc_tokens` seos. Workeri OIDC auditoorium algab `https://iam.googleapis.com/` ja Google STS-i pakkuja tunnus `//iam.googleapis.com/`. Worker vahetab pärast liikmesuse ja versiooni kontrolli oma OIDC tõendi Google STS-is ning küsib IAM-ilt kümneks minutiks teenusekonto `drive.readonly` loa. Pilves pole vaja teenusekonto võtmefaili ega kohalikku uuendusskripti.

Katseks saada ühe kontoga uus versioon pilve. Ava see teise kontoga portaali kaudu ja kontrolli muudatust ning olekuriba teadet „Plaan avatud tiimi teenusekonto kaudu“. Korda vastassuunas uue versiooniga. Kummalgi avamisel ei peaks Drive’i faili valima.

## Tiimikataloog brauseris

Veebivaade on Workeri avalehel. See kuvab sisseloginud korraldaja festivalid, plaanid, aktiivsete versioonide muutmisajad ja muutjad. Veebis kasutatakse Google’i identiteeti. Brauseris sisselogimine ei küsi Drive’i faililube.

1. Loo isiklikus Google Cloudi testprojektis eraldi **Web application** tüüpi OAuthi klient. Lisa **Authorized JavaScript origins** väljale `http://localhost` ja `http://localhost:8787`. Sisselogimine kasutab hüpikakna tagasikutset, seega redirect URL-i pole vaja. [Google’i seadistusjuhend](https://developers.google.com/identity/gsi/web/guides/get-google-api-clientid).
2. Lisa `wrangler.toml` faili `[vars]` jaotisse `GOOGLE_WEB_CLIENT_ID` koos uue kliendi ID-ga. Säilita töölauarakenduse `GOOGLE_CLIENT_ID`. Lisa `[assets]` jaotis näidiskonfiguratsioonist. Veebikliendi saladust ei kasutata.
3. Käivita või taaskäivita kohalik Worker ja ava `http://localhost:8787/`. Logi mõlema testkontoga sisse ja kontrolli **Testfestival 2026** loendit. Kataloogi liikmesus kasutab samu Google’i kontotunnuseid ja sama kohalikku D1 andmebaasi.

`GET /v1/team/festivals` võtab vastu veebikliendile väljastatud ID-tokeni ja tagastab loendi ilma Drive’i faili ID-de ning kontrollsummadeta. Töölaua API kasutab töölauakliendi ID-tokenit ja jätkab olemasolevate teede kaudu.

### „Ava Plaanisepas” kohalik katse Linuxis

Link kannab festivali ja plaani ID-d kujul `plaanisepp://open/<festival>/<plaan>`. Töölauarakendus kasutab oma seadistatud kataloogi, kontrollib valitud Google’i konto liikmesust ning otsib plaani aktiivse versiooni. Kui versioone on mitu, avab see haruvaliku. Link käivitab eraldi akna ja Google’i sisselogimine võib uuesti avaneda.

Ehita hoidla juurkaustas Java 25-ga `./gradlew :planner-gui:packageLinuxAppImage`. Kohalikuks brauserikatseks loo töölauakirje faili `~/.local/share/applications/ee.matteus.PlaaniseppTest.desktop`. Asenda `/absoluutne/tee/hoidlani` tegeliku teega.

```ini
[Desktop Entry]
Type=Application
Name=Plaanisepp (kohalik test)
Exec="/absoluutne/tee/hoidlani/planner-gui/build/jpackage/plaanisepp/bin/plaanisepp" %u
MimeType=x-scheme-handler/plaanisepp;
NoDisplay=true
```

Seo link selle kirjega käsuga `xdg-mime default ee.matteus.PlaaniseppTest.desktop x-scheme-handler/plaanisepp`. Ava veebikataloog ja vajuta plaani juures **Ava Plaanisepas**. Kontrolli, et rakendus avab õige plaani ja konfliktiga plaani puhul küsib, millist haru avada. Paigaldajate automaatne lingiseos lisandub eraldi.

## Avaliku loataotluse vaate kohalik katse

Lisa isiklikku `wrangler.toml` faili näidiskonfiguratsiooni `[[r2_buckets]]` seos ja jaotisse `[assets]` rida `binding = "ASSETS"`. Käivita `npm run prepare:viewer` ning seejärel kohalik Worker pordil 8787. Käsk kopeerib Workeri veebiressurssidesse sama vaaturi, mida kasutatakse ZIP-ekspordis.

1. Ava Plaanisepas testplaan ning vali **Fail → Avalda veebivaade**. Vali Google’i testkonto ja festival, milles oled toimetaja.
2. Kontrolli brauseris loataotluse eelvaadet ja kinnita avaldamine. Rakendus näitab jagamislinki. Ava see väljalogitud brauseris ja kontrolli kaarti ning objekte.
3. Muuda töölauaplaani ja kontrolli, et jagatud link näitab endiselt avaldamise hetke seisu. Uus avaldamine annab uue lingi.

Worker hoiab ekspordiandmeid ja PNG-d ühe objektina privaatses R2 hoidlas. Lingi saanud kasutaja saab vaate avada sisselogimiseta. Kohalik link töötab selles arvutis. Esimene katse toetab kuni 12 MiB JSON-päringut.

## Avaldatud veebivaadete haldamine

Rakenda enne Workeri uuendamist migratsioon `0005_publications.sql` ülal kirjeldatud D1 käsuga. Ava **Fail → Avaldatud veebivaated…**. Loend näitab kõigi nende festivalide avaldamisi, kus sinu konto on toimetaja. Otsi festivali või plaani nime järgi. Igal avaldamisel on oma rida koos avaldamisaja, avaldaja ja olekuga. Nime kõrval olevad kaheksa märki on lingi tunnuse lõpp.

1. Avalda sama katseplaan kaks korda ja ava mõlemad lingid väljalogitud brauseris.
2. Vali vanem rida ja kontrolli linki. Vajuta **Sulge link…** ja kinnita valik. Suletud rea juures on näha sulgemise aeg.
3. Laadi mõlemad lingid uuesti. Suletud link peab tagastama HTTP 404. Teine link peab endiselt avanema. Juba avatud leht ja varem salvestatud koopiad jäävad alles.

Töölauaklient küsib loendi teelt `GET /v1/publications` ning sulgeb valitud lingi päringuga `POST /v1/publications/{id}/revoke`. Mõlemad kasutavad töölauakonto ID-tokenit. Sulgemine jätab plaani Drive’is ja avaldatud hetktõmmise privaatses R2 hoidlas alles. Sama lingi korduv sulgemine säilitab algse sulgemisaja.

Enne haldusloendi lisamist loodud linkidel puudub seos festivaliga. Need avanevad varasema aadressiga ja jäävad loendist välja. Uuesti avaldamisel saad hallatava lingi. Varasem link jääb seejuures tööle.

### Sama lingi uuendamine

Rakenda ka migratsioon `0006_publication_revisions.sql`. Olemasolevatel haldusloendi linkidel on esimeseks versiooniks nende senine hetktõmmis.

1. Muuda töölaual avatud katseplaani. Vali **Fail → Avaldatud veebivaated…**, vali aktiivne link ja vajuta **Uuenda linki…**.
2. Kontrolli kinnituses festivali, senise plaani nime ja lingi tunnuse lõppu. Vaata brauseris avanenud eelvaadet. **Uuenda sama linki** avaldab avatud plaani eelvaate kõigile selle lingi saajatele. Kui soovid senise lingi sisu säilitada, vali **Tühista** ja avalda eraldi veebivaade.
3. Laadi varasem jagamislink brauseris uuesti. Aadress jääb samaks ja avaneb värske seis. Loendis on näha ka viimane uuendaja ning muutmisaeg. Teised sama plaani lingid säilitavad oma seisu. Lingile jõuavad ainult kinnitatud eelvaate muudatused.

Töölauarakendus saadab päringuga `PUT /v1/publications/{id}` sama loataotluse paketi nagu esmasel avaldamisel. Päises `If-Match` on haldusloendist saadud `revisionId` jutumärkides. Worker kontrollib festivali toimetajaõigust, salvestab uue hetktõmmise eraldi R2 objektina ja vahetab D1 viite ainult seni aktiivsel ja sama alusversiooniga lingil. Vahepeal muutunud lingi korral ava loend uuesti ja kontrolli värsket seisu. Suletud link jääb suletuks. Varasemad hetktõmmised jäävad privaatsesse hoidlasse.
