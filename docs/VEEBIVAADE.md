# Staatiline veebivaade — esimene prototüüp

Desktopis vali **Fail → Ekspordi veebivaade…**, vali korraldaja- või tehnikaprofiil ja salvesta ZIP. Vaikenimi on `veebivaade-Plaani_nimi.zip`. Paki see lahti ning ava `index.html` brauseris. Sama HTML on jagatav ka üksinda: kaart, andmed, stiilid ja JavaScript on sellesse kaasatud. Internetti ega serverit ei kasutata.

Telefonis peab faili avama JavaScripti toetavas veebibrauseris. Telefoni failihalduri HTML-eelvaade (eriti iOS Quick Look) ei pruugi seda käivitada. Alternatiiv on panna lahtipakitud failid tavalisele staatilisele veebimajutusele; rakenduse backendit pole vaja. ZIP ise pole veebileht. Füüsiliste Androidi/iOS-i seadmete failide avamise töövoog vajab veel kontrolli.

## Kasutamine

- Lohista kaarti ühe sõrme või hiirega, suumi kahe sõrmega, hiirerulliga või nuppudega `+ / −`.
- Puuduta objekti, et vaadata nime, tüüpi, mõõte, märkmeid ning inventari ja seadmeid. Kaabli valimine näitab tüüpi, pikkust ja kaablimärkusi. Pikslikoordinaate ega pöördenurki infopaneelis ei näidata.
- Nimeotsingu tulemuse valimine viib objekti juurde. Ka peidetud objekt on otsitav ja tuuakse valimisel nähtavale.
- Nupp **Objektid** avab grupeeritud objektide loendi: arvutis vasakpoolse paneelina ja telefonis täisekraanil. Ridadel on desktopiga samad tüübiikoonid, värvid ning mõõdu-/koguseinfo. Filtreerida saab nime, tüübi ja grupi järgi. Rea valimine viib kaardil kogu objekti juurde; telefonis loend sulgub. „Sulge” ja Escape minimeerivad loendi.
- Aiavõrgu mistahes osa puudutamine valib terve võrgu. Otsingus ja objektivaates on võrk ühe reana, koos aedade arvu, kogupikkuse, aiakivide ja osade arvuga.
- Tüübipõhised kihilülitid peidavad ja taastavad objekte; `Kogu plaan` mahutab kaardi ja nähtavad objektid ekraanile.
- Kõik toimingud muudavad ainult brauseri vaadet. Plaani muuta ega salvestada ei saa.

## Pakett ja andmepiir

ZIP sisaldab `index.html`, `plan.json` ja kaardi olemasolul `map.png`. Kaart kodeeritakse PNG-ks ilma mõõtmeid muutmata. `plan.json` viitab kaardile suhtelise teega; HTML-is olev andmekoopia väldib kohaliku `file://` avamise `fetch`-piiranguid. Kaardi duplitseerimine suurendab paketti; see on prototüübis teadlik kompromiss üksikfaili jagatavuse kasuks.

`WebViewMapper` teeb `planner-core` tasemel eraldi lubatud väljadega teisenduse. Juurmudeli `schemaVersion` on **1**; see on sõltumatu rakenduse versioonist ja `.pplan` vormingust 28. Domeeniobjekte otse JSON-iks ei serialiseerita. `WebViewExporter` vastutab HTML-i ja ZIP-i loomise eest. GUI dialoog valib profiili/faili ning annab aktiivse aluskaardi PNG-kujul core'i teenusele.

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
