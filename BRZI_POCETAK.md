# Nadogradnja 2.4

Za novu ispravku rada u pozadini slijedite **POZADINA_2_4.md**. Instalaciju postojeće aplikacije nadogradite preko Android Studija i svog postojećeg ključa, bez deinstalacije.

# Brzi početak

## Instalacija

Aplikacija se zove **Profil** i ima neutralnu ikonicu s četiri kvadrata.

- Instalirajte priloženi APK na Android mobitelu. APK je optimizovan i potpisan testnim ključem.
- Ako Android odbije nadogradnju zbog različitog potpisa, raspakujte izvorni projekat, otvorite ga u svom Android Studiju i pokrenite Run. Time koristite svoj postojeći lokalni debug ključ. Nemojte prvo brisati staru aplikaciju ako želite sačuvati podatke.
- Za razvoj i provjeru ponašanja preporučuje se Android Studio i fizički telefon. Emulator ne potvrđuje ponašanje pravog shuttera ili mobilnog operatera.

## Na jednom telefonu

1. Kreirajte glavni i pomoćni PIN te unesite primarni kontakt ili koristite migrirane PIN-ove. Postavke su iza glavnog PIN-a.
2. Odobrite potrebne sistemske dozvole. Kada se pojavi zahtjev za Bluetooth, potvrdite uključivanje.
3. U `Uređaji` izaberite stvarni shutter ili drugi kompatibilni uređaj. Sačuvajte njegovu punu Bluetooth MAC adresu.
4. Dodajte lične kontakte u `Kontakti`: obični broj tačno 9 cifara (061234567), hitni broj tačno 3 cifre (122). Prvi je primarni. Službeni primarni broj odnosi se na označene uređaje drugog člana i otvara se preko birača.
5. **Stvarno slanje je odmah uključeno.** Odobrite SMS i preciznu lokaciju, uključite GPS i izaberite zadanu SMS SIM u postavkama telefona. U privatnim postavkama provjerite `Spremnost profila`. Za provjeru koristite svoj ili dogovoreni obični broj. Ručna `Provjera uređaja` i dva odvojena jaka potresa pokreću 10 sekundi odbrojavanja. Ne unosite PIN ako želite slanje; pravi PIN otkazuje.
6. Nakon registracije sačekajte početnih 90 sekundi. Upareni Bluetooth Classic uređaj isključite i ponovo povežite: potvrđeni prekid i novo povezivanje predstavljaju novi znak. Za uređaj bez događaja povezivanja u privatnim postavkama izaberite `Pripremi novu detekciju`. Sama pauza skeniranja ne pokreće novi alarm.
7. Pogledajte `Evidencija`: broj, GPS koordinate i status slanja. Ako nije bilo GPS fiksa, slijedi dopuna lokacije kada je telefon dobije (pokušaji do 15 minuta). Ponovite aktivaciju nakon najmanje 120 sekundi i samo uz novi znak. Ne koristite policiju za testiranje. Za vježbu bez slanja ručno uključite probni režim.

## Na telefonima A, B i C

1. Na svakom kreirajte profil i uključite Bluetooth.
2. U `Veze` kopirajte kod grupe s A i unesite isti kod na B i C. To su povjerljivi podaci, ne javna oznaka.
3. Uključite lokalnu razmjenu. Za vježbu uključite probni režim na sva tri telefona. Probno aktivirajte A bez mobilne mreže i interneta, a s uključenim Bluetoothom.
4. U zaštićenoj `Evidenciji` na B provjerite preuzimanje istog ID-a. Zatim udaljite A i približite B telefonu C.
5. Za Wi-Fi prenos na prijemnom telefonu u `Veze` odobrite ponuđenu lokalnu vezu. Android može tražiti dodatnu sistemsku potvrdu.
6. Za prosljeđivanje stvarnih SMS poruka na B/C treba zasebno uključiti `Prosljeđivanje SMS-a drugim članovima`, odobriti SMS i isključiti lokalni probni režim.
7. Poruka nastala u probnom režimu ostaje probna čak i kada primalac uključi stvarno slanje.

Za dostavu preko isključivo interneta potreban je posebno podešen HTTPS gateway i SMS provajder. Bez toga lokalni prenos i red rade, ali internet sam ne šalje poruku kontaktu.

Detalji i ograničenja su u `README.md`, a matrica praktičnih provjera u `TESTIRANJE.md`. Nije potvrđen rad radija, senzora, restarta i potrošnja baterije na vašem konkretnom telefonu. Ne postoji garancija potpunog skrivanja aplikacije ili neprekidnog rada nakon force stop.

## Provjera ispravke ponavljanja u 2.2

1. Otvorite novi ZIP u Android Studiju i instalirajte preko Run da zadržite svoj potpis i podatke.
2. Ako ste privremeno uključili probni režim, isključite ga za dogovoreni testni broj. Ne testirati prema policiji.
3. Jednom ručno aktivirajte provjeru. Sačekajte SMS; zatim ostavite telefon i uređaj bez pokreta 10 minuta. Ne treba biti novih alarma u intervalima od dvije minute. Ako prvi SMS nije imao GPS, dopuštena je jedna označena dopuna lokacije.
4. Nakon najmanje dvije minute napravite dva nova odvojena potresa ili ponovo ručno aktivirajte. Treba nastati drugi ID i nova poruka.
5. Isti stalno uključen Bluetooth uređaj ne treba stvarati nove alarme. Ponovno otvaranje aplikacije također nije okidač.
6. Za ponovni test Bluetooth detekcije koristite potvrđeno ponovno povezivanje uparenog shuttera ili `Pripremi novu detekciju` za uređaj koji se samo oglašava.

Stari lokalni alarmi nakon nadogradnje ostaju u evidenciji, ali se dalje automatski ne šalju. Uspjeh fizičkog testa potvrđuje se na vašem telefonu.

## Rad sa ugašenim ekranom i zvukom u 2.3

1. Nadogradite novi izvorni ZIP preko Android Studija → Run da sačuvate svoj potpis i podatke.
2. U postavkama `Profil` na Samsungu izaberite Baterija → Bez ograničenja; uklonite aplikaciju iz uspavanih/duboko uspavanih aplikacija. U aplikaciji možete odabrati `Dozvoli rad bez optimizacije baterije` i prihvatiti sistemski dijalog.
3. Provjerite odobren Bluetooth/obližnje uređaje, uključen Bluetooth, registrovanu punu MAC adresu i aktivan profil. Sam naziv nije dovoljan.
4. Za zvuk otvorite privatne postavke → `Zvuk i snimci` → `Automatski snimaj zvuk`. Prihvatite objašnjenje i dozvolu. Sačekajte status `Mikrofon je pripremljen` prije zaključavanja ekrana.
5. Najprije možete odabrati `Test snimanja bez slanja SMS-a`, izaći tipkom Home, ugasiti ekran i govoriti 20 sekundi. Zaustavite kroz obavijest ili ponovo kroz privatne postavke. Preslušajte datoteku; test nije SOS.
6. Za puni test izaberite svoj/dogovoreni obični broj. Izađite iz aplikacije, ugasite ekran, zatim uključite prethodno upareni i registrovani shutter. Po potrebi prethodno napravite stvarni prekid njegove veze; za uređaj bez događaja povezivanja pripremite novu detekciju u postavkama. Nakon 90 s početnog podešavanja i najmanje 120 s od prethodnog alarma, novi znak treba pokrenuti odbrojavanje, zvuk i zatim SMS.
7. Provjerite prijem SMS-a na drugom telefonu bez otvaranja aplikacije na Androidu. Potom otvorite privatne snimke, zaustavite i preslušajte zvuk. PIN za prisilu ne treba zaustaviti snimanje; pravi PIN tokom odbrojavanja ga zaustavlja.
8. Nakon restarta ili gašenja procesa ponovo otvorite profil za pripremu mikrofona. To je zahtjev Androida; nije obećano automatsko aktiviranje mikrofona iz ugašene usluge.

Dok snima, aplikacija ne pokreće automatski poziv koji bi zauzeo mikrofon; nudi radnju za poziv. Vanjski poziv i druga aplikacija mogu prekinuti snimanje. Fizičke provjere na Samsungu tek treba potvrditi.
