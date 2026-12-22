# Provjere verzije 2.4

## Implementacija

- Vidljivost aktivnosti traje od onStart do onStop, uključujući pauzu zbog dozvole i preklapanje dvije aktivnosti.
- Mikrofon se priprema neposredno iz vidljive aktivnosti kada je usluga već pokrenuta. Fallback za lokaciju ne odbacuje odmah dozvoljeni mikrofon.
- Senzor koristi zaseban HandlerThread, latenciju grupisanja 0 i ponovno registrovanje nakon zastoja. Njegov životni ciklus nije vezan za otvoreni ekran aplikacije.
- Za kontinuirani senzor koji ne budi telefon, uz uključenu opciju, drži se partial wake lock tokom praćenja i oslobađa pri gašenju servisa/praćenja. Potrošnja je veća.
- Bluetooth callbackovi obrađuju se na glavnoj niti servisa, uz MAC filtere i rezervni PendingIntent sken. Balansirani režim za registrovane uređaje nema grupno odlaganje rezultata.
- Ponovno povezivanje registrovanog uparenog BLE uređaja obrađuje se kao i Classic veza. Naziv tuđeg uređaja nije okidač.
- Lokalni SOS pokreće zvuk uz dozvolu, bez čekanja otvaranja aplikacije, pod uslovom da je mikrofon ranije pripremljen. Nema zaobilaženja Android sistemskih indikatora niti snimanja telefonskih poziva.
- Minimalni razmak 120 sekundi, trajna zaštita od ponavljanja uređaja i postojeći sistem slanja ostaju.

## Izvršene provjere

- RulesTest: postojeći MAC/identitet, brojevi, rok, prosljeđivanje, zaštita od ponavljanja i SMS stanja; dodati reset senzora, neispravni uzorci i dvostruki potres na velikom boot timestampu: prošlo.
- AudioPolicyTest: saglasnost, dozvola, početna priprema, nastavak u pozadini, lokalni okidač, demo i prostor: prošlo.
- VisibleSessionTest: preklapanje prozora, ponovno otvaranje, dupli callbackovi, prestanak vidljivosti i zadržavanje vidljivosti kroz pause: prošlo.
- Deset gateway testova: prošlo.
- Gradle assembleDebug, assembleRelease i lintDebug: uspješno, izlazni kod 0.
- Lint XML: 0 grešaka, 15 upozorenja.
- Optimizovani APK: versionName 2.4, versionCode 6. apksigner verify: v2 potpis ispravan. Testni potpis.

## Nije fizički potvrđeno

Nije povezan stvarni telefon. Nisu ovdje testirani stvarni shutter/BLE radio, Samsung optimizacija baterije, protres fizičkog senzora pri zaključanom ekranu, početak i sadržaj zvuka, GPS, SIM/SMS ni pozivi. Programski test modela vidljivosti nije instrumentirani Android test. Uspješna izgradnja ne dokazuje navedene fizičke scenarije. Postupak provjere je u POZADINA_2_4.md.

Nakon force stop ili restarta/smrti procesa potrebno je otvoriti profil radi nove pripreme mikrofona. Dostava SOS-a nije uslovljena uspjehom audiozapisa. Izvorni ZIP kroz Android Studio Run koristi vaš postojeći ključ i čuva podatke; priloženi APK sa drugim testnim ključem možda ne može nadograditi postojeću instalaciju. Ne deinstalirati aplikaciju s važnim privatnim snimcima radi testa.
