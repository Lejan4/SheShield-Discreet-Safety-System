# Profil 2.4 — provjera rada u pozadini

## Nadogradnja bez gubitka podataka

Otvorite raspakovani projekat u Android Studiju i izaberite **Run** na svom telefonu. Tako koristite svoj postojeći potpis. Ne brišite staru aplikaciju: deinstalacija briše privatne snimke i postavke. Priloženi APK koristi novi testni ključ i možda neće moći nadograditi već instaliranu aplikaciju s drugim potpisom.

## Jednokratna priprema

1. Otvorite Profil, zatim privatne postavke glavnim PIN-om.
2. Ostavite aktivan profil, prepoznavanje pokreta i pokrete pri ugašenom ekranu. Za uređaje uključite Bluetooth i praćenje pri ugašenom ekranu.
3. U **Zvuk i snimci** uključite **Automatski snimaj zvuk**, prihvatite objašnjenje i sistemsku dozvolu za mikrofon. Sačekajte **Mikrofon je pripremljen**. Ne uključuje se kontinuirano snimanje prije alarma.
4. U **Spremnost profila** provjerite pozadinsku uslugu, registrovani senzor pokreta i Bluetooth. Ovo potvrđuje softversku registraciju, a fizički test ispod potvrđuje prijem događaja.
5. Samsung: Postavke telefona → Aplikacije → Profil → Baterija → **Bez ograničenja**. Uklonite Profil iz uspavanih i duboko uspavanih aplikacija. U aplikaciji postoji dugme za izuzimanje iz optimizacije baterije.
6. Odobrite SMS i preciznu lokaciju, uključite GPS i izaberite SIM za SMS. Za test koristite vlastiti ili dogovoreni obični broj, nikada hitne službe.

## Test 1 — dva potresa bez otvorene aplikacije

1. Od prethodne aktivacije sačekajte najmanje 120 sekundi.
2. Izađite tipkom Home, zaključajte ekran i sačekajte prvo 1, zatim za drugi test 10 minuta.
3. Napravite dva odvojena jaka potresa unutar 2,2 sekunde, uz kratak smiraj između njih. Jedan dugi potres nije dvostruki znak.
4. Bez otvaranja aplikacije provjerite na drugom telefonu prijem SMS-a nakon odbrojavanja i pribavljanja lokacije. Pri aktivaciji treba početi audio snimanje uz Androidovu oznaku mikrofona i obavijest za zaustavljanje.
5. Potom otvorite privatne snimke, zaustavite i preslušajte snimak. U spremnosti profila prikazan je posljednji prihvaćeni znak.

## Test 2 — shutter i drugi registrovani uređaji

1. Provjerite punu sačuvanu MAC adresu. Isti naziv tuđeg uređaja nije identitet.
2. Za već upareni shutter prvo potvrdite stvarni prekid Bluetooth veze pa ga ponovo uključite/povežite dok je ekran zaključan. Nije potreban pritisak dugmeta za fotografisanje.
3. Ponovno povezivanje važi za registrovane uparene Classic i BLE uređaje. Uređaj mora stvarno ostvarivati vezu ili slati podržani oglas koji telefon može primiti.
4. Za uređaj koji se samo oglašava bez pouzdanog događaja prekida veze, u postavkama prethodno odaberite **Pripremi novu detekciju**. Ne dodaje se automatsko ponovno naoružavanje na tajmer da se ne vrate ponavljani SMS-ovi.
5. Početnih 90 sekundi nakon registracije i minimum 120 sekundi između lokalnih alarma ostaju. Stalno prisutan već obrađen uređaj nije novi alarm.

## Šta se promijenilo

- Vidljivost se prati od `onStart` do `onStop`, zasebno za svaku aktivnost. `onPause` ispod sistemske dozvole više ne poništava pripremu mikrofona.
- Već aktivna usluga priprema dozvoljeni mikrofon odmah iz vidljivog prozora. Neuspjelo dodavanje lokacijskog tipa foreground usluge prvo pokušava zadržati mikrofon, umjesto da ga odmah odbaci.
- Senzor ima vlastiti HandlerThread, nultu latenciju grupisanja i provjeru zastoja. Praćenje se ne gasi pri Home, zaključavanju ili prelasku u drugu aplikaciju.
- Na uređaju bez wake-up akcelerometra, kada je opcija uključena, CPU ostaje aktivan tokom praćenja. Lock se oslobađa pri isključivanju praćenja ili gašenju servisa. Ovo povećava potrošnju baterije i nije štedljivi režim.
- Bluetooth rezultati i promjene registracije obrađuju se na istoj niti; MAC filteri i rezervno BLE PendingIntent otkrivanje ostaju. Skeniranje registrovanih uređaja koristi balanced režim bez grupnog odlaganja.
- Potvrđeno ponovno povezivanje registrovanog uparenog BLE uređaja više ne zavisi od prepoznavanja veze kao Bluetooth Classic.
- Stvarna aktivacija, audiozapis i SMS i dalje dijele postojeći lokalni SOS tok. Zaštita od ponavljanja, PIN-ovi, kontakti i red poruka ostaju.

## Granice Androida i fizička provjera

Snimanje zahtijeva izričito uključivanje i dozvolu te pripremu microphone foreground usluge dok je aplikacija vidljiva. Nakon restarta telefona, force stop ili smrti procesa treba ponovo otvoriti Profil za pripremu mikrofona. Ne postoji opšta Android dozvola za proizvoljno pokretanje mikrofona iz ugašene aplikacije. Sistemsku oznaku mikrofona i obavijest ne sakrivamo.

Druga aplikacija, poziv, sistemski mute, manjak prostora ili OEM upravljanje baterijom mogu prekinuti snimanje. Nije implementirano snimanje telefonskog poziva. GPS i slanje zavise od dozvola, prijema i operatera. Nije testirano na vašem fizičkom Samsungu, shutteru ili mobilnoj mreži: izgradnja i programski testovi nisu potvrda radio-prijema ni stvarnog sadržaja snimka.

Tehnički izvori: Android Developers, Restrictions on starting a foreground service from the background; SensorManager registerListener i Sensors Overview:

- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- https://developer.android.com/reference/android/hardware/SensorManager
- https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview
