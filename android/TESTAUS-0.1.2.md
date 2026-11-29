# eVaka-vahti Android 0.1.2-test – testiraportti

Testipäivä 24.11.2026. Lähtöversion lähdekoodi oli eVaka-vahti/main, commit 55cde62. Testiaineisto oli keinotekoista. Testattavan APK:n SHA-256 on `5cdc9bb8ece2d6c502dc386320dd4199e93461dc888f3e9a3fe04cab37c0ef39`.

## Käännös ja automaattiset testit

Gradle 8.13 suoritti tehtävät `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug`. Lopputulos oli BUILD SUCCESSFUL. Kaikki 37 JUnit-testiä suoritettiin. Virheitä, epäonnistumisia tai ohituksia oli 0.

| Testiluokka | Läpäisty | Testattu toiminta |
|---|---:|---|
| AttendanceDetailsTest | 8 | Saapuminen, lähtö ja kerralla päättynyt käynti. Varaukseton päivä, kellonajaton varaus, useita varauksia, monen lapsen valinta. Yökirjaus yhdellä ja kahdella päivärivillä, odottava jatko, myöhäinen lähtö, puuttuva aiempi rivi ja erilliset jaksot. Varausmuutoksen hiljaisuus, vanha tallennusmuoto ja muutoshistoria. |
| WatchTest | 15 | Varausten muutokset, itsenäinen yövahti, valintayhdistelmät, uusintahavainnot, lähtötilan alustus, uudelleenkäynnistys ja tietojen suodatus. |
| MailAndSessionTest | 9 | Viestien, vastausten, suojattujen keskustelujen ja istunnon käsittely. |
| ApiTest | 5 | HTTP-pyynnöt, kalenterivastaukset ja virhetilanteet OkHttp-testivastauksilla. |

Android Lint havaitsi 0 virhettä ja 4 varoitusta. Kaikki koskivat saatavilla olevia uudempia versioita (Gradle, Compose BOM, kotlinx-serialization-json ja OkHttp). Tämän päivityksen yhteydessä riippuvuusversiot säilytettiin.

## Vertailu eVakan lähdekoodiin

Verrattiin Python-tiedostoja lasnaolo.py, hoitoajat.py ja viestit.py. Kalenterissa läsnäolot ja varaukset ovat erillisiä kenttiä lapsen päiväkohtaisella rivillä. Läsnäolon TimeInterval sisältää alun ja valinnaisen lopun. Alkuperäiset päiväkohtaiset vertailuavaimet ja kellonajat säilyvät salatussa DataStoressa. Nimi, varaukset ja muotoilu eivät kuulu tapahtuma-avaimeen.

Virallisen eVakan ChildAttendanceController päättää yöjakson ensimmäisen rivin aikaan 23:59 ja kirjaa seuraavan päivän aluksi 00:00. ChildAttendanceQueries käyttää samoja rajakellonaikoja osien yhdistämisessä. Android yhdistää saman lapsen täsmällisen rajan peräkkäisinä päivinä. Kuntakohtainen palvelinversio voi vaihdella. Huoltajan kalenteri ei anna yhteistä käyntitunnistetta. Yksinäinen 23:59 ei riitä todistamaan lähtöä. Myös todellinen lähtö täsmälleen tuolla minuutilla voi siksi jäädä ilmoittamatta. Ilmoitettava käynti voi täydentyä kuluvan ja seitsemän edellisen päivän vertailuikkunassa.

- [Huoltajan kalenterivastaus](https://github.com/espoon-voltti/evaka/blob/95142909f913a8ae89103390b8284e0f42dec4b2/service/src/main/kotlin/evaka/core/reservations/ReservationControllerCitizen.kt)
- [Yökäynnin jakaminen päivän riveiksi](https://github.com/espoon-voltti/evaka/blob/95142909f913a8ae89103390b8284e0f42dec4b2/service/src/main/kotlin/evaka/core/attendance/ChildAttendanceController.kt#L407-L438)
- [Virallisen toteutuksen yhdistämissääntö](https://github.com/espoon-voltti/evaka/blob/95142909f913a8ae89103390b8284e0f42dec4b2/service/src/main/kotlin/evaka/core/attendance/ChildAttendanceQueries.kt#L351-L369)

## Integraatiotestit Android 10 -emulaattorissa

- **Päivitys.** Asennettiin v0.3.0-test-julkaisun APK, otettiin käyttöön paikallinen testitila ja luotiin tapahtumia yö- ja viestivahdilla. Uusi APK asennettiin vanhan päälle. Testitili, molemmat vahtivalinnat ja historian aiempi viestivastaus olivat käytettävissä sovelluksen avauduttua.
- **Tietoja-näkymä.** Käyttöliittymästä avattiin Mikä uutta, paikallinen koko muutoshistoria sekä MIT- ja kolmansien osapuolten lisenssit. Testi varmisti molemmat versiot, MIT-tekijänoikeusmerkinnän ja Apache License -tekstin.
- **Puhdas asennus.** Uusi APK asennettiin saman emulaattorin uuteen käyttäjäprofiiliin. Käyttöönotto alkoi kunnan valinnasta. Kaikki neljä kytkintä olivat pois päältä. Kun ainoastaan läsnäolovahti valittiin, ensimmäisen tarkistuksen jälkeen historia oli tyhjä.
- **Ilmoitusten yksityisyys.** Ensimmäinen testimuutos tuotti saapumisilmoituksen suojatulla oletustekstillä. Toteutunut tuloaika näkyi historiassa. Yksityiskohdat sallittiin asetuksista, minkä jälkeen toinen testimuutos tuotti Android-ilmoituksen, jossa oli “Toteutunut 08:10–15:10” ja “Varattu: 08:00–15:00”. Tarkistukseen käytettiin emulaattorin ilmoituspalvelua ja käyttöliittymän saavutettavuuspuuta.
- **Toisto.** Emulaattorissa käytettiin tiedoston android/tests/emulator_smoke.py vaiheita setup (0.1.1), upgrade012 (paikallaan päivitetty 0.1.2) ja clean012 (uusi 0.1.2-profiili).

Ensimmäisessä käynnistysyrityksessä emulaattorin System UI:n vastausviive avasi Androidin odotusdialogin. Testi jatkui sen kuittaamisen jälkeen, ja lopulliset testiajot valmistuivat.

## Yksityisen laitetestin rajaus

Fyysinen Honor Android 15, oikean Espoon huoltajatilin kirjautuminen, elävän kalenterin vastaavuus ja MagicOS:n taustatyön ajoitus ovat testaamatta. Tällä versiolla ei ajettu puhelimen uudelleenkäynnistystä tai pitkää taustaseurantaa. Oikeaa huoltajaistuntoa ei käytetty päivitystestissä. GitHubin main-haaran muutoshistorialinkki on tarkoitettu hyväksytyn julkaisun jälkeiseen käyttöön. Paikallinen muutoshistoria on mukana jo APK:ssa.

Honorissa kannattaa päivittää julkaistun 0.1.1:n päälle, tarkistaa lapsi- ja vahtivalinnat sekä vanha historia ja verrata seuraavaa luonnollista saapumista tai lähtöä Espoon omaan kalenteriin. Ilmoituksen tulee näyttää tunnistettavia tietoja vain, kun yksityiskohdat on sallittu.
