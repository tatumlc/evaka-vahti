# eVaka-vahdin Android-julkaisun allekirjoittaminen

Kaikki uuden julkaisusarjan APK:t käyttävät sovellustunnusta `fi.evakavahti.android`, samaa yksityistä PKCS12-avainsäilöä ja aliasta `evaka-release`. Pysyvä julkinen SHA-256-sormenjälki on tiedostossa [release-cert.sha256](release-cert.sha256). Jokaisessa seuraavassa versiossa kasvatetaan `versionCode`-arvoa.

GitHubin 0.1.1- ja 0.1.2-APK:iden alkuperäinen allekirjoittaja on eri. Niiden yhteinen sormenjälki on `70b68f4c51c277e19ad5ddac93de25b806051208ab6ca9a2aebd9d0e6537ac4f`. Jos alkuperäinen avain myöhemmin löytyy, varmista sormenjälki ennen vanhan julkaisusarjan päivityksen tekemistä. Säilytä molempien sarjojen avaimet, jos uutta sarjaa on jo jaettu käyttäjille.

## Varmuuskopio ja palautus

1. Tallenna salattu `evaka-release.p12` omaan yksityiseen säilytyspaikkaasi, esimerkiksi Driven kansioon `eVaka-vahti/Allekirjoitusavain`. Tallenna pitkä satunnainen palautussalasana erikseen omaan salasananhallintaasi. Palautus edellyttää molempia. Pidä toinen kopio salatusta avainsäilöstä.
2. Tuo seuraavaan luotettuun koontiympäristöön avainsäilö ja salasanan sisältävä tiedosto yksityisesti repositorion ulkopuolelle, esimerkiksi ympäristön salaisina tiedostoina. Anna lukuoikeus vain koontikäyttäjälle. Salasanatiedostossa on yksi rivi. Pidä GitHub, keskustelut ja koontilokit vapaina näistä tiedostoista ja niiden sisällöstä.
3. Aseta `EVAKA_KEYSTORE` ja `EVAKA_STORE_PASS_FILE` osoittamaan näihin tiedostoihin. Aseta `JAVA_HOME` (JDK 17) ja `ANDROID_HOME` (SDK Platform 36 ja Build Tools 35.0.0). Tarvittavat komentorivityökalut ovat Bash, JDK:n keytool ja GNU coreutils.
4. Tarkista palautetun avaimen **julkinen** sormenjälki. Seuraava komento tulostaa sertifikaatin tiivisteen.

```sh
set -o pipefail
keytool -exportcert -storetype PKCS12 -alias evaka-release \
  -keystore "$EVAKA_KEYSTORE" -storepass:file "$EVAKA_STORE_PASS_FILE" |
  sha256sum
cat android/release-cert.sha256
```

## APK:n tekeminen

Aja repositorion juuresta seuraavat komennot. Valitse allekirjoitukselle uusi, vapaa tiedostonimi.

```sh
(cd android && ./gradlew :app:testReleaseUnitTest :app:lintRelease)
android/sign-release.sh "$PWD/eVaka-vahti-0.1.6-test.apk"
```

Skripti tarkistaa varmenteen, rakentaa allekirjoittamattoman release-APK:n, tarkistaa kohdistuksen, allekirjoittaa APK:n ja varmistaa sekä lopputiedoston allekirjoittajan että sovellustunnuksen. Väärä tai puuttuva avain keskeyttää toimituksen. Vertaa valmista APK:ta edelliseen ja testaa `adb install -r` erillisessä testiemulaattorissa ennen jakelua. Tarkista vanhat valinnat ja historia.

Kehityksessä `./gradlew :app:assembleDebug` tuottaa erillisen `fi.evakavahti.android.debug`-sovelluksen työympäristön debug-avaimella. Se voidaan asentaa julkaisun rinnalle. Pidä palautettu avainsäilö ja salasanatiedosto koontiympäristössä vain niin pitkään kuin tarvitset niitä. Säilytä omat varmuuskopiosi.
