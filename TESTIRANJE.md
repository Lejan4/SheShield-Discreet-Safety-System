# Provjera verzije 2.4

Prvo slijedite dva testa zaključanog ekrana iz **POZADINA_2_4.md**: dvostruki potres i novi Bluetooth znak, bez otvaranja aplikacije do prijema poruke na drugom telefonu. Automatski zvuk mora prethodno biti dozvoljen i mikrofon pripremljen. Fizički test nije proveden u okruženju za izgradnju.

# Testiranje na telefonu

Sve prvo testirati u probnom režimu i s vlastitim testnim kontaktima. Ne testirati prema policiji ili drugim hitnim službama.

| Test | Očekivani rezultat |
|---|---|
| Otvaranje s isključenim Bluetoothom | Sistemski zahtjev za uključivanje, bez tvrdnje da ga aplikacija može tiho uključiti |
| Odbijanje Bluetooth dozvole | Neutralan status nedostupnosti; aplikacija ostaje upotrebljiva |
| Uređaj istog naziva, različit MAC | Nema aktivacije |
| Registrovani uređaj nakon odmaka | Deset sekundi za PIN, jedan događaj po pojavi |
| Dodavanje uređaja | 90 sekundi bez aktivacije; provjera stabilnosti adrese nakon restarta daljinskog |
| Dva snažna potresa | Jedna aktivacija, uz cooldown |
| Jedno protresanje, hodanje, torba | Ne očekuje se aktivacija; zabilježiti lažne pozitivne rezultate i po potrebi podesiti prag |
| Glavni PIN | Otkazivanje bez reda za slanje |
| PIN za prisilu | Povratak na neutralni ekran, nastaje događaj; nema automatskog poziva |
| Pogrešan PIN | Odbrojavanje se nastavlja; gate ograničava učestale pokušaje |
| Više kontakata | Svaki puni broj dobija svoj status, prvi je primarni |
| Stvarni SMS na vlastiti broj | `sending`, zatim operaterska potvrda `sent`; `delivered` samo uz izvještaj |
| Nema mobilne mreže i interneta | Događaj ostaje u redu, bez lažne potvrde slanja |
| A–B–C s istim kodom | Isti ID u evidenciji, raste broj prenosa; A i C nisu morali biti u međusobnom dometu |
| Drugi kod grupe | Nema prihvaćene razmjene podataka |
| Ponovljeno preuzimanje | Jedan lokalni zapis po ID-u |
| Izvještaj o slanju s C | Nakon povratne razmjene A/B poznaju potvrdu za taj kontakt |
| Hotspot na A | Privremena lokalna mreža bez koordinata u SSID-u |
| Odobrena Wi-Fi veza na B | Šifrovana razmjena u oba smjera |
| Odbijena Wi-Fi veza | Bez rušenja; BLE ostaje dostupan |
| Restart nakon početnog podešavanja | Oporavak servisa gdje Android/OEM dopušta; provjeriti nakon prvog otključavanja |
| Zaključan ekran 30–60 minuta | Provjeriti Bluetooth i shake posebno; zabilježiti wake-up sensor i postavke baterije |
| Nema lokacije/dozvole | Poruka kaže da lokacija nije dostupna; naknadna GPS dopuna, bez izmišljenih koordinata |
| Stara lokacija | Lokacija starija od 60 s se ne koristi; čeka se svježa, uz navedenu preciznost |
| Zatvaranje aplikacije | Privatne postavke ponovo traže PIN |
| Force stop | Očekivano prekida rad do ponovnog otvaranja; nije obećan zaobilazak |
| Internet bez gatewaya | Nema tvrdnje da je internet poruku dostavio |
| Gateway bez SMS provajdera | Samo `queued` / server preuzeo, bez lažne dostave |

Mjeriti: model i Android verziju, vrijeme detekcije, trajanje A–B i B–C prenosa, lažne aktivacije u sat vremena, potrošnju baterije u satu, RAM, veličinu instalacije, te rezultate sa zaključanim ekranom. Ne upisivati procjene kao izmjerene rezultate.

## Obavezna provjera verzije 2.2 na telefonu

- Nadogradnja uključuje stvarno slanje. Koristiti svoj ili dogovoreni broj, nikada hitnu službu za vježbu.
- Unos: prihvata samo 3 ili 9 cifara; odbija 8, 10 i druge dužine. Izbor +387 broja iz imenika treba prikazati lokalnih 9 cifara.
- Provjeriti SMS na oba SIM slota sa izabranom zadanom SMS SIM karticom.
- Dva odvojena potresa pri upaljenom i ugašenom ekranu; zatim hodanje/torba da se procijene lažne aktivacije.
- Novi alarm prije 120 s odbijen s prikazom odmaka; nakon 120 s dostupan samo na novi znak.
- Na otvorenom: SMS s koordinatama i linkom, prikazana procjena greške. U zatvorenom: poruka bez izmišljene lokacije; izlaskom na otvoreno naknadna dopuna.
- Samo hitni kontakt: paket se može lokalno sačuvati, otvara se radnja za birač; nema automatskog SMS-a. Mješoviti kontakti: obični dobijaju SMS, primarni kratki koristi birač.

## Regresija neželjenog slanja

| Uslov | Očekivanje |
| --- | --- |
| Jedan alarm, bez novih znakova, 10 minuta | Jedna početna poruka po kontaktu; eventualno jedna označena GPS dopuna |
| Ista MAC adresa ponovo vidljiva nakon 2/5/10 minuta pauze skeniranja | Nema novog alarma samo zbog pauze |
| Restart servisa i aplikacije, isti uređaj | Sačuvana oznaka prethodne detekcije; nema novog alarma |
| SMS predan, potvrda kasni ili izostane | Nema automatskog ponavljanja; neizvjestan status u evidenciji |
| Dio SMS segmenata poslan, dio neuspio | Nema ponavljanja cijelog SMS-a |
| Svi segmenti odbijeni: radio off / no service | Dostava istog ID-a ponovo se pokušava kad je dozvoljeno |
| Novi ručni znak ili dva potresa nakon najmanje 120 s | Jedan novi ID i nova poruka |
| Nadogradnja s ranijim redom poruka | Stari lokalni red zadržan bez daljeg slanja; konfiguracija sačuvana |

## Matrica pozadine i zvuka 2.3

| Provjera na stvarnom telefonu | Očekivanje |
| --- | --- |
| Home / druga aplikacija, ekran upaljen | Registrovani uređaj pokreće istu lokalnu proceduru |
| Ekran ugašen 1, 10 i 30 minuta | Pojavljivanje/povezivanje podržanog registrovanog uređaja pokreće proceduru; nepoznat MAC ne |
| Isti stalno uključen uređaj | Nema novih alarma na svake dvije minute |
| Ugašen ekran tokom liste pretrage | Vraća se filtrirano praćenje |
| Android ograniči učestalo skeniranje | Ponovni pokušaj nakon odmaka, bez trajno lažnog aktivnog stanja skenera |
| Zvuk nije posebno uključen / dozvola odbijena | Nema snimanja; SMS i dalje pokušava slanje |
| Mikrofon pripremljen, lokalni SOS sa ugašenim ekranom | Počinje snimanje; obavijest i sistemska oznaka mikrofona; SMS nakon odbrojavanja |
| Probni režim | Nema automatskog SOS snimanja; izričit test zvuka može snimati bez SMS-a |
| Tuđa proslijeđena poruka | Nema aktivacije mikrofona prijemnog telefona |
| Pravi PIN / PIN za prisilu | Pravi zaustavlja; pomoćni nastavlja snimanje |
| Snimanje više od 5 minuta | Više uzastopnih M4A dijelova; preslušati početak/kraj i zabilježiti eventualne razmake pri rotaciji |
| Zaustavljanje pa reprodukcija i ručni izvoz | Reproduktivna datoteka izvan aktivnog snimanja |
| Isključen mikrofon u sistemu / druga aplikacija ili poziv | Nema zaobilaženja; status prekida/utišavanja; provjeriti stvarni zvuk |
| Gašenje procesa / reboot | Zatvoreni dijelovi sačuvani, posljednji može biti nedovršen; otvoriti aplikaciju za novu pripremu mikrofona |
| Granica 250 MB / malo slobodnog prostora | Zaustavljanje snimanja bez automatskog brisanja ranijih dijelova; SOS ostaje nezavisan |
| Potrošnja baterije sa/bez opcije pozadinskog CPU-a | Izmjeriti na Samsungu; nema tvrdnje da je prethodno izmjerena |
