# Staatiline veebivaade — v0.9.0 juhend

Drive’i ühenduse, püsivate töökoopiate ja kaitstud/avalike festivali veebilehtede tulevane teostus on kirjeldatud [PILV_JA_VEEB.md](PILV_JA_VEEB.md). Need pilvefunktsioonid ei ole veel rakendatud.

Desktopis vali **Fail → Ekspordi veebivaade…**, vali korraldaja-, tehnika- või loataotluse profiil ja salvesta ZIP. Vaikenimi on `veebivaade-Plaani_nimi.zip`. Paki see lahti ning ava `index.html` brauseris. Sama HTML on jagatav ka üksinda: kaart, andmed, stiilid ja JavaScript on sellesse kaasatud. Internetti ega serverit ei kasutata.

Telefonis peab faili avama JavaScripti toetavas veebibrauseris. Telefoni failihalduri HTML-eelvaade (eriti iOS Quick Look) ei pruugi seda käivitada. Alternatiiv on panna lahtipakitud failid tavalisele staatilisele veebimajutusele; rakenduse backendit pole vaja. ZIP ise pole veebileht. Füüsiliste Androidi/iOS-i seadmete failide avamise töövoog vajab veel kontrolli.

## Kasutamine

- Lohista kaarti ühe sõrme või hiirega, suumi kahe sõrmega, hiirerulliga või nuppudega `+ / −`.
- Mõõtkavariba asub kaardiala vasakus alanurgas, arvestab desktopi legendi laiusega ning liigub avatud objektiinfo kohale. See uueneb suumimisel. Pealkirja all olev aeg näitab paketi loomise aega kasutaja kohalikus ajavööndis.
- Puuduta objekti, et vaadata nime, tüüpi, mõõte, märkmeid ning inventari ja seadmeid. Kaabli valimine näitab tüüpi, pikkust ja kaablimärkusi. Pikslikoordinaate ega pöördenurki infopaneelis ei näidata.
- Tühja kaardiala puudutamine eemaldab valiku, oranži kontuuri ja objektiinfo. Brauseri vaikimisi SVG-fookusraami ei kuvata; klaviatuuriga valimine kasutab sama oranži kontuuri.
- Otsing asub ainult objektide legendis; tulemuse valimine viib objekti juurde. Ka peidetud objekt on otsitav ja tuuakse valimisel nähtavale.
- Nupp **Objektid** avab grupeeritud objektide loendi: arvutis vasakpoolse paneelina ja telefonis täisekraanil. Ridadel on desktopiga samad tüübiikoonid, värvid ning mõõdu-/koguseinfo. Filtreerida saab nime, tüübi ja grupi järgi. Rea valimine viib kaardil kogu objekti juurde; telefonis loend sulgub. „Sulge” ja Escape minimeerivad loendi.
- Rea ja grupi silmanupp peidab või näitab objekti/gruppi. Grupi peitmine säilitab üksikobjektide eraldi peitmise. Otsingust või legendist peidetud objektile liikumine taastab selle ning vajadusel tema lähteobjektide nähtavuse; silmanupuga saab selle uuesti peita.
- Grupi pealkiri pakib read kokku või lahti; kaablite grupp on alati viimane. Kaardilt valimine avab vastava grupi ja kerib avatud legendi valitud reani. Legendist liikumine säilitab suumi või vähendab seda, kui terve objekt ei mahu vaatesse.
- Kaabel on nähtav ainult siis, kui nii lähtekilp kui tarbija on nähtavad. Seotud inventari-, väljundi- ja muud tekstikastid järgivad oma lähteobjekti nähtavust; nende enda peitmise valik säilib.
- Aiavõrgu mistahes osa puudutamine valib terve võrgu. Otsingus ja objektivaates on võrk ühe reana, koos aedade arvu, kogupikkuse, aiakivide ja osade arvuga.
- Tüübipõhised kihilülitid peidavad ja taastavad objekte; `Kogu plaan` mahutab kaardi ja nähtavad objektid ekraanile.
- `Taasta algvaade` taastab ekspordi algsed objektide, gruppide ja kihtide nähtavused, avab kokkupakitud grupid, tühjendab legendiotsingu, sulgeb objektiinfo, peidab nimed ning mahutab plaani ekraanile.
- Kõik toimingud muudavad ainult brauseri vaadet. Plaani muuta ega salvestada ei saa.

## Pakett ja andmepiir

ZIP sisaldab `index.html`, `plan.json` ja kaardi olemasolul `map.png`. Kaart kodeeritakse PNG-ks ilma mõõtmeid muutmata. `plan.json` viitab kaardile suhtelise teega; HTML-is olev andmekoopia väldib kohaliku `file://` avamise `fetch`-piiranguid. Kaardi duplitseerimine suurendab paketti; see on prototüübis teadlik kompromiss üksikfaili jagatavuse kasuks.

`WebViewMapper` teeb `planner-core` tasemel eraldi lubatud väljadega teisenduse. Juurmudeli `schemaVersion` on **1** ning `exportedAt` on UTC ISO-8601 ajatempel; need on sõltumatud rakenduse versioonist ja `.pplan` vormingust 28. Domeeniobjekte otse JSON-iks ei serialiseerita. `WebViewExporter` vastutab HTML-i ja ZIP-i loomise eest. GUI dialoog valib profiili/faili ning annab aktiivse aluskaardi PNG-kujul core'i teenusele.

`objects` säilitab joonistatavad osad nende kihistusjärjekorras. `entries` koondab `WebViewLegendMapper` abil loogilised objektid: `memberIds` seob kõik sama aiavõrgu osad. Seosed pärinevad `EventPlan.fenceNetworkRows` mudelist; lähestikku või kokkupuutuvaid sõltumatuid aedu ei liideta. Sama loogilist identiteeti kasutavad otsing, objektivaade, kaardivalik ja objekti juurde liikumine. Legendi tehnilised väljad pärinevad ainult juba filtreeritud profiiliandmetest.

Geomeetria kasutab algse kaardi pikslikoordinaate. Telgid säilitavad vasaku ülanurga ankru ja pöörlevad keskpunkti ümber; kujuobjektide ankur on keskpunkt. Alade/joonte punktid on absoluutsed ega saa lisapööret, sest nende geomeetria on juba pööratud. Aia otspunkt arvutatakse mudeli mõõtkavast ja pöördenurgast. Objektide kihistus säilib. Üksikobjektide ja gruppide peitmine säilib; veebivaate tüübikihid on alguses sisse lülitatud.

Korraldajapakett **ei sisalda** kilpe, nende külge seotud tekstobjekte, väljundite tekstobjekte, seadmete võimsusvälju ega ühendus-/kaabliandmeid. Profiil valitakse ekspordil, veebis seda vahetada ei saa. Tehnikaprofiil lisab kilpide koguvõimsuse, seadmete võimsused ning objektile tulevate ühenduste allika, pistikutüübi ja kaablimärkused/pikkuste kirjelduse. Kaablid kuvatakse trajektoori ja ühenduspunktide järgi samas kihistuses nagu desktopis, vastava tüübi värvi ja joonepaksusega; 230V kaabel on katkendjoon. Väljundipõhine koormusvaade jääb järgmisse etappi. Vabatekstilised kasutaja märkmed ja seadmete nimed säilivad; neile ei rakendata semantilist teksti filtreerimist.

Tekstobjektid sisaldavad valge taustaga kasti, pealkirja, murtud ridadega märkmeid ja seotud objekti viitejoont. Kuus markerit kasutavad desktopi samu vektorkujundeid. Kilpide läbimõõt, markerite ja tekstide suurus ning joonte/aedade/kaablite paksus kasutavad desktopi `adaptiveMapPixels` arvutust: kaardi tihedusest ja suumist sõltuv ekraanisuurus piiratakse baassuuruse ning selle 1,6-kordse väärtuse vahele. Telkide ja kujuobjektide füüsilised mõõdud suumivad koos kaardiga. Fontide täpne murdmine võib JavaFX-i ja brauseri vahel erineda.

Kõrglahutusega kaartide ekspordi mälu- ja ajakulu ning suurte plaanide mobiilijõudlus vajavad eraldi kontrolli. PWA, Drive, OAuth, kontod, ühismuutmine ja backend puuduvad.

Valiku esiletõst on eraldi SVG-kontuur, mis kasutab objekti enda geomeetriat ja teisendust. `non-scaling-stroke` hoiab kontuuri välisserva suumist sõltumatult 3 ekraanipiksli kaugusel algsest joonest. Objekti värv ja algne joonepaksus valimisel ei muutu.

## Kontrollimine

`WebViewExporterTest` katab JSON-i parsitavust, versiooni, tühja ja kaartita plaani, geomeetriat, põhitüüpe, profiilide andmepiiri, inventari ja märkmeid, kihistust, ZIP-i ning HTML-i skriptielemendist väljumise vältimist.

Lõppkontroll `./gradlew clean test --no-daemon` läbis Java 25 JDK-ga (`JAVA_HOME=/home/matteus/.gradle/jdks/eclipse_adoptium-25-amd64-linux.2`), samuti `git diff --check`. Olemasoleva PDF-i, desktopi kaardijoonistuse ja `.pplan` lugemise/kirjutamise koodi ei muudetud.

6. septembril 2026 kontrolliti eksporditud paketti Chromiumi/Edge'i mobiiliemulatsioonis suurusel 390 × 844 otse `file://` kaudu: kaart ja objektid, otsingutulemuse juurde liikumine, inventari info, pan, kahe puutepunktiga pinch, objekti puudutamine ja kihilülitid läbisid; JavaScripti vigu ei olnud. See ei asenda füüsilise telefoni ega desktopi süsteemse failidialoogi käsitsi kontrolli.

Brauseri regressioonikontroll on korratav: käivita `./gradlew :planner-core:webViewBrowserFixture --no-daemon` ja seejärel `node scripts/test-web-view.cjs`. Node peab leidma Playwrighti; vajadusel määra `PLAYWRIGHT_MODULE` ning `BROWSER_EXECUTABLE` oma paigalduse järgi. Kontroll hõlmab teksti sisu, kuut markerikuju, kaableid, värve, täpseid ekraanimõõte suumidel 0,25 / 1 / 2, mobiilitoiminguid ja korraldajapaketi andmepiiri. Vaatluspildid tekivad `planner-core/build/web-view-fixture` kataloogi.

Kuvamisparanduste järel läbisid 196 Java testi ja brauseri regressioonitest. Ekspordi lõppdialoog avati päris JavaFX-aknas: kõik kolm juhiselõiku olid täielikult nähtavad ning tekst ei olnud lühendatud ega kõrguses lõigatud. Varasemad ekspordipaketid ei uuene automaatselt; paranduste nägemiseks ekspordi plaan uuesti.

Objektivaate testid kontrollivad lisaks aiavõrgu ühist identiteeti ja kihistuse säilimist, ühendamata aedade eristamist, legendiikoonide täpset võrdsust desktopiga, paneeli asukohta arvutis/täisekraani telefonis ning valikukontuuri mõõte suumidel 0,15–6. Kasutaja `kahekymneteine` kontrollkoopias säilitati saadetud ekspordi 70 joonistatavat osa ja aluskaart; varasema samanimelise `.pplan` 21 kattuva aiaosa ID kaudu lisati võrguühendused. Tulemuseks oli 51 loogilist objekti ning kaks aiavõrku (5 ja 16 osa). Originaalfaile ei muudetud.

Selle etapi lõppkontrollis läbisid Java 25-ga 199 testi, `git diff --check`, brauseri regressioonitest ja kasutaja plaani kontrollkoopia test arvuti- ning telefonivaates.

Legendi nähtavuse täiendus ekspordib eraldi `hidden`, `groupHidden` ning seotud objektide `dependsOn` ID-d. Brauser arvutab nende ja kihtide põhjal nähtavuse uuesti, vältides püsivaid nähtavuserandeid. Puuduv või tsükliline sõltuvus jääb peidetuks. Lisaväljad on skeemi 1 tagasiühilduv täiendus; korraldajaprofiili tehnilise info väljajätmine säilib.

Nähtavuse ja navigeerimise etapi lõppkontroll: 200 Java testi (`./gradlew clean test --no-daemon`, Java 25), brauseri regressioonitest ning `git diff --check` läbisid. Brauseritest kontrollib eraldi objekti/grupi/kihi peitmist, sõltuvuste taastumist, kaabli enda peitmisoleku säilimist, puuduvaid/tsüklilisi sõltuvusi, gruppide kokkupakkimist ja valikuni kerimist ning suumi säilimist. Arvuti- ja mobiililegendi kuvatõmmised tekivad kontrollplaani kataloogi.

## Loataotluse vaade

Ekspordidialoogi **Loataotluse vaade** (`PERMIT`) loob piiratud sisuga paketi. Alles jäävad nähtavate telkide, kujundite, markerite, alade, joonte ja aedade nimed, geomeetria, mõõdud, värvid ja tüübiikoonid ning aluskaart. Peidetud objektid, peidetud gruppide liikmed ja desktopis väljalülitatud tüübid jäetakse välja juba core'i teisenduses. Osaliselt peidetud aiavõrk sisaldab ainult eksporditavaid osi ja nende mõõte.

Lubatud väljade loend jätab nii joonistusandmetest kui legendist välja märkmed, inventari, seadmed, grupinimed, lukustusinfo, aiakivide kogused ja tehnilised andmed. Kõik tekstikastid jäetakse välja, sest need võivad sisaldada inventari, väljundeid või sisemisi juhiseid. Paketi saaja ei saa välja jäetud objekte nähtavale lülitada. Rakenduse plaan ja muud ekspordiprofiilid säilivad muutmata.

Objektide nimed ja aluskaardi pildile juba kantud sisu säilivad. Enne jagamist ava eksporditud HTML ning kontrolli neid. See profiil määrab jagatava info ulatuse; see ei kontrolli kohaliku omavalitsuse taotluse nõudeid.

Loataotluse profiili ja ühise legendiotsingu lõppkontrollis läbisid 201 Java testi (Java 25), brauseri regressioonitest ja `git diff --check`. Kasutaja saadetud `veebivaade-kahekymneteine-4/index.html` avati otse Edge’is: 67 joonistatavat osa ja 48 legendikirjet, JavaScripti vigu ei olnud. Vaadati arvuti- ja mobiilisuuruse kuvatõmmiseid; füüsilist telefoni ei kasutatud. Uue loataotluse profiili välimust kontrolliti eraldi genereeritud kontrollplaaniga.

## Eelvaade, nimed ja printimine

Pealkiri asub tööriistariba vasakus servas ja „Objektid” selle kõrval. Arvutis avaneb legend vaikimisi; telefonis jääb kaart alguses avatuks ja legend avaneb nupust täisekraanile. „Nimed kaardil” lülitab sisse nähtavate loogiliste objektide nimed (aiavõrgu kohta üks nimi). Nimed järgivad objekti nimesildi nähtavust ning desktopi ankruid, salvestatud asukohanihet, kirjasuurust ja adaptiivset suumireeglit. Automaatset ümberpaigutust ei tehta. Välimus on must tekst valge äärisega, ilma taustakastita.

Desktopi veebieksport avab pärast profiili valimist brauseris ajutise iseseisva HTML-eelvaate. See on sama HTML, mis sisaldub seejärel salvestatavas ZIP-is. Plaani sisu muutmiseks katkesta salvestamine ja muuda plaani või vali teine profiil; brauseri peitmisvalikud ei muuda ZIP-i. Eelvaate ajutised failid kustutatakse rakenduse tavapärasel sulgumisel.

Veebivaate „Prindi / PDF” avab brauseri printimisdialoogi, kus saab valida PDF-iks salvestamise. A4 rõhtpaigutuses esimene leht sisaldab tervet nähtavat kaarti, ekspordiaega ja mõõtkavariba; järgmised objektide ikoone, värve, nimesid, tüüpe ja mõõte. Kaardil järgitakse aktiivseid kihte, peitmis- ja nimelülitit; infopaneeli ja valikukontuuri ei prindita. Printimise jaoks kasutatakse eraldi SVG-koopiat ja ühtset sümbolite mõõtkava, säilitades brauseri suumi ja kaardi asukoha. PDF kasutab ainult selle veebipaketi profiiliandmeid. Olemasolevat desktopi PDF-eksporti ei muudetud.

Selle etapi kontrollis läbisid Java 25-ga 201 testi ning `git diff --check`. Brauseritest kontrollib vasakpoolset nuppu, arvutis vaikimisi avatud legendi, loogilise objekti ühte kaardinime, nimede mittekattumist ja printimise järel suumi/valiku säilimist. Genereeritud kahe leheküljega A4 rõht-PDF renderdati Poppleriga ning mõlemad lehed vaadati visuaalselt üle. Brauseri PDF salvestamise võimalus sõltub kasutaja brauserist; süsteemset eelvaate avamise ja failivaliku töövoogu selles etapis käsitsi läbi ei klõpsitud.

7. septembri parandused: ekspordiprofiili selgitus on püsivalt nähtav, ilma ingliskeelse detailide avamisnuputa. JavaFX-dialoog avati heledas ja tumedas teemas ning mõlemad kontrollpildid olid täielikult loetavad. Desktopi objektinimesildid kasutavad musta teksti valge välisäärisega; grupinime ja taustakasti ei kuvata. Veebimudeli `label` sisaldab kaardiankrut koos salvestatud nihkega, adaptiivset paigutusnihet, kirjasuurust ja nähtavust. PDF-i legendi värve ja ikoone kontrolliti renderdatud lehel. Java 25-ga läbisid 202 testi ning brauseri regressioonitest kontrollis ankruid suumidel 0,02 / 0,1 / 1 / 4. `git diff --check` läbis.

Nimesiltide loetavuse täiendus: desktop kasutab veebi kirjakaaluga ühtlustatud poolpaksu süsteemikirja. Loataotluse „Nimed kaardil” näitab kõigi juba lubatud objektide nimesid, sõltumata desktopis salvestatud üksiku nimesildi nähtavusest; välja jäetud objekte see ei taasta. Objekti valimine näitab selle nime ajutiselt ka nimelüliti või üksiku sildi peidetud olekus. Objektiinfo sulgemine lõpetab ajutise kuvamise. Brauseritest kontrollib mõlema nähtavusreegli sisse- ja väljalülitamist. Java 25 testid ning `git diff --check` läbisid.

Release'i-eelne täiendus lisab jooksva suumiga mõõtkavariba, ISO-8601 `exportedAt` andmevälja ja kasutaja ajavööndis ekspordiaja ning algvaate taastamise. PDF-i esimene leht kasutab vähendatud leheservi ja suuremat kaardiala ning sisaldab sama ekspordiaega ja valge poolläbipaistva taustaga kaardimõõtkava. Aluskaart eellaaditakse enne brauseri printimisdialoogi ning SVG-koopias määratakse sellele nii `href` kui tagasiühilduv `xlink:href`. Kontroll-PDF on kaks A4 rõhtlehte: kaart koos metaandmetega ning värvide ja ikoonidega objektide loend. `Taasta algvaade` eemaldab ka valikukontuuri ning taastab legendi arvutis avatuks ja telefonis suletuks.

Interaktiivse kaardi mõõtkava paikneb paremas ülanurgas ja varasem lohistamise-suumimise juhis on eemaldatud. Telefonis mahuvad seitse juhtnuppu kahte kompaktsesse ritta. Kaardiala keelab teksti valimise lohistamise ajal ning objektide puutepinna brauseripoolne puudutusvärv on läbipaistev; nähtavaks valikutähiseks jääb rakenduse oranž kontuur. Neid reegleid kontrollib brauseritest 390 × 844 mobiilivaates.

Desktop-rakenduse kaardil on alumises paremas nurgas sama põhimõttega dünaamiline mõõtkava. See kasutab plaani pikslite-meetrite suhet ja tegelikku ekraanisuumi, valib loetava 1/2/5 sammuga pikkuse ning vahetab vajadusel meetrid kilomeetriteks. Arvutus on kaetud eraldi ühikutestiga.
