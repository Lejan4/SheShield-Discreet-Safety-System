# SheShield | Profil 2.4

Rad u pozadini i postupak nadogradnje opisani su u **POZADINA_2_4.md**. Pripremite mikrofon jednom prije izlaska iz aplikacije. Verzija 2.4 ne mijenja kontakte ni zaštitu od ponavljanih SMS-ova.

Android prototip za diskretnu ličnu sigurnost. Naziv i ikonica su neutralni. Ovo nije nevidljiva sistemska aplikacija niti zamjena za hitne službe.

## Pokretanje u Android Studiju

1. Raspakujte projekat u novi folder. Otvorite folder koji sadrži `settings.gradle.kts`.
2. Gradle JDK postavite na ugrađeni JDK 17 ili noviji kompatibilan JDK. Projekat koristi AGP 9.1.1, Gradle 9.3.1 i Android SDK 36.1.
3. Sačekajte Gradle Sync. Prihvatite instalaciju nedostajućih SDK komponenti.
4. Povežite otključani Android telefon s uključenim USB debuggingom, prihvatite vezu i kliknite Run.
5. Za direktnu instalaciju koristite priloženi APK, ako postoji u paketu isporuke. Ako je stara verzija potpisana drugim ključem, Android ne dozvoljava nadogradnju. Prije deinstalacije zapišite svoje postavke: deinstalacija ih briše. Projekat zadržava stari applicationId, a debug potpis je standardni lokalni Android Studio potpis.
6. Bez Android Studija: JDK + Android SDK, podesiti vlastiti `local.properties`, zatim `gradlew.bat :app:assembleDebug` ili `gradlew.bat :app:installDebug`.

Ne treba Gemini API ključ. Firebase AI, Retrofit, Moshi i Room uklonjeni su jer nisu potrebni ovoj verziji. Gradle wrapper je uključen. Release uključuje R8 i uklanjanje nekorištenih resursa, ali traži vaš vlastiti potpis za distribuciju.

## Prvo podešavanje

- Napravite dva različita PIN-a od 4 do 8 cifara. Ne koriste se javno poznati početni PIN-ovi.
- U privatnim postavkama dodajte do osam ličnih kontakata. Prvi je primarni. Možete izabrati broj iz imenika ili ga unijeti ručno.
- Dodajte stvarnu Bluetooth MAC adresu: ručno, preko pretraživanja ili liste uparenih uređaja. Oznaka/naziv služi samo za prikaz.
- Početni režim je **stvarno slanje**. Pri prvoj nadogradnji na 2.1 također se uključuje stvarno slanje. Odobrite SMS i poziv dozvole; za SMS je potreban mobilni signal i operaterska usluga. Za vježbu možete zasebno uključiti probni režim.
- U zaštićenim postavkama prikazana je spremnost: SMS dozvola, precizna lokacija, uključen GPS i zadana SMS SIM kartica. Unos običnog broja je tačno 9 cifara, a hitnog tačno 3 cifre. Broj iz imenika +387/00387 pretvara se u lokalni oblik. Lokalni broj 0xxxxxxxx pri slanju pretvara se u +387xxxxxxxx. Kratki broj koristi birač samo ako je primarni; ne koristi automatski SMS.
- Nakon migracije starih postavki kontakti i važeći različiti PIN-ovi se čuvaju, a detekciju uređaja treba ponovo registrovati MAC adresom. Stari široki filter po imenu namjerno je uklonjen.

## Aktivacija

### Lični ili dogovoreni uređaj

Samo pojavljivanje registrovanog uređaja može pokrenuti proceduru. Pritisak dugmeta za fotografisanje se ne obrađuje. Nije dovoljan isti naziv ili prefiks proizvođača.

Nakon registracije postoji 90 sekundi za odlaganje uređaja. Opažanje tokom tog vremena uzima se kao početno stanje. Svaka detekcija ima trajno sačuvanu oznaku da je već obrađena. Ponovljeni paketi, pauza skeniranja, istek dvije minute i restart aplikacije sami ne pripremaju novu detekciju.

Za povezani/upareni Bluetooth Classic shutter, potvrđeni ACL prekid veze priprema čekanje novog ACL povezivanja. Sam rezultat pretrage tada nije dovoljan. Za Bluetooth uređaj koji se samo oglašava i ne daje događaje povezivanja, u privatnim postavkama `Uređaji` izaberite `Pripremi novu detekciju`. Sljedeće opažanje tada je odobreni okidač; ako je uređaj već vidljiv, može uslijediti odmah. S generičkim oglasima nije moguće pouzdano razlikovati fizičko gašenje od propuštenog skeniranja, pa nema ponovnog naoružavanja samo po vremenu.

Bluetooth Classic discovery radi u periodičnim ciklusima od približno 45 sekundi, pa detekcija nije trenutna. BLE radi s filterima na nižoj potrošnji.

Bluetooth mora biti uključen i uređaj mora biti vidljiv/oglašavati se ili dati ACL događaj povezivanja. Neki shutteri su vidljivi samo dok se uparuju. Poznavanje adrese ne čini nevidljiv uređaj dostupnim. Provjerite ponašanje svog primjerka; generički Bluetooth uređaji nisu svi automatski kompatibilni. Privatna BLE adresa može se mijenjati. MAC nije kriptografski dokaz autentičnosti.

### Pokret mobitela

Dva jaka, odvojena vrha ubrzanja (najmanje 2,2 g) unutar 2,2 sekunde, s povratkom ispod 1,4 g između vrhova, pokreću istu proceduru. Postoji pet sekundi odmaka senzora i 120 sekundi minimalnog odmaka između novih aktivacija. Preostali razmak prikazan je na početnom ekranu. Istek tog vremena ne pokreće nikakvo slanje; potreban je novi znak. Kretanje i nošenje telefona mogu dati lažnu aktivaciju. Testirajte u hodu i u torbi.

Koristi se wake-up akcelerometar ako postoji. Ako ga uređaj nema, uz uključenu opciju `Pokreti pri ugašenom ekranu` servis drži djelimični CPU wake-lock. To povećava potrošnju baterije; opcija se može isključiti. I dalje treba fizički provjeriti ponašanje konkretnog modela i izuzeti aplikaciju iz agresivnog uspavljivanja.

### Ručna provjera i PIN

`Provjera uređaja` pokreće deset sekundi odbrojavanja pod neutralnim nazivom. Glavni PIN otkazuje. Pomoćni PIN zatvara prikaz i nastavlja slanje, bez glasnog poziva. Isto ponašanje važi za pomoćni PIN na zaključanim postavkama. Postavke se ponovo zaključavaju nakon napuštanja aplikacije. Pet pogrešnih pokušaja pristupa donosi 30 sekundi pauze.

## Policija i tuđi uređaji

Prekidač `Uređaj drugog člana` namijenjen je unaprijed dogovorenom i registrovanom uređaju. Za njega je službeni kontakt primarni (podrazumijevano 122 za BiH, provjerite zemlju). Lični SMS kontakti ostaju dodatni. Službeni hitni broj otvara se u sistemskom biraču putem korisničke radnje, jer Android ne dozvoljava običnoj aplikaciji da tiho uspostavlja hitne pozive.

Nepoznat shutter, isto ime, isti proizvođač ili neprovjeren signal ne pokreću automatsku prijavu policiji. Na kratke hitne brojeve nema automatskog SMS slanja. Ova verzija nema integraciju s policijskim dispečerskim sistemom. Nikada ne testirajte stvarno slanje prema hitnoj službi.

## Slanje bez ponavljanja po tajmeru

Jedna aktivacija stvara jedan ID alarma. Prije predaje SMS-a trajno se rezerviše pokušaj za taj ID i kontakt. Nakon predaje nema ponavljanja zbog proteka dvije ili pet minuta, izostale potvrde dostave, promjene dozvola ili restarta. Neizvjestan ishod i djelimično poslani segmenti ostaju vidljivi u evidenciji, bez automatskog ponavljanja cijele poruke.

Jedini automatski ponovni pokušaj direktnog SMS-a dozvoljen je kada su za **sve** segmente stigle potvrde da nisu poslani zbog isključenog radija ili nedostatka mobilne usluge. To je nastavak dostave već pokrenutog alarma, ne novi alarm. Ako je početna poruka bila bez koordinata, ostaje jedna vezana dopuna lokacije, a ne periodično izvještavanje.

Nadogradnja na 2.2 zadržava prethodne lokalne alarme u evidenciji, ali im zaustavlja dalje slanje i izvoz; briše ranije zakazane dopune i odbrojavanje. To sprečava da se stari niz nastavi odmah nakon nadogradnje. PIN-ovi, kontakti, grupni kod i registrovane MAC adrese ostaju. Za novi alarm potreban je novi znak. Probni režim se ovom nadogradnjom ne mijenja.

## Bez mreže: A → B → C

1. Na svim telefonima instalirajte istu verziju aplikacije i uključite profil i lokalnu razmjenu.
2. U `Veze` kopirajte kod s telefona A i unesite ga na B i C. Koristite pouzdan kanal. Kod grupe daje pristup podacima iz SOS poruka unutar te grupe; nije javni identifikator.
3. Za vježbu uključite probni režim na A/B/C. Na A aktivirajte probnu poruku bez mobilne mreže i interneta, s uključenim Bluetoothom.
4. B u blizini preuzme poruku preko šifrovanog BLE GATT prenosa. Provjerite zaštićenu evidenciju.
5. Udaljite A. Dovedite B do C. C treba da preuzme isti ID, s povećanim brojem prenosa.
6. Za slanje preuzete stvarne poruke na B/C treba uključiti `Prosljeđivanje SMS-a drugim članovima`, isključiti lokalni probni režim i odobriti SMS. Poruka koja je nastala u probnom režimu nikada se kasnije ne pretvara u stvarni alarm.
7. Telefon s dostupnom mobilnom uslugom pokušava SMS. S dostupnim internetom može predati poruku podešenom HTTPS gatewayu. Ako nema ni jednog od tih uslova, čuva je do isteka i ponavlja pokušaje.

Ovo je ograničena mreža pouzdanih učesnika, a ne javno otvorena mreža svih instalacija. Otvorena mreža prolaznika traži registraciju identiteta, infrastrukturu povjerenja i drugačiju kontrolu zloupotrebe. Uključivanje Bluetootha ne daje internet ni mobilni signal.

### Protokol i ograničenja

- AES-256-GCM šifruje pakete i cijelu razmjenu. ECDSA P-256 potpis vezuje sadržaj za identitet izvornog telefona. Grupni kod se ne emituje u oglasima.
- Svi članovi s kodom grupe mogu čitati podatke te grupe. Potpis potvrđuje integritet i kontinuitet identiteta, ne stvarni identitet osobe ili istinitost prijave. Pouzdan član može sastaviti svoj lažni događaj ili lažnu potvrdu za grupu.
- Jedinstveni UUID, rok od šest sati, najviše osam prenosa, najviše 64 događaja i ograničena veličina razmjene.
- Red i statusi se čuvaju šifrovano pomoću Android Keystorea. PIN-ovi se čuvaju kao posoljeni PBKDF2 sažeci, ne kao otvoren tekst. Backup aplikacije je isključen.
- Preuzimanje poruke nije potvrda dostave. `sent` znači da je SMS mreža prihvatila sve segmente. `delivered` traži uspješan status u izvještaju operatera; taj izvještaj možda nije dostupan.
- Potvrde se prenose lokalnom mrežom. Izvorni telefon ne odustaje samo zato što je drugi telefon preuzeo podatke.
- Ne postoji garancija da je samo jedan telefon prvi dobio vezu. Duplikati SMS-a su mogući prije razmjene potvrde ili pri neizvjesnom prekidu. Gateway uklanja iste ID-eve na serveru, ali nema globalne transakcije između direktnog SMS-a i servera.
- Šest sati bez odgovarajuće veze znači istek bez dostave. Ne šalju se izmišljene ili podrazumijevane koordinate.
- Lokacija u poruci je lokacija izvornog telefona, sa vremenom i procjenom tačnosti. Ako se detektuje uređaj drugog člana bez njegovog telefona, to je približna lokacija prijemnog telefona, što se izričito navodi u SMS-u. Koristi se lokacija ne starija od 60 sekundi; traži se GPS i mrežni izvor do 20 sekundi, a biraju se dostupne koordinate s najmanjom procjenom greške. GPS počinje tražiti već tokom odbrojavanja. Ako nije dostupna, SMS to jasno kaže; narednih 15 minuta pokušava se dobiti lokacija i poslati zasebna dopuna s novim ID-em i vezom na prvobitni alarm. Nema tvrdnje o apsolutnoj tačnosti; procjena greške u metrima navedena je uz koordinate. Pristup svježoj lokaciji u pozadini može tražiti sistemsku dozvolu `Uvijek dozvoli`.

## Hotspot

Na Androidu 8+ aplikacija može zatražiti `LocalOnlyHotspot` bez interneta. Uključuje ga privremeno za poruke koje čekaju vezu, najviše 90 sekundi po sesiji, uz najmanje pet minuta između pokušaja. Na Androidu 7 ostaje BLE prenos.

SSID ne sadrži koordinate ili oznaku SOS. Pristupni podaci i sesijski token razmjenjuju se u šifrovanom BLE paketu unutar grupe. U `Veze` na prijemnom telefonu bira se `Odobri lokalno povezivanje`; Android 10+ može tražiti sistemsku potvrdu. Zatim aplikacija preko lokalnog TCP kanala razmijeni šifrovane pakete u oba smjera. Proces se ne prebacuje globalno na Wi-Fi mrežu bez interneta. Android može spriječiti uključivanje zbog dozvola, drugog hotspota ili hardvera. Potpuno tiho univerzalno automatsko povezivanje nije obećano. BLE ostaje samostalan kanal.

## Zvuk pri lokalnoj SOS aktivaciji

U privatnim postavkama otvorite `Zvuk i snimci`, uključite `Automatski snimaj zvuk`, prihvatite objašnjenje i odobrite mikrofon. Dok je aplikacija otvorena, foreground servis se priprema i za mikrofon. Zatim se aplikacija može napustiti i ekran ugasiti. Lokalni SOS znak (registrovani uređaj, dva potresa ili ručna provjera) pokušava početi snimanje odmah, prije deset sekundi za PIN. Pravi PIN zaustavlja snimanje i zadržava do tada nastalu datoteku. PIN za prisilu ostavlja snimanje. Tuđa preuzeta SOS poruka ne pokreće mikrofon.

Snimanje je posebno uključivanje, ne automatska nova dozvola pri nadogradnji. Početno je isključeno. Ne snima se prije znaka. U probnom režimu nema automatskog snimanja SOS-a, ali postoji izričito dugme `Test snimanja bez slanja SMS-a`.

- Format: M4A/AAC, mono, 16 kHz, 32 kbit/s, približno 0,24 MB/min plus zaglavlje.
- Datoteke se zatvaraju u dijelovima do pet minuta. Snimanje se nastavlja dok ga korisnica ne zaustavi, dok sistem/mikrofon/poziv ne prekine rad ili dok nema prostora.
- Granica po aplikaciji za snimke je 250 MB; novi dio ne počinje ako je manje od 32 MB slobodnog prostora. Raniji snimci se ne brišu automatski.
- Datoteke su u privatnom internom direktoriju aplikacije; indeks je u šifrovanim preferencama. Ovo nije tvrdnja o zasebnoj AES enkripciji svakog audio fajla. Androidova zaštita privatnih podataka i zabrana backupa ostaju.
- Iza PIN-a su preslušavanje, ručni izvoz kroz sistemski izbor odredišta i potvrđeno brisanje. Snimci se ne šalju SMS-om, BLE mrežom ili gatewayem.
- Aktivno snimanje ima obavijest sa radnjom za zaustavljanje i Androidovu oznaku mikrofona. Ne zaobilaze se sistemska obavještenja i kontrole privatnosti.
- Tokom snimanja aplikacija nudi poziv kao zasebnu radnju umjesto automatskog pozivanja, da ne prekine mikrofon. SMS nije blokiran. Tuđi dolazni poziv ili druga aplikacija koja koristi mikrofon može prekinuti ili utišati snimanje. Telefonski pozivi se ne snimaju.
- Nakon prisilnog prekida procesa, posljednji M4A dio može biti nedovršen; raniji zatvoreni dijelovi ostaju. Izvoz je moguć, ali nedovršeni dio nije nužno reproduktivan.

**Ograničenje mikrofona:** Android ne dozvoljava univerzalno pokretanje microphone foreground servisa iz pozadine ili iz BOOT_COMPLETED. Nakon restarta telefona ili smrti procesa otvorite profil da ponovo pripremite mikrofon i provjerite status. Bluetooth/SMS mogu se oporaviti odvojeno; nemogućnost snimanja ne zaustavlja slanje. Nije obećano snimanje nakon force stop, oduzete dozvole ili sistemskog isključenja mikrofona.

## Rad u pozadini

Profil podrazumijevano ostaje aktivan. Praćenje ne zavisi od Activity ekrana. Na gašenje ekrana zaustavlja se nefiltrirano pretraživanje za listu uređaja i vraćaju se MAC/service filteri. Dodatni filtrirani BLE PendingIntent na Androidu 8+ omogućava sistemski poziv kada se registrovani uređaj pojavi; provjerava se ista sačuvana MAC adresa i ista oznaka prethodne detekcije, bez zaobilaženja zaštite od ponavljanja. Za Classic uređaje ostaju periodična pretraga i ACL događaji povezivanja. Otvaranje aplikacije više ne pokreće nepotrebno višestruko restartovanje skeniranja; greška prečestog skeniranja ima odmak za oporavak. Koristi foreground servis s neutralnom obaviješću, sticky restart i BOOT_COMPLETED/MY_PACKAGE_REPLACED oporavak nakon prvog podešavanja. Android i dalje prikazuje aplikaciju u sistemskim postavkama i aktivnim uslugama. Bluetooth se pri otvaranju aplikacije traži sistemskim dijalogom ako je isključen. Android 13+ ne dopušta aplikaciji da ga tiho uključi.

Force stop, gašenje telefona, oduzete dozvole, isključen Bluetooth i restrikcije proizvođača mogu prekinuti rad. Nema pokušaja zaobilaženja sistemskih ograničenja ili skrivanja od vlasnice telefona. Za registrovane uređaje podrazumijevano je uključeno održavanje CPU-a radi ugašenog ekrana, što povećava potrošnju. Opcija se može promijeniti u privatnim postavkama. Za Samsung otvorite postavke aplikacije → Baterija → Bez ograničenja i uklonite je iz uspavanih aplikacija. Dostupno je i dugme za korisnički odobreno izuzeće iz optimizacije baterije. Force stop se ne zaobilazi. Slanje SMS-a može biti vidljivo u sistemskoj aplikaciji za poruke. Poziv može biti vidljiv; zato se pri PIN-u za prisilu preskače.

## Opcionalni internet gateway

Osnovni Bluetooth, senzori, lokalna razmjena i SMS ne zahtijevaju backend. Za dostavu putem samo interneta treba pokrenuti gateway i podesiti dostavnog provajdera. U `gateway/server.py` je referentni HTTPS servis u standardnom Pythonu.

Potrebni su Python 3.10+, važeći TLS certifikat i privatni ključ, jak `PROFILE_API_TOKEN` (najmanje 24 znaka) i dostupna HTTPS adresa. Primjer varijabli je u `gateway/env.example`. Isti token i adresu `https://vas-server:8443/events` unesite u aplikaciju. Ne stavljajte privatne ključeve ili tokene u ZIP ili repozitorij.

Za stvarno slanje iz gatewaya traži se SMS provajder: referentni adapter koristi Twilio, s `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN` i `TWILIO_FROM`. Bez tih podataka server samo čuva red i ne dostavlja kontaktima. `queued` nije dostava. Prihvatanje od provajdera vodi se kao `sent`, bez tvrdnje da je telefon primaoca primio poruku. Nisu uključeni callbacks provajdera za krajnju dostavu. Polje `official` se ne koristi za automatsko slanje hitnim službama.

Gateway je referentni prototip za kontrolisano testiranje, ne javni servis spreman za produkciju. Za javno postavljanje trebaju nadzor, ograničavanje zahtjeva, upravljanje korisnicima/ključevima, politika čuvanja i saglasnosti, te robustan produkcijski HTTP server. Aktivnosti se brišu nakon originalnog roka događaja. Neizvjestan odgovor SMS provajdera ili prekid nakon rezervacije pokušaja zadržava stanje `uncertain`/`submitting`; server ga ne ponavlja automatski. Potrebna je ručna provjera kod provajdera prije ponovnog pokušaja.

## Provjere

- `python -m unittest discover -s tests -p "test_*.py" -v` provjerava gateway sa zamjenskim provajderom, bez stvarnih poruka.
- `javac -d test-classes app/src/main/java/com/example/core/Rules.java tests/RulesTest.java` pa `java -cp test-classes RulesTest` provjerava pravila MAC-a, pojavljivanje, shake, istek i limite.
- `gradlew.bat :app:assembleDebug` provjerava Android izgradnju.
- Obavezno provesti matricu iz `TESTIRANJE.md` na stvarnim telefonima. Uspješna izgradnja ne dokazuje pouzdanost radio-prenosa, senzora, OEM procesa ili operatera.

## Izvori za Android ograničenja

- Bluetooth uključivanje: https://developer.android.com/reference/android/bluetooth/BluetoothAdapter#enable()
- Pozadinski BLE: https://developer.android.com/develop/connectivity/bluetooth/ble/background
- Lokalni hotspot: https://developer.android.com/develop/connectivity/wifi/localonlyhotspot
- Wi-Fi potvrda povezivanja: https://developer.android.com/develop/connectivity/wifi/wifi-bootstrap
- Foreground servis: https://developer.android.com/develop/background-work/services/fgs/service-types
- Hitni pozivi: https://developer.android.com/reference/android/content/Intent#ACTION_CALL
- Policija 122 u Sarajevu: https://www.sarajevo.ba/bs/hitne-sluzbe
- Referentni SMS adapter: https://www.twilio.com/docs/messaging/api/message-resource

## Dodatni izvori i provjere 2.3

- Mikrofon foreground servis: https://developer.android.com/develop/background-work/services/fgs/service-types#microphone
- Ograničenja pozadinskog pokretanja: https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- Dokaz ograničenja nefiltriranog skeniranja pri ugašenom ekranu: https://developer.android.com/reference/android/bluetooth/le/BluetoothLeScanner
- AudioPolicyTest je čisti Java test dozvole, uključivanja, pripreme dok je aplikacija vidljiva, nastavka u pozadini, izolacije probnog režima i granice prostora. Ne zamjenjuje test stvarnog mikrofona.

## Recognition

SheShield received a **Special Recognition Award at the SheSafe Hackathon in Belgrade** for its innovative approach to discreet, affordable, and technology-supported personal safety. 
## Project Status

This project was developed as a hackathon prototype and demonstration of how low-cost Bluetooth hardware and Android technology can be combined to create an accessible personal safety solution.

> [!IMPORTANT]
> SheShield is a prototype developed for educational and demonstration purposes. It should not be considered a replacement for official emergency services or certified personal safety devices.

## Copyright

Copyright © 2026 **Lejan Kozlić**. All rights reserved.

This project, including its source code, design, documentation, and associated materials, is the intellectual property of Lejan Kozlić.

No part of this project may be copied, modified, distributed, published, sublicensed, or used for commercial purposes without prior written permission from the copyright owner.

