# Esettanulmány intentmérés

MI-segítséggel összeállított esettanulmányi mérési csomag
## Gyors indítás IntelliJ-ben

1. A repóban nyisd meg a `backend/rpg-backend/pom.xml` fájlt projektként, és engedd a Maven-importálást. A projekt és a Maven-futtató Java-verziója **24** legyen.
2. Várd meg a függőségek betöltését, majd a felső futtatási listából válassz a két **Esettanulmány** nevű konfiguráció közül. Ezek a backend `.run` mappájában vannak. Indulás előtt automatikus Maven `test-compile` készíti elő a generált forrásokat és tesztosztályokat.

- **Esettanulmány – archivált mérés ellenőrzése**: API-kulcs nélkül ellenőrzi a csomagolt adatlista és nyers napló SHA-256 lenyomatát, a 432 egyedi sort, majd kiírja és `target/case-study-archive/<unique>/` alá menti az összesítést.
- **Esettanulmány – új élő mérés**: saját kulcsokkal új szolgáltatói mérést indít. Minden futás új `target/case-study-runs/<unique>/` mappát és saját `call-budget.json`-t kap.

### A saját API-kulcsok egyszeri beállítása

1. **Run → Edit Configurations** 
2. Add meg az **Environment variables** mezőben a saját `JEV_API_KEY` és `GEMINI_API_KEY` értékedet. Ezután ezt a konfigurációt indítsd.

Az élő főmérés 48 bemenetet, három profilt és három ismétlést futtat (432 hívás). A híváskezdések között legalább két másodperc van, ezért legalább kb. 15 percet igényelhet. A konzol a haladást és a tényleges kimeneti mappát is jelzi. A szokásos tesztfuttatás nem végez élő hívást.

## Parancssori indítás

IntelliJ nélkül, a `backend/rpg-backend` könyvtárból, Java 24-gyel a `JAVA_HOME` és `PATH` környezetben. Az élő parancs előtt a két saját API-kulcsnak a környezetben kell lennie.

```sh
./mvnw '-Dtest=CaseStudyIntentEvaluationTest#verifyArchivedMainMeasurement' test

RUN_CASE_STUDY_MEASUREMENT=true ./mvnw \
  -Dcase.study.phase=main \
  -Dcase.study.approved.sha256=1f08781f180686f542d29791986a312d35ba49eeff405a64479508be10ba1abd \
  '-Dtest=CaseStudyIntentEvaluationTest#mainMeasurement' test
```

## Eredmények és az eredeti mérés bizonyítékai

A konzolra kerül a helyes döntések száma, a számtani átlag milliszekundumban és másodpercben, a kategória- és nyelvi bontás. A kiírt kimeneti mappában:

- `EREDMENYEK.md`: olvasható táblázatok;
- `summary.json`, `summary.csv`: részletes összesítés, a technikai hibákkal és kihagyásokkal;
- új élő mérésnél `records.jsonl`: minden próba saját eredménye és `latency_ms` időadata.
