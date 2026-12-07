# Liekkipolttimo

Liekehtivä oranssi efekti Nedis SmartLife (Tuya) -polttimolle paikallisverkossa.

## Asennus

```
pip install tinytuya
```

## Laitetiedot

1. Lisää polttimo ensin Nedis SmartLife -sovellukseen.
2. Luo tili osoitteessa https://iot.tuya.com, luo Cloud-projekti ja linkitä SmartLife-tili (Devices > Link App Account, QR-koodi).
3. Aja `python -m tinytuya wizard` ja syötä API-avaimet. Se luo `devices.json`-tiedoston, jossa on `id`, `key` ja `ip`.
4. Luo `config.json`:

```json
{"device_id": "...", "ip": "192.168.1.xx", "local_key": "...", "version": 3.3}
```

Jos yhteys ei toimi, kokeile versiota 3.4 tai 3.5. Polttimon IP voi löytyä myös komennolla `python -m tinytuya scan`.

## Käyttö puhelimella

Aja palvelin koneella, joka on samassa wifi-verkossa kuin polttimo (PC, Raspberry Pi tai Androidilla Termux: `pkg install python`, `pip install tinytuya`):

```
python server.py
```

Avaa puhelimen selaimella `http://<koneen-ip>:8080`. Sivulla on Sytytä/Sammuta-nappi sekä nopeuden ja kirkkauden liukusäätimet. Sivun voi lisätä aloitusnäytölle. Palvelimessa ei ole salasanaa, joten käytä sitä vain kotiverkossa.

## Käyttö komentoriviltä

```
python flame.py
python flame.py --min-bright 15 --speed 1.5
```

Ctrl+C palauttaa polttimon lämpimän valkoiseen.

## Android-sovellus (APK)

`android/` sisältää natiivin Android-sovelluksen (Tuya-protokolla 3.3, ei vaadi Pythonia). GitHub Actions rakentaa `liekki.apk`:n jokaisella pushilla: Actions > Build APK > viimeisin ajo > Artifacts > `liekki-apk`. Asenna APK puhelimeen (salli tuntemattomat lähteet) ja syötä polttimon IP, Device ID ja Local key. Paikallisesti: `bash android/build.sh`.

Huomioita: polttimo hyväksyy yhden LAN-yhteyden kerrallaan, ja versiot 3.4/3.5 eivät ole tuettuja.
